# 方块与方块实体（定时 Tick、物品栏、能量、流体）

在 `luacore/content/*.lua` 中使用 `luacore.blocks.register(id, config)` 注册自定义方块。

LuaCore 在方块的创建与修改中使用**完全统一的属性名**（`hardness`、`resistance`、`friction`、`light` `0..15`、`requires_tool`），彻底消除了 KubeJS 中命名不一致的痛点。

## 支持的方块类型（`type`）

`"basic"`（默认）、`"slab"`、`"stairs"`、`"fence"`、`"fence_gate"`、`"pressure_plate"`、`"wall"`、`"button"`、`"falling"`、`"crop"`、`"cardinal"`、`"detector"`。

## 完整方块 + 方块实体示例

```lua
luacore.blocks.register("my_pack:arcane_generator", {
    mode = "auto",               -- "auto"、"dynamic" 或 "native"
    type = "basic",
    name = "<light_purple>奥术发电机</light_purple>",
    hardness = 4.0,
    resistance = 8.0,
    unbreakable = false,
    requires_tool = true,
    sound = "metal",             -- stone, wood, metal, glass, wool, sand, gravel, grass, snow, amethyst, deepslate, slime, honey, sculk, crop, none
    map_color = "metal",
    light = 10,                  -- 统一的 0..15 整数亮度！
    friction = 0.6,
    speed_factor = 1.0,
    jump_factor = 1.0,
    render_type = "solid",       -- solid, cutout, cutout_mipped, translucent
    opaque = true,
    no_collision = false,
    waterlogged = false,
    redstone_conductor = true,
    no_drops = false,
    no_item = false,
    random_tick = false,
    texture = "my_pack:block/arcane_generator",
    block_tags = { "#minecraft:mineable/pickaxe", "#minecraft:needs_iron_tool" },

    -- 可选的自定义多碰撞箱 VoxelShape（0..16 像素坐标）
    -- boxes = { { 2, 0, 2, 14, 12, 14 } },

    -- 内置方块实体（替代 BEJS 与基础版 PowerfulJS！）
    block_entity = {
        tick_interval = 20,        -- 每秒执行一次 tick 回调
        inventory_slots = 4,       -- 持久化 SimpleContainer 槽位
        energy_capacity = 50000,   -- 内置 FE 能量缓存
        energy_max_receive = 500,
        energy_max_extract = 500,
        fluid_capacity = 8000,     -- 内置 mB 流体储罐
        menu = "my_pack:arcane_menu", -- 右键时自动打开此零重启容器菜单！
    },

    -- 清晰分离服务端与客户端 Tick（避免忘记判断逻辑端导致的坑！）
    on_server_tick = function(ctx)
        -- ctx: { level, pos, block, be, tick }
        ctx.be:receive_energy(50)
        ctx.be.data.cycles = (ctx.be.data.cycles or 0) + 1
    end,

    on_right_click = function(ctx)
        -- 当 block_entity 未绑定 `menu` 时触发
        if not ctx.is_client then
            ctx.player:tell("当前 FE 能量: " .. tostring(ctx.be.energy) .. " / " .. tostring(ctx.be.energy_capacity))
        end
    end,

    on_step_on = function(ctx)
        -- ctx: { level, pos, entity }
    end,

    on_random_tick = function(ctx)
        -- ctx: { level, pos, block }
    end,
})
```

### 方块实体句柄（`ctx.be`）
- `be.id`、`be.data`（持久化 `CompoundTag` 元表！）、`be.energy`、`be.energy_capacity`、`be.fluid_id`、`be.fluid_amount`、`be.fluid_capacity`
- `be:generate_energy(amount)` / `be:add_energy(amount)`（内部发电，跳过 `energy_max_receive` 限制）、`be:set_energy(amount)`、`be:receive_energy(amount)`、`be:extract_energy(amount)`、`be:push_energy(max_per_side?)`、`be:fill_fluid(fluid_id, mb)`、`be:drain_fluid(mb)`、`be:set_fluid(fluid_id, amount_mb)`、`be:get_item(slot0)`、`be:set_item(slot0, spec)`、`be:insert_item(spec)`、`be:extract_item(slot0, count?)`、`be:play_animation(clip_name, speed_or_opts?)`、`be:stop_animation()`、`be:mark_dirty()`（设置 `be.data.fe_rate` 可在 GUI 能量条悬停提示中显示实时 `FE/t`！）

## 内联 Base64 与像素画方块贴图（全六面或分面定制！）

无需单独创建 PNG 文件！`texture_base64` 或 `texture_pixels` 既可传入单个贴图（应用到全部六面），也可传入分面表（`top`、`bottom`、`side` 或 `up`、`down`、`north`、`south`、`east`、`west`）——LuaCore 会自动生成对应的 `cube_all`、`cube_bottom_top` 或 `cube` 方块模型 JSON，并将解码后的 32 位 RGBA PNG 注入虚拟资源包：

```lua
luacore.blocks.register("my_pack:neon_crate", {
    name = "霓虹箱子",
    hardness = 2.0,
    texture_base64 = {
        top    = "iVBORw0KGgoAAAANSUhEUgAA...",
        bottom = "iVBORw0KGgoAAAANSUhEUgAA...",
        side   = "iVBORw0KGgoAAAANSUhEUgAA...",
    },
})
```

