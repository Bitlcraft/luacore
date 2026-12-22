-- Events, Persistent Data (`player.data`), Post-Chat Hook & Server-Synced HUD (Painter v2)

local helpers = require("helpers")

-- First-join kit + HUD setup using ergonomic `player.data` metatable (works in 1.21.1!)
luacore.events.on("player.logged_in", function(e)
    local p = e.player
    if not p.data.joined_before then
        p.data.joined_before = true
        p:give("my_pack:crystal_berry")
        p:add_stage("starter")
        helpers.announce(p, "<aqua>Welcome! Run <yellow>/luacore hand</yellow> to inspect held items.</aqua>")
    end

    -- Server-synced HUD overlay (Painter v2)
    p:hud_set("pack_banner", {
        type = "text",
        x = 8,
        y = 8,
        text = "<gold><bold>LuaCore Starter Pack</bold></gold>",
        shadow = true,
    })
end)

-- Target-indexed block click with priority & pcall-safe cancellation
luacore.events.on("block.right_clicked", { target = "minecraft:diamond_block", priority = "high" }, function(e)
    e.player:actionbar("<aqua>You tapped a Diamond Block!</aqua>")
end)

-- Post-chat hook: reply prints AFTER the player's message (no 1-tick hack needed!)
luacore.events.on("player.after_chat", function(e)
    if string.lower(e.message) == "creeper" then
        e.player:tell("<green>Aw man!</green>")
    end
end)
