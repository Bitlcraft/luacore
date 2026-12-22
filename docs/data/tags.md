# Tags

Modify tags for **any** Minecraft 1.21.1 or modded registry inside `luacore/server_scripts/` (`"server.tags"`).

LuaCore accepts optional `#` prefixes consistently in both target and source arguments and handles MC 1.21's singular tag folders (`tags/item`, `tags/block`, `tags/fluid`, `tags/entity_type`, `tags/worldgen/biome`) automatically.

## Core API

```lua
luacore.events.on("server.tags", function()
    -- Add single entry or list of entries (auto-creates tag if missing!)
    luacore.tags.add("item", "c:gems/ruby", "my_pack:ruby")
    luacore.tags.add("item", "#c:stones", { "#forge:stone", "minecraft:deepslate" })

    -- Gameplay block tags (make tall grass climbable!)
    luacore.tags.add("block", "minecraft:climbable", "minecraft:tall_grass")

    -- Remove specific entries or wipe a tag completely
    luacore.tags.remove("item", "minecraft:planks", "minecraft:oak_planks")
    luacore.tags.remove_all("item", "c:ingots/tin")

    -- Built-in regex matching (optional 4th arg = exclude regex!)
    local added = luacore.tags.add_matching("item", "my_pack:all_non_wood_swords", ".*_sword$", "wooden_sword")
    console.info("Added swords to tag:", added)
end)
```

::: tip Remember
- Tags apply to **registry IDs**, not per-stack Data Components/NBT.
- Crafting recipes always check **item** tags (`"item"`), even when crafting with blocks.
:::
