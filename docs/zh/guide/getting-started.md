# 简介与安装

**LuaCore v2.0** 是一款运行于 **Minecraft 1.21.1（NeoForge & Fabric）** 之上的完整 **Lua 模组加载器与通用附属引擎**。

## 为什么选择 LuaCore v2.0？

- **独立打包的 Lua 模组**：将模组文件夹、`.luamod` 或 `.zip` 放入 `luacore/mods/`，通过 `luacore.mod.lua` 声明元数据、强依赖、冲突与自动生成配置界面的 `config_schema`。
- **面向任意模组的通用附属桥**：`luacore.java`、`luacore.registries`、`get_capability`、`get/set_component` 与 `luacore.api`。
- **按世界选模组 + LAN 自动下载**：创建世界时勾选模组，联机时向加入玩家弹出 SHA-256 校验下载，同名不同版本自动追加 `_XXXXXX.luamod` 并隔离玩家多余本地模组。
- **界面定制与主兼容配置**：`luacore.screens` 定制主菜单与任意界面，`config/luacore.toml` 可按需开关所有集成与 Mixin。
- **免重启双引擎 + 原生 3D Blockbench**：无需重启即可热添加物品/方块/实体/GUI，并原生支持 `.bbmodel` 与 Molang。

## 安装步骤

1. 下载对应加载器的 `.jar`（`luacore-neoforge-1.21.1-*.jar` 或 `luacore-fabric-1.21.1-*.jar`）放入 `mods/`。
2. 启动游戏——LuaCore 自动创建 `./luacore/mods/` 与 `./config/luacore.toml`，并在主菜单添加 **LuaCore Mods** 按钮。

## 你的第一个 LuaCore 模组

1. 创建 `luacore/mods/my_pack/luacore.mod.lua`：
```lua
return {
    id = "my_pack",
    name = "My First Lua Mod",
    version = "1.0.0",
    authors = { "You" },
    description = "零行 Java 添加星火法杖。"
}
```
2. 创建 `luacore/mods/my_pack/content/hello_item.lua`：
```lua
luacore.items.register("my_pack:spark_wand", {
    name = "<aqua><bold>星火法杖</bold></aqua>",
    max_stack_size = 1,
    glow = true,
    on_use = function(ctx)
        if not ctx.is_client then
            ctx.player:actionbar("<gold>滋啦！</gold>")
        end
        return true
    end,
})
```
3. 在游戏内执行 `/luacore reload` 与 `/luacore give @s my_pack:spark_wand` 即可立刻使用！
