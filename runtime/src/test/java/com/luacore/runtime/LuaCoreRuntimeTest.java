package com.luacore.runtime;

import com.google.gson.JsonObject;
import com.luacore.runtime.docs.DocModel;
import com.luacore.runtime.docs.LuaLSStubGenerator;
import com.luacore.runtime.docs.OfflineHtmlDocGenerator;
import com.luacore.runtime.dsl.*;
import com.luacore.runtime.event.EventPriority;
import com.luacore.runtime.event.EventResult;
import com.luacore.runtime.sandbox.ClassFilter;
import com.luacore.runtime.sandbox.PathSandbox;
import com.luacore.runtime.script.DiscoveredScript;
import com.luacore.runtime.script.ScriptDiscovery;
import com.luacore.runtime.script.ScriptSide;
import com.luacore.runtime.vm.LuaCoreRuntime;
import com.luacore.runtime.vm.LuaUtf8;
import com.luacore.runtime.vm.LuaValueCodec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.function.LibFunction;
import org.squiddev.cobalt.function.LuaFunction;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class LuaCoreRuntimeTest {

    @Test
    void deterministicScriptOrderingAndHeaders(@TempDir Path tempDir) throws Exception {
        Path serverDir = tempDir.resolve("server_scripts");
        Files.createDirectories(serverDir);

        Files.writeString(serverDir.resolve("b_second.lua"), "luacore.shared.order = (luacore.shared.order or '') .. 'B'");
        Files.writeString(serverDir.resolve("A_first.lua"), "luacore.shared.order = (luacore.shared.order or '') .. 'A'");
        Files.writeString(serverDir.resolve("z_high_prio.lua"), """
                --@priority: 50
                luacore.shared.order = (luacore.shared.order or '') .. 'Z'
                """);
        Files.writeString(serverDir.resolve("ignored.lua"), """
                --@ignored: true
                luacore.shared.order = (luacore.shared.order or '') .. 'X'
                """);
        Files.writeString(serverDir.resolve("expert_only.lua"), """
                --@packmode: expert
                luacore.shared.order = (luacore.shared.order or '') .. 'E'
                """);
        Files.writeString(serverDir.resolve("needs_create.lua"), """
                --@requires: create
                luacore.shared.order = (luacore.shared.order or '') .. 'C'
                """);

        List<DiscoveredScript> discovered = ScriptDiscovery.discover(
                tempDir, ScriptSide.SERVER, "default", mod -> mod.equals("create"));
        assertEquals(List.of("z_high_prio.lua", "A_first.lua", "b_second.lua", "needs_create.lua"),
                discovered.stream().map(DiscoveredScript::relativePath).toList());

        LuaCoreRuntime runtime = new LuaCoreRuntime(tempDir.resolve("config"), false);
        LuaCoreRuntime.ScriptLoadResult res = runtime.loadScriptsForSide(
                tempDir, ScriptSide.SERVER, "default", mod -> mod.equals("create"));
        assertTrue(res.ok(), () -> "Unexpected errors: " + res.errors());
        assertEquals(4, res.scriptsLoaded());
        assertEquals("ZABC", runtime.sharedTable().rawget("order").toString());
    }

    @Test
    void sandboxedRequireAndTraversalBlock(@TempDir Path tempDir) throws Exception {
        Path libDir = tempDir.resolve("lib/utils");
        Files.createDirectories(libDir);
        Files.writeString(libDir.resolve("math_ext.lua"), """
                local M = {}
                function M.double(x) return x * 2 end
                return M
                """);

        LuaCoreRuntime runtime = new LuaCoreRuntime(tempDir.resolve("config"), false);
        runtime.moduleLoader().addSearchRoot(tempDir.resolve("lib"));

        LuaValue out = runtime.eval("@test.lua", """
                local m = require("utils.math_ext")
                return m.double(21)
                """, ScriptSide.SERVER);
        assertEquals(42, out.toInteger());

        assertThrows(LuaError.class, () ->
                runtime.eval("@evil.lua", "return require('../secret')", ScriptSide.SERVER));
    }

    @Test
    void watchdogAbortsInfiniteLoop(@TempDir Path tempDir) {
        LuaCoreRuntime runtime = new LuaCoreRuntime(tempDir.resolve("config"), false);
        runtime.watchdog().setLimits(50_000L, 1_000L);

        LuaError err = assertThrows(LuaError.class, () ->
                runtime.eval("@infinite.lua", "while true do end", ScriptSide.SERVER));
        assertTrue(err.getMessage().contains("watchdog"), "Expected watchdog error, got: " + err.getMessage());
    }

    @Test
    void eventBusTargetsPrioritiesAndPcallSafeCancel(@TempDir Path tempDir) throws Exception {
        LuaCoreRuntime runtime = new LuaCoreRuntime(tempDir.resolve("config"), false);
        runtime.eval("@events.lua", """
                luacore.shared.trace = ""
                luacore.events.on("block.right_clicked", { target = "minecraft:chest", priority = "low" }, function(e)
                    luacore.shared.trace = luacore.shared.trace .. "LOW"
                end)
                luacore.events.on("block.right_clicked", { target = "minecraft:chest", priority = "high" }, function(e)
                    luacore.shared.trace = luacore.shared.trace .. "HIGH"
                    -- Even wrapped inside pcall, event:cancel() MUST NOT be swallowed!
                    pcall(function() e:cancel() end)
                end)
                """, ScriptSide.SERVER);

        assertFalse(runtime.eventBus().hasListeners("block.right_clicked", "minecraft:stone"));
        assertTrue(runtime.eventBus().hasListeners("block.right_clicked", "minecraft:chest"));

        EventResult result = runtime.dispatchLuaEvent("block.right_clicked", "minecraft:chest", true, new LuaTable());
        assertTrue(result.isCancelled());
        assertEquals("HIGH", runtime.sharedTable().rawget("trace").toString());

        // Reload hygiene: clearing SERVER side removes all server listeners cleanly
        runtime.eventBus().clearSide(ScriptSide.SERVER);
        assertFalse(runtime.eventBus().hasListeners("block.right_clicked", "minecraft:chest"));
    }

    @Test
    void sandboxPathAndClassFilterSecurity(@TempDir Path tempDir) throws Exception {
        Path cfg = tempDir.resolve("config");
        Files.createDirectories(cfg);
        PathSandbox sandbox = new PathSandbox(cfg);

        Path ok = sandbox.resolveAllowed(cfg, "pack/settings.json");
        assertTrue(ok.startsWith(cfg));
        assertThrows(SecurityException.class, () -> sandbox.resolveAllowed(cfg, "../../windows/system32"));

        ClassFilter filter = new ClassFilter();
        filter.parseFilterText("""
                # Comment line supported!
                // Double-slash comment also supported!
                +com.example.safe.
                -com.example.safe.Dangerous // inline comment
                """);
        assertTrue(filter.isAllowed("net.minecraft.world.item.Items"));
        assertTrue(filter.isAllowed("com.example.safe.Helper"));
        assertFalse(filter.isAllowed("com.example.safe.Dangerous"));
        assertFalse(filter.isAllowed("java.lang.Runtime"));
        assertFalse(filter.isAllowed("java.lang.ProcessBuilder"));
    }

    @Test
    void dslParsersRecipeSchemasAndWorldgenCompiler() {
        ItemSpec sword = ItemSpec.parse("2x diamond_sword[damage=12]");
        assertEquals("minecraft:diamond_sword", sword.id());
        assertEquals(2, sword.count());
        assertEquals("[damage=12]", sword.componentsSnbt());

        IngredientSpec tag = IngredientSpec.parse("3x #c:ingots/iron");
        assertInstanceOf(IngredientSpec.TagRef.class, tag);
        assertEquals(3, tag.count());
        assertEquals("c:ingots/iron", ((IngredientSpec.TagRef) tag).tagId());

        // Custom mod schema (Create crushing) with chance outputs + replace_input
        RecipeSchema crushing = new RecipeSchema("create:crushing", "Create crushing wheel", List.of(
                new RecipeSchema.Field("input", "ingredients", RecipeSchema.Role.INPUT_ITEM_LIST, true, null, "Inputs"),
                new RecipeSchema.Field("outputs", "results", RecipeSchema.Role.OUTPUT_CHANCE_LIST, true, null, "Outputs"),
                new RecipeSchema.Field("time", "processing_time", RecipeSchema.Role.INT, false, 150, "Ticks")
        ));
        JsonObject recipeJson = crushing.serialize(Map.of(
                "input", List.of("#c:ores/iron"),
                "outputs", List.of(
                        Map.of("item", "minecraft:raw_iron", "count", 2),
                        Map.of("item", "minecraft:cobblestone", "chance", 0.25)
                )
        ));
        assertEquals("create:crushing", recipeJson.get("type").getAsString());
        assertEquals(150, recipeJson.get("processing_time").getAsInt());
        assertTrue(crushing.replaceInJson(recipeJson, true, "#c:ores/iron", "#c:ores/gold"));
        assertEquals("c:ores/gold", recipeJson.getAsJsonArray("ingredients").get(0).getAsJsonObject().get("tag").getAsString());

        // Worldgen compiler
        WorldgenCompiler.CompiledOreDatapack ore = WorldgenCompiler.compileOre(new WorldgenCompiler.OreSpec(
                "my_pack:ruby_ore",
                List.of(new WorldgenCompiler.OreTarget("#minecraft:stone_ore_replaceables", "my_pack:ruby_ore")),
                List.of("#minecraft:is_overworld"),
                8, 6, -32, 48, "triangle", 0.0, "underground_ores"
        ));
        assertEquals("data/my_pack/worldgen/configured_feature/ruby_ore.json", ore.configuredFeaturePath());
        assertEquals("neoforge:add_features", ore.neoForgeBiomeModifierJson().get("type").getAsString());
    }

    @Test
    void lualsStubAndOfflineHtmlGeneration(@TempDir Path tempDir) throws Exception {
        DocModel model = new DocModel();
        model.addLiteralAlias("ItemId", List.of("minecraft:stone", "minecraft:diamond_sword"));
        model.addGlobal("luacore", "LuaCoreRoot");
        model.addClass(new DocModel.ClassDoc(
                "LuaCoreRoot",
                "Root entry point for LuaCore scripts",
                List.of(new DocModel.FieldDoc("version", "string", "LuaCore version")),
                List.of(new DocModel.FunctionDoc("reload", "Reload scripts", List.of(), "nil", false))
        ));
        model.addEvent(new DocModel.EventDoc("block.right_clicked", "common", true, "BlockId", "BlockClickEvent", "Fired on block right click"));

        LuaLSStubGenerator.generate(model, tempDir);
        assertTrue(Files.isRegularFile(tempDir.resolve(".luarc.json")));
        assertTrue(Files.isRegularFile(tempDir.resolve(".luacore/types/luacore_api.lua")));
        assertTrue(Files.isRegularFile(tempDir.resolve(".luacore/types/alias_ItemId.lua")));

        Path html = OfflineHtmlDocGenerator.generate(model, tempDir.resolve("exported/docs.html"));
        String content = Files.readString(html);
        assertTrue(content.contains("LuaCoreRoot"));
        assertTrue(content.contains("block.right_clicked"));
    }

    @Test
    void profilerAndPriorityWeights() {
        assertEquals(200, EventPriority.parseWeight("HIGHEST", 0));
        assertEquals(42, EventPriority.parseWeight("42", 0));
    }

    @Test
    void base64AndPixelArtTextureDecoding() throws Exception {
        // 1. Render a 4x4 pixel art PNG and verify exact pixels + transparency
        byte[] pixelPng = TextureDecoder.renderPixelArtPng(
                Map.of(".", "transparent", "R", "#FF2244", "G", "#80FFD700"),
                List.of(
                        "..RR",
                        ".RGR",
                        ".RG.",
                        "...."
                )
        );
        assertTrue(pixelPng.length > 8);
        assertEquals((byte) 0x89, pixelPng[0]);
        assertEquals((byte) 'P', pixelPng[1]);

        var decodedImg = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(pixelPng));
        assertEquals(4, decodedImg.getWidth());
        assertEquals(4, decodedImg.getHeight());
        assertEquals(0x00000000, decodedImg.getRGB(0, 0));
        assertEquals(0xFFFF2244, decodedImg.getRGB(2, 0));
        assertEquals(0x80FFD700, decodedImg.getRGB(2, 1));

        // 2. Round-trip through Base64 with data URI prefix + multiline whitespace
        String b64 = "data:image/png;base64,\n  " + TextureDecoder.encodePngToBase64(pixelPng) + "\n";
        byte[] fromB64 = TextureDecoder.decodeBase64Png(b64);
        var fromB64Img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(fromB64));
        assertEquals(4, fromB64Img.getWidth());
        assertEquals(0xFFFF2244, fromB64Img.getRGB(2, 0));

        // 3. Asset path normalization & error handling
        assertEquals("assets/my_pack/textures/item/ruby_blade.png",
                TextureDecoder.normalizeTextureAssetPath("my_pack:item/ruby_blade"));
        assertThrows(IllegalArgumentException.class, () -> TextureDecoder.decodeBase64Png("not_valid_base64!!!"));
    }

    @Test
    void cobaltVmNeverPoisonsAfter300UnhandledErrorsAndCircuitBreakerMutesSpam(@TempDir Path tempDir) throws Exception {
        LuaCoreRuntime runtime = new LuaCoreRuntime(tempDir.resolve("config"), false);

        // 1. Direct invokeFunction: throw 300 unhandled errors (previously poisoned VM at #199 with `stack overflow`!)
        LuaFunction badFn = runtime.eval("@boom.lua", "return function() error('boom') end", ScriptSide.SERVER).checkFunction();
        for (int i = 0; i < 300; i++) {
            LuaError err = assertThrows(LuaError.class, () -> runtime.invokeFunction(badFn));
            assertFalse(err.getMessage().contains("stack overflow"),
                    "VM poisoned on iteration " + i + ": " + err.getMessage());
        }
        // VM must still execute fresh code cleanly after 300 errors!
        LuaValue ok = runtime.eval("@ok.lua", "return 123 + 456", ScriptSide.SERVER);
        assertEquals(579, ok.toInteger());

        // 2. LuaEventBus circuit-breaker: spam 100 failing ticks -> must mute after threshold (25) and never poison VM!
        List<String> logged = new ArrayList<>();
        List<Integer> tripped = new ArrayList<>();
        runtime.eventBus().setErrorReporter((l, e) -> logged.add(e.getMessage()));
        runtime.eventBus().setCircuitBreakerReporter((l, count) -> tripped.add(count));
        runtime.eval("@tick_err.lua", """
                luacore.events.on("server.tick", function(e)
                    local x = nil
                    return #x
                end)
                """, ScriptSide.SERVER);
        for (int i = 0; i < 100; i++) {
            runtime.dispatchLuaEvent("server.tick", null, false, new LuaTable());
        }
        assertEquals(1, runtime.eventBus().mutedListenerCount());
        assertEquals(List.of(25), tripped);
        assertEquals(5, logged.size(), "Error logs should cap at MAX_CONSECUTIVE_LOGGED_ERRORS");
        assertEquals(99, runtime.eval("@after_cb.lua", "return 99", ScriptSide.SERVER).toInteger());
    }

    @Test
    void utf8CyrillicChineseAndUnicodeRoundTripLosslessly(@TempDir Path tempDir) throws Exception {
        LuaCoreRuntime runtime = new LuaCoreRuntime(tempDir.resolve("config"), false);
        List<String> printed = new ArrayList<>();
        runtime.setLogSink((lvl, msg) -> printed.add(msg));

        // 1. Lua literals with Cyrillic, Chinese, em-dash, guillemets & bullet -> Java
        LuaValue val = runtime.eval("@utf8.lua", """
                local title = "Кровавый Клинок — «Седьмое Сердце» • 血刃"
                print(title)
                luacore.shared.ru_tbl = { ["ключ"] = title, list = { "Привет", "Мир — тест" } }
                return title
                """, ScriptSide.SERVER);
        String expected = "Кровавый Клинок — «Седьмое Сердце» • 血刃";
        assertEquals(expected, LuaUtf8.toJava(val));
        assertEquals(expected, printed.get(0));

        // 2. Java -> Lua UTF-8 string comparison (e.g. chat triggers "!кровь" & "седьмое сердце")
        LuaTable chatPayload = new LuaTable();
        chatPayload.rawset("message", LuaUtf8.toLua("!кровь седьмое сердце"));
        LuaFunction matcher = runtime.eval("@chat_match.lua", """
                return function(e)
                    return e.message == "!кровь седьмое сердце" and (string.find(e.message, "седьмое сердце", 1, true) ~= nil)
                end
                """, ScriptSide.SERVER).checkFunction();
        assertTrue(runtime.invokeFunction(matcher, chatPayload).toBoolean());

        // 3. LuaValueCodec & luacore.json round-trip
        @SuppressWarnings("unchecked")
        Map<String, Object> decodedMap = (Map<String, Object>) LuaValueCodec.toJava(runtime.sharedTable().rawget("ru_tbl"));
        assertEquals(expected, decodedMap.get("ключ"));
        LuaValue jsonOut = runtime.eval("@json_utf8.lua", """
                local enc = luacore.json.encode({ name = "Альманах Жилы — Глава I", lang = "中文" })
                local dec = luacore.json.decode(enc)
                return dec.name .. "|" .. dec.lang
                """, ScriptSide.SERVER);
        assertEquals("Альманах Жилы — Глава I|中文", LuaUtf8.toJava(jsonOut));
    }

    @Test
    void callablePlayersTableSupportsBothMethodAndPropertyStyles(@TempDir Path tempDir) throws Exception {
        LuaCoreRuntime runtime = new LuaCoreRuntime(tempDir.resolve("config"), false);
        LuaTable srv = new LuaTable();
        LuaTable players = new LuaTable();
        players.rawset(1, LuaUtf8.toLua("Alice"));
        players.rawset(2, LuaUtf8.toLua("Bob"));
        LuaTable listMt = new LuaTable();
        listMt.rawset("__call", LibFunction.createV((s, args) -> players));
        players.setMetatable(runtime.state(), listMt);
        srv.rawset("players", players);
        runtime.sharedTable().rawset("srv", srv);

        LuaValue out = runtime.eval("@players_dual.lua", """
                local s = luacore.shared.srv
                local a = #s.players
                local b = #s:players()
                local c = #s.players()
                local names = ""
                for _, n in ipairs(s.players) do names = names .. n .. "," end
                return a .. ":" .. b .. ":" .. c .. ":" .. names
                """, ScriptSide.SERVER);
        assertEquals("2:2:2:Alice,Bob,", LuaUtf8.toJava(out));
    }

    @Test
    void multiTagBiomeHolderSetsAndStructuresCompilerWorkCleanly() {
        // 1. Multi-#tag list MUST split into separate valid string HolderSets (never `["#a", "#b"]`!)
        var sets = WorldgenCompiler.splitSafeBiomeHolderSets(
                List.of("#sanguis:is_crimson_threshold", "#sanguis:is_echoing_ossuary", "minecraft:plains", "minecraft:desert"));
        assertEquals(3, sets.size());
        assertTrue(sets.get(0).isJsonPrimitive());
        assertEquals("#sanguis:is_crimson_threshold", sets.get(0).getAsString());
        assertTrue(sets.get(1).isJsonPrimitive());
        assertEquals("#sanguis:is_echoing_ossuary", sets.get(1).getAsString());
        assertTrue(sets.get(2).isJsonArray());
        assertEquals(2, sets.get(2).getAsJsonArray().size());

        // 2. StructureCompiler with multi-#tag biomes generates composite biome tag + pool + structure + structure_set!
        StructureCompiler.StructureDef sDef = new StructureCompiler.StructureDef(
                "my_pack:blood_altar", null, null,
                List.of(List.of("###", "#A#", "###")),
                Map.of("#", "minecraft:stone_bricks", "A", "minecraft:oak_stairs[facing=north,half=bottom]"),
                false, true,
                List.of("#sanguis:is_crimson_threshold", "#sanguis:is_echoing_ossuary"),
                "surface_structures", "beard_thin", "rigid", "WORLD_SURFACE_WG", 0, 24, 8, 0, 1, 80
        );
        Map<String, JsonObject> files = StructureCompiler.compileWorldgenDatapack(sDef);
        assertTrue(files.containsKey("data/my_pack/tags/worldgen/biome/has_structure_blood_altar.json"));
        assertTrue(files.containsKey("data/my_pack/worldgen/template_pool/blood_altar.json"));
        assertTrue(files.containsKey("data/my_pack/worldgen/structure/blood_altar.json"));
        assertTrue(files.containsKey("data/my_pack/worldgen/structure_set/blood_altar.json"));
        assertEquals("#my_pack:has_structure_blood_altar",
                files.get("data/my_pack/worldgen/structure/blood_altar.json").get("biomes").getAsString());

        var parsedState = StructureCompiler.parseBlockStateSpec("minecraft:oak_stairs[facing=north,half=bottom]");
        assertEquals("minecraft:oak_stairs", parsedState.blockId());
        assertEquals("north", parsedState.properties().get("facing"));
        assertEquals("bottom", parsedState.properties().get("half"));

        // 3. Procedural tinted MobEffect/Curios icon generator
        byte[] icon = TextureDecoder.generateTintedIconPng(0xCC2244, 18);
        assertTrue(icon.length > 50);
        assertEquals((byte) 0x89, icon[0]);

        // 4. StageStore persistence hooks & ClassFilter NeoForge event allowlist
        StageStore store = new StageStore();
        int[] dirtyCount = {0};
        store.setOnChange(() -> dirtyCount[0]++);
        UUID u = UUID.randomUUID();
        assertTrue(store.add(u, "act_one"));
        assertEquals(1, dirtyCount[0]);
        Map<UUID, Set<String>> snap = store.snapshotAll();
        StageStore restored = new StageStore();
        restored.loadAllWithoutNotify(new LinkedHashMap<>(snap));
        assertTrue(restored.has(u, "act_one"));

        ClassFilter cf = new ClassFilter();
        assertTrue(cf.isAllowed("net.neoforged.neoforge.event.entity.living.LivingHealEvent"));
        assertFalse(cf.isAllowed("java.lang.Runtime"));
    }
}
