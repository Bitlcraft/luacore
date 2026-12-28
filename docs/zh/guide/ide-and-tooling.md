# IDE 配置与内置 LuaLS 自动补全

不同于需要安装第三方 `ProbeJS` 扩展的 KubeJS，**LuaCore 开箱即用内置了原生 IDE 类型存根生成器与离线 HTML 文档系统。**

## VS Code / Neovim / Zed / IntelliJ 快速配置（60 秒）

1. 在 VS Code 中安装 **Lua (`sumneko.lua` / LuaLS)** 扩展（或在 Neovim/Zed 中启用 `lua_ls`）。
2. 进入你的 Minecraft 世界并运行：
   ```
   /luacore dump
   ```
3. 使用 VS Code 打开 `luacore/` 目录。

![LuaCore 在 Zed 中的实时 LuaLS 自动补全](/showcase/showcase_ide.png)

LuaCore 会自动生成以下文件：
- `luacore/.luarc.json` — 已预先配置好 `runtime.version = "Lua 5.2"`、模块搜索路径（`lib/?.lua` 与 `mods/*/lib/?.lua`）、全局变量声明以及 `.luacore/types` 工作区类型库！
- `luacore/.luacore/types/luacore_api.lua` — 完整的 `---@meta` LuaCATS 定义，涵盖全部 34 个 `luacore.*` 命名空间、Spec 配置表（`ItemRegisterSpec`、`BlockRegisterSpec`、`EntityRegisterSpec`、`MenuRegisterSpec`、`CurioItemSpec`、`HudWidgetSpec`）、运行时包装类（`Player : Entity`、`BlockEntity`、`ItemStack`、`Level`、`Server`）以及带类型推断的回调上下文（`ctx.be`、`ctx.player`、`ctx.item`）。
- `luacore/.luacore/types/luacore_events.lua` — 包含所有事件 ID 及运行端（服务端/客户端）标记的字面量联合类型。
- `luacore/.luacore/types/alias_*.lua` — 涵盖当前整合包全部实时注册表的分块字符串字面量联合类型（`ItemId`、`BlockId`、`FluidId`、`EntityId`、`SoundId`、`MobEffectId`、`TagId`）！

::: tip 为什么要分块生成别名？
包含 400+ 模组的大型整合包很容易把 TypeScript 语言服务器（`tsserver`）拖垮。LuaCore 对注册表字面量联合类型进行了合理的上限控制与分块拆分，让 LuaLS 在超大型整合包中也能保持毫秒级响应。
:::

## 离线单文件 HTML 整合包文档

想在不打开代码编辑器的情况下，查阅一份精确反映**当前已安装模组列表**（包括插件扩展）的可搜索文档？运行：

```
/luacore docs
```

它会在 `luacore/exported/luacore-docs.html` 生成一份零依赖、深色主题的离线 HTML 参考手册，可在任意浏览器中直接打开。

## 看门狗与安全调试

LuaCore 的 Cobalt 虚拟机附带了指令计数与执行超时看门狗（可在 `config/luacore.toml` 中通过 `max_instructions_per_call` 与 `max_millis_per_call` 配置）：
- 意外写出的死循环（如 `while true do end`）会被干净地中止，并准确报告出错的 `.lua` 文件路径和行号——**绝不会冻结或崩溃你的 Minecraft 服务器**。
- 使用 `console.info(...)`、`console.warn(...)`、`console.error(...)` 或 `print(...)` 输出整洁的日志。
