-- Auto-Promotion Dual-Engine Content Example!
-- At game boot: registered 100% natively in BuiltInRegistries.
-- Added while Minecraft is running + `/luacore reload`: spawns IMMEDIATELY via Dynamic Carriers with ZERO restart!

local helpers = require("helpers")

-- 1. Custom Item (Sword) with inline 16x16 Pixel-Art texture (ZERO external PNG files needed!)
luacore.items.register("my_pack:ruby_blade", {
    type = "sword",
    mode = "auto",
    name = "<red><bold>Ruby Flameblade</bold></red>",
    durability = 2048,
    rarity = "epic",
    glow = true,
    fire_resistant = true,
    texture_pixels = {
        palette = {
            ["."] = "transparent",
            ["R"] = "#E61C42",
            ["L"] = "#FF6B81",
            ["D"] = "#9B0F2B",
            ["G"] = "#FFD700",
            ["H"] = "#6E3B1E",
        },
        rows = {
            "..............LR",
            ".............LRR",
            "............LRRD",
            "...........LRRD.",
            "..........LRRD..",
            ".........LRRD...",
            "........LRRD....",
            ".......LRRD.....",
            "......LRRD......",
            "....G.RRD.......",
            ".....GGD........",
            "....HGG.........",
            "...HH.G.........",
            "..HH............",
            ".GG.............",
            "................",
        },
    },
    tooltips = {
        "<gray>Forged with LuaCore's Zero-Restart Dual-Engine.</gray>",
        "<gold>Ignites enemies on hit and heals on right-click.</gold>",
    },
    on_hurt_enemy = function(ctx)
        ctx.target:set_on_fire(5)
    end,
    on_use = function(ctx)
        if not ctx.is_client then
            ctx.player:heal(4)
            helpers.announce(ctx.player, "<green>Ruby Flameblade restored 2 hearts!</green>")
        end
        return true
    end,
})

-- 2. Custom Food Item
luacore.items.register("my_pack:crystal_berry", {
    type = "basic",
    name = "<aqua>Crystal Berry</aqua>",
    max_stack_size = 32,
    food = {
        nutrition = 6,
        saturation = 0.8,
        always_edible = true,
        fast = true,
    },
})

-- 3. Zero-Restart Interactive Container Menu (ALWAYS works with zero restart!)
luacore.menus.register("my_pack:ruby_infuser_menu", {
    title = "Ruby Infuser",
    width = 176,
    height = 166,
    player_inventory = true,
    slots = {
        { index = 0, x = 44, y = 35, kind = "input" },
        { index = 1, x = 116, y = 35, kind = "output" },
    },
    bars = {
        { id = "energy", kind = "energy", x = 12, y = 18, w = 12, h = 52, color = "#FF4455" },
        { id = "progress", kind = "progress", x = 72, y = 39, w = 32, h = 8, color = "#44FF88", data_key = "progress", max_value = 100 },
    },
    buttons = {
        { id = "infuse", x = 66, y = 56, w = 44, h = 16, label = "Infuse" },
    },
    on_button = function(ctx)
        if ctx.button_id == "infuse" then
            ctx.player:tell("<aqua>Infusion triggered at " .. tostring(ctx.pos) .. "!</aqua>")
        end
    end,
})

-- 4. Custom Block with BlockEntity (Energy + Inventory + Auto-Opening Menu + Server Tick!)
luacore.blocks.register("my_pack:ruby_infuser", {
    name = "Ruby Infuser",
    hardness = 3.5,
    resistance = 6.0,
    requires_tool = true,
    sound = "metal",
    light = 7,
    block_entity = {
        tick_interval = 20,
        inventory_slots = 2,
        energy_capacity = 10000,
        menu = "my_pack:ruby_infuser_menu",
    },
    on_server_tick = function(ctx)
        -- Passively generate 25 FE every second
        ctx.be:receive_energy(25)
    end,
})

-- 5. Reusable material set via require("helpers")
helpers.register_metal_set("orichalcum", "Orichalcum")
