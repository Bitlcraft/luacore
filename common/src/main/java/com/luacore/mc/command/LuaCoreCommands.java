package com.luacore.mc.command;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.platform.PlatformServices;
import com.luacore.runtime.dsl.ItemSpec;
import com.luacore.runtime.dsl.TextureDecoder;
import com.luacore.runtime.profiler.LuaProfiler;
import com.luacore.runtime.vm.LuaUtf8;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.ValueFactory;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * Built-in `/luacore` (and `/lc` alias) command suite:
 *   /luacore reload [all|scripts|content|lang|config]
 *   /luacore hand / offhand
 *   /luacore give <player> <id> [count]   (works for BOTH native and zero-restart dynamic items!)
 *   /luacore packmode [mode]
 *   /luacore dump                         (generates LuaLS ---@meta + .luarc.json!)
 *   /luacore docs                         (generates offline single-file HTML modpack docs!)
 *   /luacore profile [start|stop|top]
 *   /luacore stage <add|remove|list> <player> [stage]
 *   /luacore help
 */
public final class LuaCoreCommands {
    private LuaCoreCommands() {}

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_ALL_ITEMS = (ctx, builder) -> {
        var mod = LuaCoreMod.getOrNull();
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
        if (mod != null) {
            mod.contentManager().allItems().forEach(d -> ids.add(d.id()));
            mod.contentManager().allBlocks().forEach(d -> { if (!d.noItem()) ids.add(d.id()); });
        }
        BuiltInRegistries.ITEM.keySet().forEach(rl -> ids.add(rl.toString()));
        return SharedSuggestionProvider.suggest(ids, builder);
    };

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_ALL_ENTITIES = (ctx, builder) -> {
        var mod = LuaCoreMod.getOrNull();
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
        if (mod != null) {
            mod.contentManager().allEntities().forEach(d -> ids.add(d.id()));
        }
        BuiltInRegistries.ENTITY_TYPE.keySet().forEach(rl -> ids.add(rl.toString()));
        return SharedSuggestionProvider.suggest(ids, builder);
    };

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root = Commands.literal("luacore")
                .then(Commands.literal("help").executes(ctx -> {
                    ctx.getSource().sendSuccess(() -> Component.literal(
                            "LuaCore Commands: /luacore mods | reload | reload_textures | hand | offhand | give | summon | encode_texture | packmode | dump | docs | profile | stage\n"
                                    + "Docs: https://bitlcraft.github.io/luacore/").withStyle(ChatFormatting.AQUA), false);
                    return 1;
                }))
                .then(Commands.literal("mods").executes(ctx -> listLuaMods(ctx.getSource())))
                .then(Commands.literal("encode_texture")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.argument("asset_path", StringArgumentType.greedyString())
                                .executes(ctx -> encodeTexture(ctx.getSource(), StringArgumentType.getString(ctx, "asset_path")))))
                .then(Commands.literal("hand").executes(ctx -> inspectHand(ctx.getSource(), InteractionHand.MAIN_HAND)))
                .then(Commands.literal("offhand").executes(ctx -> inspectHand(ctx.getSource(), InteractionHand.OFF_HAND)))
                .then(Commands.literal("reload")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> doReload(ctx.getSource(), "all"))
                        .then(Commands.argument("scope", StringArgumentType.word())
                                .executes(ctx -> doReload(ctx.getSource(), StringArgumentType.getString(ctx, "scope")))))
                .then(Commands.literal("reload_textures")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> {
                            MinecraftServer srv = ctx.getSource().getServer();
                            LuaCoreMod.get().syncServerPackToAll(srv, true);
                            int count = srv.getPlayerList().getPlayers().size();
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "[LuaCore] Pushed updated pack & triggered texture reload for " + count + " player(s).")
                                    .withStyle(ChatFormatting.GREEN), true);
                            return count;
                        })
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> {
                                    var players = EntityArgument.getPlayers(ctx, "targets");
                                    for (ServerPlayer sp : players) {
                                        LuaCoreMod.get().syncServerPackToPlayer(sp, true);
                                    }
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "[LuaCore] Pushed updated pack & triggered texture reload for " + players.size() + " player(s).")
                                            .withStyle(ChatFormatting.GREEN), true);
                                    return players.size();
                                })))
                .then(Commands.literal("packmode")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> {
                            String cur = LuaCoreMod.get().config().common().packMode;
                            ctx.getSource().sendSuccess(() -> Component.literal("Active packmode: " + cur).withStyle(ChatFormatting.GOLD), false);
                            return 1;
                        })
                        .then(Commands.argument("mode", StringArgumentType.word())
                                .executes(ctx -> {
                                    String mode = StringArgumentType.getString(ctx, "mode");
                                    LuaCoreMod.get().setPackMode(mode, ctx.getSource().getServer());
                                    ctx.getSource().sendSuccess(() -> Component.literal("Switched packmode to '" + mode + "' and reloaded scripts.").withStyle(ChatFormatting.GREEN), true);
                                    return 1;
                                })))
                .then(Commands.literal("give")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.argument("target", EntityArgument.player())
                                .then(Commands.argument("item_id", ResourceLocationArgument.id())
                                        .suggests(SUGGEST_ALL_ITEMS)
                                        .executes(ctx -> giveItem(ctx.getSource(), EntityArgument.getPlayer(ctx, "target"),
                                                ResourceLocationArgument.getId(ctx, "item_id"), 1))
                                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 6400))
                                                .executes(ctx -> giveItem(ctx.getSource(), EntityArgument.getPlayer(ctx, "target"),
                                                        ResourceLocationArgument.getId(ctx, "item_id"),
                                                        IntegerArgumentType.getInteger(ctx, "count")))))))
                .then(Commands.literal("summon")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.argument("entity_id", ResourceLocationArgument.id())
                                .suggests(SUGGEST_ALL_ENTITIES)
                                .executes(ctx -> summonEntity(ctx.getSource(), ResourceLocationArgument.getId(ctx, "entity_id"),
                                        ctx.getSource().getPosition()))
                                .then(Commands.argument("pos", Vec3Argument.vec3())
                                        .executes(ctx -> summonEntity(ctx.getSource(), ResourceLocationArgument.getId(ctx, "entity_id"),
                                                Vec3Argument.getVec3(ctx, "pos"))))))
                .then(Commands.literal("dump")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> {
                            try {
                                Path out = LuaCoreMod.get().dumpLuaLSTypes();
                                ctx.getSource().sendSuccess(() -> Component.literal(
                                        "[LuaCore] Generated LuaLS ---@meta stubs & .luarc.json in: " + out)
                                        .withStyle(ChatFormatting.GREEN), false);
                                return 1;
                            } catch (Exception e) {
                                ctx.getSource().sendFailure(Component.literal("Failed generating LuaLS stubs: " + e.getMessage()));
                                return 0;
                            }
                        }))
                .then(Commands.literal("docs")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> {
                            try {
                                Path out = LuaCoreMod.get().generateOfflineHtmlDocs();
                                ctx.getSource().sendSuccess(() -> Component.literal(
                                        "[LuaCore] Generated offline HTML modpack reference: " + out)
                                        .withStyle(ChatFormatting.GREEN), false);
                                return 1;
                            } catch (Exception e) {
                                ctx.getSource().sendFailure(Component.literal("Failed generating offline docs: " + e.getMessage()));
                                return 0;
                            }
                        }))
                .then(Commands.literal("profile")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("start").executes(ctx -> {
                            LuaCoreMod.get().runtime().profiler().start();
                            ctx.getSource().sendSuccess(() -> Component.literal("[LuaCore] Profiler started.").withStyle(ChatFormatting.YELLOW), false);
                            return 1;
                        }))
                        .then(Commands.literal("stop").executes(ctx -> printProfiler(ctx.getSource(), true)))
                        .then(Commands.literal("top").executes(ctx -> printProfiler(ctx.getSource(), false))))
                .then(Commands.literal("stage")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("add")
                                .then(Commands.argument("target", EntityArgument.player())
                                        .then(Commands.argument("stage", StringArgumentType.word())
                                                .executes(ctx -> {
                                                    ServerPlayer p = EntityArgument.getPlayer(ctx, "target");
                                                    String st = StringArgumentType.getString(ctx, "stage");
                                                    LuaCoreMod.get().runtime().stageStore().add(p.getUUID(), st);
                                                    PlatformServices.INSTANCE.syncStagesToPlayer(p, LuaCoreMod.get().runtime().stageStore().getAll(p.getUUID()));
                                                    ctx.getSource().sendSuccess(() -> Component.literal("Added stage '" + st + "' to " + p.getGameProfile().getName()), true);
                                                    return 1;
                                                }))))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("target", EntityArgument.player())
                                        .then(Commands.argument("stage", StringArgumentType.word())
                                                .executes(ctx -> {
                                                    ServerPlayer p = EntityArgument.getPlayer(ctx, "target");
                                                    String st = StringArgumentType.getString(ctx, "stage");
                                                    LuaCoreMod.get().runtime().stageStore().remove(p.getUUID(), st);
                                                    PlatformServices.INSTANCE.syncStagesToPlayer(p, LuaCoreMod.get().runtime().stageStore().getAll(p.getUUID()));
                                                    ctx.getSource().sendSuccess(() -> Component.literal("Removed stage '" + st + "' from " + p.getGameProfile().getName()), true);
                                                    return 1;
                                                }))))
                        .then(Commands.literal("list")
                                .then(Commands.argument("target", EntityArgument.player())
                                        .executes(ctx -> {
                                            ServerPlayer p = EntityArgument.getPlayer(ctx, "target");
                                            Set<String> stages = LuaCoreMod.get().runtime().stageStore().getAll(p.getUUID());
                                            ctx.getSource().sendSuccess(() -> Component.literal("Stages for " + p.getGameProfile().getName() + ": " + stages), false);
                                            return 1;
                                        }))));

        var mainNode = dispatcher.register(root);
        dispatcher.register(Commands.literal("lc").redirect(mainNode));

        // Register Lua-defined top-level basic commands (`luacore.commands.basic("heal", fn)`)
        for (String cmdName : LuaCoreMod.get().registeredBasicCommands()) {
            registerBasicCommandNode(dispatcher, cmdName);
        }
    }

    private static int listLuaMods(CommandSourceStack source) {
        LuaCoreMod mod = LuaCoreMod.get();
        var all = mod.modManager().allMods();
        source.sendSuccess(() -> Component.literal("=== LuaCore Mods (" + all.size() + " total, "
                + mod.modManager().activeMods().size() + " active) ===").withStyle(ChatFormatting.GOLD), false);
        for (var c : all) {
            ChatFormatting fmt = switch (c.status()) {
                case ENABLED_NATIVE -> ChatFormatting.GREEN;
                case ENABLED_DYNAMIC -> ChatFormatting.YELLOW;
                case ENABLED_SCRIPT_ONLY -> ChatFormatting.AQUA;
                case MISSING_DEPENDENCY, CONFLICT, ERROR -> ChatFormatting.RED;
                default -> ChatFormatting.GRAY;
            };
            String extra = c.missingDependencies().isEmpty() ? ""
                    : " [missing: " + String.join(", ", c.missingDependencies()) + "]";
            source.sendSuccess(() -> Component.literal(" - " + c.name() + " (" + c.id() + " v" + c.version()
                    + " #" + c.shortHash() + ") — " + c.status().enLabel() + extra).withStyle(fmt), false);
        }
        return all.size();
    }

    public static void registerBasicCommandNode(CommandDispatcher<CommandSourceStack> dispatcher, String cmdName) {
        if (dispatcher.getRoot().getChild(cmdName) != null) {
            return;
        }
        dispatcher.register(Commands.literal(cmdName)
                .executes(ctx -> fireBasicCommand(ctx.getSource(), cmdName, ""))
                .then(Commands.argument("input", StringArgumentType.greedyString())
                        .executes(ctx -> fireBasicCommand(ctx.getSource(), cmdName, StringArgumentType.getString(ctx, "input")))));
    }

    /**
     * Dynamically mounts Lua-registered top-level commands (e.g. `/heal`) onto the live server dispatcher
     * and pushes updated Tab-completion trees to all online players!
     */
    public static void syncBasicCommandsLive(MinecraftServer server) {
        if (server == null) return;
        if (server.getCommands() != null) {
            CommandDispatcher<CommandSourceStack> dispatcher = server.getCommands().getDispatcher();
            for (String cmdName : LuaCoreMod.get().registeredBasicCommands()) {
                registerBasicCommandNode(dispatcher, cmdName);
            }
            if (server.getPlayerList() != null) {
                for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                    server.getCommands().sendCommands(player);
                }
            }
        }
    }

    private static int fireBasicCommand(CommandSourceStack src, String name, String input) {
        LuaCoreMod mod = LuaCoreMod.get();
        LuaTable payload = new LuaTable();
        payload.rawset("command", LuaUtf8.toLua(name));
        payload.rawset("input", LuaUtf8.toLua(input));
        payload.rawset("server", WorldBridge.wrapServer(src.getServer()));
        if (src.getEntity() instanceof ServerPlayer sp) {
            payload.rawset("player", WorldBridge.wrapPlayer(sp));
        }
        java.util.List<String> caughtErrors = new java.util.ArrayList<>();
        var prevReporter = mod.runtime().eventBus().errorReporter();
        mod.runtime().eventBus().setErrorReporter((listener, err) -> {
            if ("server.basic_command".equals(listener.eventId()) && name.equals(listener.targetId())) {
                caughtErrors.add(listener.sourceLocation() + ": " + err.getMessage());
            }
            if (prevReporter != null) prevReporter.accept(listener, err);
        });
        try {
            var res = mod.runtime().dispatchLuaEvent("server.basic_command", name, true, payload);
            if (!caughtErrors.isEmpty()) {
                for (String errMsg : caughtErrors) {
                    src.sendFailure(Component.literal("[LuaCore] /" + name + " error: " + errMsg));
                }
                return 0;
            }
            return res.isCancelled() ? 0 : 1;
        } catch (Throwable t) {
            src.sendFailure(Component.literal("[LuaCore] /" + name + " failed: " + t.getMessage()));
            mod.reportScriptError("Basic command /" + name, t);
            return 0;
        } finally {
            mod.runtime().eventBus().setErrorReporter(prevReporter);
        }
    }

    private static int summonEntity(CommandSourceStack src, ResourceLocation id, Vec3 pos) {
        Entity spawned = WorldBridge.spawnAnyEntity(src.getLevel(), id.toString(), pos.x, pos.y, pos.z);
        if (spawned == null) {
            src.sendFailure(Component.literal("Unknown native or dynamic LuaCore entity: " + id));
            return 0;
        }
        src.sendSuccess(() -> Component.literal("Summoned " + id + " at " + String.format("(%.1f, %.1f, %.1f)", pos.x, pos.y, pos.z))
                .withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int doReload(CommandSourceStack src, String scope) {
        String report = LuaCoreMod.get().hotReload(src.getServer(), scope);
        src.sendSuccess(() -> Component.literal(report).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int giveItem(CommandSourceStack src, ServerPlayer target, ResourceLocation requestedId, int count) {
        String resolvedId = requestedId.toString();
        ItemStack stack = ItemBridge.fromItemSpec(ItemSpec.parse(resolvedId).withCount(count));

        // Convenience fallback: if player omitted namespace (e.g. `ruby_infuser` -> `minecraft:ruby_infuser`),
        // look up matching path across registered LuaCore custom items & blocks!
        if (stack.isEmpty() && "minecraft".equals(requestedId.getNamespace())) {
            String path = requestedId.getPath();
            var cm = LuaCoreMod.get().contentManager();
            String match = cm.allItems().stream()
                    .map(d -> d.id())
                    .filter(id -> id.endsWith(":" + path))
                    .findFirst()
                    .orElseGet(() -> cm.allBlocks().stream()
                            .map(d -> d.id())
                            .filter(id -> id.endsWith(":" + path))
                            .findFirst()
                            .orElse(null));
            if (match != null) {
                resolvedId = match;
                stack = ItemBridge.fromItemSpec(ItemSpec.parse(match).withCount(count));
            }
        }

        if (stack.isEmpty()) {
            src.sendFailure(Component.literal("Unknown native or dynamic LuaCore item: " + requestedId));
            return 0;
        }
        if (!target.getInventory().add(stack)) {
            target.drop(stack, false);
        }
        final String givenId = resolvedId;
        src.sendSuccess(() -> Component.literal("Gave " + count + "x " + givenId + " to " + target.getGameProfile().getName())
                .withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int inspectHand(CommandSourceStack src, InteractionHand hand) {
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            src.sendFailure(Component.literal("Only players can run /luacore hand"));
            return 0;
        }
        ItemStack stack = player.getItemInHand(hand);
        String luaSpec = ItemBridge.formatLuaSpec(stack);
        String logicalId = ItemBridge.logicalItemId(stack);
        String modId = logicalId.contains(":") ? logicalId.substring(0, logicalId.indexOf(':')) : "minecraft";

        player.sendSystemMessage(Component.literal("=== LuaCore Hand Inspector ===").withStyle(ChatFormatting.GOLD));
        player.sendSystemMessage(copyableLine("Item: ", luaSpec, ChatFormatting.GREEN));
        player.sendSystemMessage(copyableLine("Mod:  ", "\"@" + modId + "\"", ChatFormatting.AQUA));
        List<TagKey<Item>> tags = stack.getTags().toList();
        if (!tags.isEmpty()) {
            player.sendSystemMessage(Component.literal("Tags:").withStyle(ChatFormatting.YELLOW));
            for (TagKey<Item> tag : tags) {
                player.sendSystemMessage(copyableLine("  - ", "\"#" + tag.location() + "\"", ChatFormatting.YELLOW));
            }
        }
        return 1;
    }

    private static Component copyableLine(String prefix, String value, ChatFormatting color) {
        return Component.literal(prefix).withStyle(ChatFormatting.GRAY)
                .append(Component.literal(value).withStyle(style -> style
                        .withColor(color)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, value))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Click to copy Lua literal")))));
    }

    private static int encodeTexture(CommandSourceStack src, String relPath) {
        try {
            Path assetsRoot = LuaCoreMod.get().folders().assetsDir().toAbsolutePath().normalize();
            Path target = assetsRoot.resolve(relPath.trim()).toAbsolutePath().normalize();
            if (!target.startsWith(assetsRoot) || !java.nio.file.Files.isRegularFile(target)) {
                src.sendFailure(Component.literal("PNG file not found under luacore/assets/: " + relPath));
                return 0;
            }
            byte[] normalizedPng = TextureDecoder.decodeBase64Png(
                    TextureDecoder.encodePngToBase64(java.nio.file.Files.readAllBytes(target)));
            String b64 = TextureDecoder.encodePngToBase64(normalizedPng);
            Path outFile = LuaCoreMod.get().folders().exportedDir().resolve("encoded_texture.txt");
            java.nio.file.Files.createDirectories(outFile.getParent());
            java.nio.file.Files.writeString(outFile, b64, java.nio.charset.StandardCharsets.UTF_8);

            src.sendSuccess(() -> Component.literal("[LuaCore] Encoded PNG (" + b64.length() + " chars) -> ")
                    .withStyle(ChatFormatting.GREEN)
                    .append(Component.literal("[Click to Copy Base64]").withStyle(style -> style
                            .withColor(ChatFormatting.AQUA)
                            .withUnderlined(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, b64))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                    Component.literal("Also saved to " + outFile))))), false);
            return 1;
        } catch (Exception e) {
            src.sendFailure(Component.literal("Failed encoding texture: " + e.getMessage()));
            return 0;
        }
    }

    private static int printProfiler(CommandSourceStack src, boolean stop) {
        LuaProfiler profiler = LuaCoreMod.get().runtime().profiler();
        List<LuaProfiler.ProfileSample> top = stop ? profiler.stopAndSnapshot(10) : profiler.snapshot(10);
        src.sendSuccess(() -> Component.literal("=== LuaCore Profiler (" + (stop ? "Stopped" : "Live") + ") ===").withStyle(ChatFormatting.GOLD), false);
        if (top.isEmpty()) {
            src.sendSuccess(() -> Component.literal("No samples recorded yet.").withStyle(ChatFormatting.GRAY), false);
            return 1;
        }
        for (LuaProfiler.ProfileSample sample : top) {
            String line = String.format("  %.3f ms total | %.3f ms avg | %.3f ms peak | %d calls — %s",
                    sample.totalMs(), sample.avgMs(), sample.maxMs(), sample.calls(), sample.key());
            src.sendSuccess(() -> Component.literal(line).withStyle(ChatFormatting.WHITE), false);
        }
        return 1;
    }
}
