# Blockbench 3D 模型与 Molang 关键帧动画

LuaCore 内置**零依赖的 3D Blockbench 与 Molang 渲染动画引擎**，**无需安装 GeckoLib 或任何第三方动画库**。它同时支持 **NeoForge 与 Fabric 1.21.1**，并在**服务端插件模式**下自动将 `luacore/assets/` 中的所有 `.bbmodel`、`.geo.json`、`.animation.json` 与 `.json` 打包同步给客户端并在 `/luacore reload` 时即时刷新。

## 原生支持全部 3 种格式

1. **Blockbench 工程文件 (`.bbmodel`)** — 单文件内含骨骼层级 (`outliner`)、方块体 (`cubes`)、Box UV 与 Per-Face UV、展示变换 (`display`)、关键帧动画、Molang 表达式、时间轴特效**以及内嵌 Base64 PNG 贴图**（无需额外贴图文件）。
2. **基岩版几何与动画 (`.geo.json` + `.animation.json`)** — 支持 1.12.0+ `minecraft:geometry` 与旧版 `geometry.*`。
3. **Java 版方块/物品模型 (`.json`)** — 支持标准 `elements`、`faces`、`rotation` 与 `display`。

## 模型自动发现与 Lua 内联注册

将模型放入 `luacore/assets/<namespace>/models/`：
- `luacore/assets/my_pack/models/entity/ember_golem.bbmodel`
- `luacore/assets/my_pack/models/block/arcane_pedestal.bbmodel`
- `luacore/assets/my_pack/models/item/ruby_crown.bbmodel`

引用 `model = "my_pack:entity/ember_golem"` 时会自动按 `.bbmodel` → `.geo.json` → `.json` 顺序解析。路径映射规则：`model`/`model_3d`/`armor_model` 自动补全 `assets/<ns>/models/`；`animations` 需包含 `animations/` 前缀（如 `my_pack:animations/golem.animation.json`）；`texture`/`emissive_texture` 自动规范化至 `assets/<ns>/textures/...png`；`luacore.mod.lua` 中的 `icon` 相对于模组根目录；`background`/`background_texture` 指向 `assets/<ns>/textures/...png`。也支持直接在 Lua 中内联注册：

```lua
luacore.models.register_bbmodel("my_pack:entity/mini_drone.bbmodel", base64OrRawJson)
luacore.models.register_json("my_pack:item/custom_wand", {
    parent = "minecraft:item/handheld",
    textures = { layer0 = "my_pack:item/custom_wand" },
})
```

物品、方块与实体表同样支持直接填写 `model_bbmodel_base64 = "..."`。

## 全类型 3D 模型用法

- **实体与投射物**：`model = "my_pack:entity/ember_golem.bbmodel"`（可选 `animations`、`emissive_texture`）。
- **3D 动画方块与方块实体**：设置 `model_3d = "my_pack:block/arcane_pedestal.bbmodel"` 与 `opaque = false`，世界内通过 `DynamicBlockEntityRenderer`、手持/背包/JEI 通过 `BlockbenchItemRenderer` 自动渲染；可通过 `ctx.be:play_animation("activate", 1.0)` 控制动画。
- **3D 手持物品**：在 `luacore.items.register` 中设置 `model_3d = "my_pack:item/runic_relic.bbmodel"`。
- **3D 可穿戴盔甲**：设置 `type = "helmet"`（或 `chestplate`/`leggings`/`boots`）以及 `armor_model = "my_pack:item/ruby_crown.bbmodel"`，由 `HumanoidArmorLayerMixin` 自动绑定 `head`/`body`/`left_arm`/`right_arm`/`left_leg`/`right_leg` 骨骼到穿戴者姿势。

## 动画状态机、缓动与 Molang

- **自动状态机优先级**（默认 `0.15s` 平滑混合）：`death` → `hurt` → `attack` → `fly` → `swim` → `sit` → `run` → `walk` → `idle`。
- **程序化骨骼回退**：未被动画覆盖的标准骨骼（`head`、`left_arm`、`right_arm`、`left_leg`、`right_leg`）自动启用头部追踪与行走摆动。
- **缓动模式**：支持 `linear`、`catmullrom` / `smooth`、`step`、`bezier`。
- **内置 Molang**：支持角度制 `math.sin/cos/tan/clamp/lerp/lerprotate/hermite_blend/abs/sqrt/pow/min/max/random/pi`、`query.*`（`anim_time`、`life_time`、`ground_speed`、`health`、`max_health`、`is_moving`、`is_in_water`、`is_on_ground`、`is_sitting`、`is_swimming` 等）、三元运算符与局部变量 `v.x = ...; return ...`。
- **时间轴特效**：自动在指定秒数播放音效（`sound_effects`）、生成粒子（`particle_effects`）并触发 `on_animation_event(ctx)` 回调（`timeline`）。
