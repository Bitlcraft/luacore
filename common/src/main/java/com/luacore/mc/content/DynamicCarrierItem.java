package com.luacore.mc.content;

import com.luacore.mc.LuaCoreConstants;
import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.mc.entity.LuaCoreProjectileEntity;
import com.luacore.mc.portal.PortalManager;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.dsl.ItemSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.List;
import java.util.Optional;

/**
 * Dual-purpose Item powering BOTH pre-registered Dynamic Carriers and natively registered LuaCore items:
 *  - Tools, Weapons, Shields, Bows (firing custom 3D projectiles or arrows!), Food (`on_eat`),
 *    Wearable Armor (`Equipable` + 3D Blockbench armor support), Spawn Eggs, Dynamic Block placement,
 *    Crafting Remainders (`container_item`), and full live hot-reloadable Lua callbacks!
 */
public class DynamicCarrierItem extends Item implements Equipable {
    private final @Nullable String nativeLogicalId;
    private final @Nullable String carrierTypeHint;

    public DynamicCarrierItem(Properties properties, @Nullable String nativeLogicalId) {
        this(properties, nativeLogicalId, null);
    }

    public DynamicCarrierItem(Properties properties, @Nullable String nativeLogicalId, @Nullable String carrierTypeHint) {
        super(properties);
        this.nativeLogicalId = nativeLogicalId;
        this.carrierTypeHint = carrierTypeHint;
    }

    public String resolveLogicalId(ItemStack stack) {
        if (nativeLogicalId != null) {
            return nativeLogicalId;
        }
        ResourceLocation dyn = stack.get(LuaCoreDataComponents.DYNAMIC_ID);
        return dyn != null ? dyn.toString() : "luacore:dynamic_item";
    }

    private Optional<ContentDefinition.ItemDef> lookupDef(ItemStack stack) {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        return mod == null ? Optional.empty() : mod.contentManager().getItemDef(resolveLogicalId(stack));
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        String t = carrierTypeHint;
        if (t == null && nativeLogicalId != null) {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            if (mod != null) {
                t = mod.contentManager().getItemDef(nativeLogicalId).map(ContentDefinition.ItemDef::itemType).orElse("basic");
            }
        }
        if (t == null) return EquipmentSlot.MAINHAND;
        return switch (t) {
            case "helmet" -> EquipmentSlot.HEAD;
            case "chestplate" -> EquipmentSlot.CHEST;
            case "leggings" -> EquipmentSlot.LEGS;
            case "boots" -> EquipmentSlot.FEET;
            default -> EquipmentSlot.MAINHAND;
        };
    }

    public boolean isArmorType(ItemStack stack) {
        String t = lookupDef(stack).map(ContentDefinition.ItemDef::itemType).orElse(carrierTypeHint);
        return "helmet".equals(t) || "chestplate".equals(t) || "leggings".equals(t) || "boots".equals(t);
    }

    @Override
    public Component getName(ItemStack stack) {
        Optional<ContentDefinition.ItemDef> def = lookupDef(stack);
        if (def.isPresent() && def.get().displayName() != null && !def.get().displayName().isBlank()) {
            return TextBridge.parseMiniString(def.get().displayName());
        }
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<ContentDefinition.BlockDef> bDef = mod.contentManager().getBlockDef(resolveLogicalId(stack));
            if (bDef.isPresent() && bDef.get().displayName() != null && !bDef.get().displayName().isBlank()) {
                return TextBridge.parseMiniString(bDef.get().displayName());
            }
        }
        return super.getName(stack);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        ItemStack stack = ctx.getItemInHand();

        // 1. Check custom portal ignition first!
        if (PortalManager.tryIgnitePortal(level, ctx.getClickedPos(), ctx.getClickedFace(), ctx.getPlayer(), stack)) {
            return InteractionResult.sidedSuccess(level.isClientSide());
        }

        // 2. Spawn Egg support (both native and Dynamic Carrier!)
        Optional<ContentDefinition.ItemDef> iDefOpt = lookupDef(stack);
        if (iDefOpt.isPresent() && "spawn_egg".equals(iDefOpt.get().itemType())
                && iDefOpt.get().spawnEntityId() != null && !iDefOpt.get().spawnEntityId().isBlank()) {
            if (!level.isClientSide() && level instanceof ServerLevel sl) {
                BlockPos spawnPos = ctx.getClickedPos().relative(ctx.getClickedFace());
                var spawned = WorldBridge.spawnAnyEntity(sl, iDefOpt.get().spawnEntityId(),
                        spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5);
                if (spawned != null) {
                    Player p = ctx.getPlayer();
                    if (p == null || !p.getAbilities().instabuild) {
                        stack.shrink(1);
                    }
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide());
        }

        // 3. Dynamic block placement (zero-restart / Server Plugin Mode)
        if (nativeLogicalId == null) {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            String id = resolveLogicalId(stack);
            if (mod != null) {
                Optional<ContentDefinition.BlockDef> bDefOpt = mod.contentManager().getBlockDef(id);
                if (bDefOpt.isPresent()) {
                    ContentDefinition.BlockDef bDef = bDefOpt.get();
                    BlockPos targetPos = ctx.getClickedPos().relative(ctx.getClickedFace());
                    if (!level.getBlockState(targetPos).canBeReplaced()) {
                        return InteractionResult.FAIL;
                    }
                    Block carrier = LuaCoreDataComponents.carrierBlockFor(bDef.renderType(), bDef.noCollision(), bDef.blockType());
                    if (carrier != null) {
                        if (!level.isClientSide()) {
                            BlockState placeState = carrier.defaultBlockState();
                            if (placeState.hasProperty(DynamicCarrierBlock.LIGHT_LEVEL)) {
                                placeState = placeState.setValue(DynamicCarrierBlock.LIGHT_LEVEL, Math.max(0, Math.min(15, bDef.light())));
                            }
                            if (placeState.hasProperty(BlockStateProperties.HORIZONTAL_FACING) && ctx.getPlayer() != null) {
                                placeState = placeState.setValue(BlockStateProperties.HORIZONTAL_FACING, ctx.getPlayer().getDirection().getOpposite());
                            }
                            level.setBlock(targetPos, placeState, 3);
                            if (level.getBlockEntity(targetPos) instanceof LuaCoreBlockEntity be) {
                                be.setLogicalBlockId(bDef.id());
                            }
                            Player p = ctx.getPlayer();
                            if (p == null || !p.getAbilities().instabuild) {
                                stack.shrink(1);
                            }
                        }
                        SoundType snd = ContentManager.parseSoundType(bDef.soundType());
                        level.playSound(ctx.getPlayer(), targetPos, snd.getPlaceSound(), SoundSource.BLOCKS,
                                (snd.getVolume() + 1.0f) / 2.0f, snd.getPitch() * 0.8f);
                        return InteractionResult.sidedSuccess(level.isClientSide());
                    }
                }
            }
        }
        return super.useOn(ctx);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
        if (nativeLogicalId != null) {
            lookupDef(stack).ifPresent(def -> {
                for (String line : def.tooltips()) {
                    tooltipComponents.add(TextBridge.parseMiniString(line));
                }
            });
        }
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        Optional<ContentDefinition.ItemDef> def = lookupDef(stack);
        if (def.isPresent() && def.get().glow()) return true;
        return super.isFoil(stack);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        Optional<ContentDefinition.ItemDef> def = lookupDef(stack);
        if (def.isPresent()) {
            if ("bow".equals(def.get().itemType())) return UseAnim.BOW;
            UseAnim custom = parseUseAnim(def.get().useAnimation());
            if (custom != UseAnim.NONE) return custom;
        }
        return super.getUseAnimation(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        Optional<ContentDefinition.ItemDef> def = lookupDef(stack);
        if (def.isPresent()) {
            if ("bow".equals(def.get().itemType())) return 72000;
            if (def.get().useDuration() > 0) return def.get().useDuration();
        }
        return super.getUseDuration(stack, entity);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        String id = resolveLogicalId(stack);
        Optional<ContentDefinition.ItemDef> defOpt = lookupDef(stack);

        // Armor right-click quick equip!
        if (isArmorType(stack)) {
            return this.swapWithEquipmentSlot(this, level, player, hand);
        }

        // Bow charge start!
        if (defOpt.isPresent() && "bow".equals(defOpt.get().itemType())) {
            player.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }

        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(id, "on_use");
            if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                LuaTable ctx = new LuaTable();
                ctx.rawset("level", WorldBridge.wrapLevel(level));
                ctx.rawset("player", WorldBridge.wrapPlayer(player));
                ctx.rawset("item", ItemBridge.wrapItemStack(stack));
                ctx.rawset("hand", ValueFactory.valueOf(hand == InteractionHand.MAIN_HAND ? "main" : "off"));
                ctx.rawset("is_client", ValueFactory.valueOf(level.isClientSide()));
                try {
                    LuaValue res = mod.runtime().invokeFunction(fn, ctx);
                    if (res.toBoolean()) {
                        if (getUseDuration(stack, player) > 0) {
                            player.startUsingItem(hand);
                            return InteractionResultHolder.consume(stack);
                        }
                        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
                    }
                } catch (Exception e) {
                    mod.reportScriptError("Item " + id + " on_use", e);
                }
            }
        }

        // Instant projectile staff/wand if `projectile` is set on a non-bow item
        if (defOpt.isPresent() && defOpt.get().projectileId() != null && !defOpt.get().projectileId().isBlank()
                && !"bow".equals(defOpt.get().itemType())) {
            if (!level.isClientSide()) {
                LuaCoreProjectileEntity.launch(level, player, defOpt.get().projectileId(),
                        player.getEyePosition(), player.getLookAngle(), 0f);
                if (stack.isDamageableItem()) {
                    stack.hurtAndBreak(1, player, hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND);
                }
            }
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.8f, 1.1f);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }

        return super.use(level, player, hand);
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeCharged) {
        String id = resolveLogicalId(stack);
        int usedTicks = Math.max(0, this.getUseDuration(stack, entity) - timeCharged);
        float power = BowItem.getPowerForTime(usedTicks);

        Optional<ContentDefinition.ItemDef> defOpt = lookupDef(stack);
        if (defOpt.isPresent() && "bow".equals(defOpt.get().itemType()) && power >= 0.1f && !level.isClientSide()) {
            String customProj = defOpt.get().projectileId();
            if (customProj != null && !customProj.isBlank()) {
                LuaCoreProjectileEntity.launch(level, entity, customProj,
                        entity.getEyePosition(), entity.getLookAngle(), Math.max(0.6f, power * 2.4f));
            } else {
                Arrow arrow = new Arrow(level, entity, new ItemStack(Items.ARROW), stack);
                arrow.shootFromRotation(entity, entity.getXRot(), entity.getYRot(), 0.0f, power * 3.0f, 1.0f);
                if (power >= 1.0f) arrow.setCritArrow(true);
                level.addFreshEntity(arrow);
            }
            if (stack.isDamageableItem()) {
                stack.hurtAndBreak(1, entity, EquipmentSlot.MAINHAND);
            }
            level.playSound(null, entity.getX(), entity.getY(), entity.getZ(),
                    SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 1.0f, 1.0f / (level.getRandom().nextFloat() * 0.4f + 1.2f) + power * 0.5f);
        }

        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(id, "on_release_using");
            if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                LuaTable ctx = new LuaTable();
                ctx.rawset("level", WorldBridge.wrapLevel(level));
                ctx.rawset("entity", WorldBridge.wrapEntity(entity));
                ctx.rawset("item", ItemBridge.wrapItemStack(stack));
                ctx.rawset("charge_ticks", ValueFactory.valueOf(usedTicks));
                ctx.rawset("power", ValueFactory.valueOf(power));
                try {
                    mod.runtime().invokeFunction(fn, ctx);
                } catch (Exception e) {
                    mod.reportScriptError("Item " + id + " on_release_using", e);
                }
            }
        }
        super.releaseUsing(stack, level, entity, timeCharged);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        String id = resolveLogicalId(stack);
        boolean wasFood = stack.has(DataComponents.FOOD);
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        ItemStack result = super.finishUsingItem(stack, level, entity);
        if (mod != null) {
            if (wasFood) {
                Optional<LiveCallbackRegistry.CallbackEntry> eatCb = mod.runtime().callbackRegistry().get(id, "on_eat");
                if (eatCb.isPresent() && eatCb.get().callable() instanceof LuaFunction fn) {
                    LuaTable ctx = new LuaTable();
                    ctx.rawset("level", WorldBridge.wrapLevel(level));
                    ctx.rawset("entity", WorldBridge.wrapEntity(entity));
                    ctx.rawset("item", ItemBridge.wrapItemStack(result));
                    try {
                        mod.runtime().invokeFunction(fn, ctx);
                    } catch (Exception e) {
                        mod.reportScriptError("Item " + id + " on_eat", e);
                    }
                }
            }
            Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(id, "on_finish_using");
            if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                LuaTable ctx = new LuaTable();
                ctx.rawset("level", WorldBridge.wrapLevel(level));
                ctx.rawset("entity", WorldBridge.wrapEntity(entity));
                ctx.rawset("item", ItemBridge.wrapItemStack(result));
                try {
                    LuaValue out = mod.runtime().invokeFunction(fn, ctx);
                    if (!out.isNil()) {
                        ItemStack replaced = ItemBridge.toItemStack(out);
                        if (!replaced.isEmpty()) return replaced;
                    }
                } catch (Exception e) {
                    mod.reportScriptError("Item " + id + " on_finish_using", e);
                }
            }
        }
        return result;
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        String id = resolveLogicalId(stack);
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(id, "on_hurt_enemy");
            if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                LuaTable ctx = new LuaTable();
                ctx.rawset("item", ItemBridge.wrapItemStack(stack));
                ctx.rawset("target", WorldBridge.wrapEntity(target));
                ctx.rawset("attacker", WorldBridge.wrapEntity(attacker));
                ctx.rawset("level", WorldBridge.wrapLevel(target.level()));
                try {
                    mod.runtime().invokeFunction(fn, ctx);
                } catch (Exception e) {
                    mod.reportScriptError("Item " + id + " on_hurt_enemy", e);
                }
            }
        }
        return stack.isDamageableItem() || super.hurtEnemy(stack, target, attacker);
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        int cap = ItemBridge.getMaxEnergy(stack);
        if (cap > 0) {
            return true;
        }
        return super.isBarVisible(stack);
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        int cap = ItemBridge.getMaxEnergy(stack);
        if (cap > 0) {
            int stored = ItemBridge.getEnergy(stack);
            return Math.max(0, Math.min(13, Math.round(13.0f * stored / (float) cap)));
        }
        return super.getBarWidth(stack);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        int cap = ItemBridge.getMaxEnergy(stack);
        if (cap > 0) {
            Optional<ContentDefinition.ItemDef> def = lookupDef(stack);
            int customColor = def.map(ContentDefinition.ItemDef::energyBarColor).orElse(0x00E5FF);
            float ratio = Math.max(0f, Math.min(1f, ItemBridge.getEnergy(stack) / (float) cap));
            if (ratio < 0.15f) return 0xFF3B30;
            if (ratio < 0.35f) return 0xFFB020;
            return customColor;
        }
        return super.getBarColor(stack);
    }

    @Override
    public float getDestroySpeed(ItemStack stack, BlockState state) {
        int cap = ItemBridge.getMaxEnergy(stack);
        if (cap > 0 && ItemBridge.getEnergy(stack) <= 0) {
            return 1.0f;
        }
        return super.getDestroySpeed(stack, state);
    }

    @Override
    public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        int cap = ItemBridge.getMaxEnergy(stack);
        if (cap > 0) {
            ItemBridge.extractEnergy(stack, 120);
            return;
        }
        if (stack.isDamageableItem()) {
            stack.hurtAndBreak(1, attacker, EquipmentSlot.MAINHAND);
        }
    }

    @Override
    public boolean mineBlock(ItemStack stack, Level level, BlockState state, BlockPos pos, LivingEntity entity) {
        if (!level.isClientSide() && state.getDestroySpeed(level, pos) != 0.0F) {
            int cap = ItemBridge.getMaxEnergy(stack);
            if (cap > 0) {
                ItemBridge.extractEnergy(stack, 80);
            } else if (stack.isDamageableItem()) {
                stack.hurtAndBreak(1, entity, EquipmentSlot.MAINHAND);
            }
        }
        String id = resolveLogicalId(stack);
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            Optional<LiveCallbackRegistry.CallbackEntry> cb = mod.runtime().callbackRegistry().get(id, "on_mine_block");
            if (cb.isPresent() && cb.get().callable() instanceof LuaFunction fn) {
                LuaTable ctx = new LuaTable();
                ctx.rawset("item", ItemBridge.wrapItemStack(stack));
                ctx.rawset("level", WorldBridge.wrapLevel(level));
                ctx.rawset("block", WorldBridge.wrapBlock(level, pos));
                ctx.rawset("entity", WorldBridge.wrapEntity(entity));
                try {
                    mod.runtime().invokeFunction(fn, ctx);
                } catch (Exception e) {
                    mod.reportScriptError("Item " + id + " on_mine_block", e);
                }
            }
        }
        return super.mineBlock(stack, level, state, pos, entity);
    }

    private static UseAnim parseUseAnim(String raw) {
        if (raw == null || raw.isBlank()) return UseAnim.NONE;
        return switch (raw.toLowerCase(java.util.Locale.ROOT)) {
            case "eat" -> UseAnim.EAT;
            case "drink" -> UseAnim.DRINK;
            case "block" -> UseAnim.BLOCK;
            case "bow" -> UseAnim.BOW;
            case "spear" -> UseAnim.SPEAR;
            case "crossbow" -> UseAnim.CROSSBOW;
            case "spyglass" -> UseAnim.SPYGLASS;
            default -> UseAnim.NONE;
        };
    }
}
