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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;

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
}
