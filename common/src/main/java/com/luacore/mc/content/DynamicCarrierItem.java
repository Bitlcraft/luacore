package com.luacore.mc.content;

import com.luacore.mc.LuaCoreMod;
import com.luacore.mc.bridge.ItemBridge;
import com.luacore.mc.bridge.TextBridge;
import com.luacore.mc.bridge.WorldBridge;
import com.luacore.runtime.callback.LiveCallbackRegistry;
import com.luacore.runtime.dsl.ContentDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.sounds.SoundSource;
import org.squiddev.cobalt.LuaTable;
import org.squiddev.cobalt.LuaValue;
import org.squiddev.cobalt.ValueFactory;
import org.squiddev.cobalt.function.LuaFunction;

import java.util.List;
import java.util.Optional;

/**
 * Dual-purpose Item class powering BOTH:
 *  - Pre-registered Dynamic Carrier items (`luacore:dynamic_item`, etc.) identified via `luacore:dynamic_id`
 *  - Natively registered LuaCore items (`my_pack:ruby_sword`) identified via fixed `nativeLogicalId`
 *
 * ALL behavior callbacks dispatch through `LiveCallbackRegistry`, meaning gameplay logic
 * ALWAYS hot-reloads without restarting Minecraft!
 */
public class DynamicCarrierItem extends Item {
    private final String nativeLogicalId; // null for polymorphic dynamic carriers

    public DynamicCarrierItem(Properties properties, String nativeLogicalId) {
        super(properties);
        this.nativeLogicalId = nativeLogicalId;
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
        // If this dynamic carrier represents a hot-added / server-synced custom block, place it in-world!
        if (nativeLogicalId == null) {
            LuaCoreMod mod = LuaCoreMod.getOrNull();
            String id = resolveLogicalId(ctx.getItemInHand());
            if (mod != null) {
                Optional<ContentDefinition.BlockDef> bDefOpt = mod.contentManager().getBlockDef(id);
                if (bDefOpt.isPresent()) {
                    ContentDefinition.BlockDef bDef = bDefOpt.get();
                    Level level = ctx.getLevel();
                    BlockPos targetPos = ctx.getClickedPos().relative(ctx.getClickedFace());
                    if (!level.getBlockState(targetPos).canBeReplaced()) {
                        return InteractionResult.FAIL;
                    }
                    Block carrier = LuaCoreDataComponents.carrierBlockFor(bDef.renderType(), bDef.noCollision(), bDef.blockType());
                    if (carrier != null) {
                        if (!level.isClientSide()) {
                            level.setBlock(targetPos, carrier.defaultBlockState(), 3);
                            if (level.getBlockEntity(targetPos) instanceof LuaCoreBlockEntity be) {
                                be.setLogicalBlockId(bDef.id());
                            }
                            Player p = ctx.getPlayer();
                            if (p == null || !p.getAbilities().instabuild) {
                                ctx.getItemInHand().shrink(1);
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
        // Only append definition tooltips for native items (dynamic stacks already receive DataComponents.LORE)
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
        if (def.isPresent() && def.get().glow()) {
            return true;
        }
        return super.isFoil(stack);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return lookupDef(stack).map(d -> parseUseAnim(d.useAnimation())).orElse(super.getUseAnimation(stack));
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        Optional<ContentDefinition.ItemDef> def = lookupDef(stack);
        if (def.isPresent() && def.get().useDuration() > 0) {
            return def.get().useDuration();
        }
        return super.getUseDuration(stack, entity);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        String id = resolveLogicalId(stack);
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
        return super.use(level, player, hand);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        String id = resolveLogicalId(stack);
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        ItemStack result = super.finishUsingItem(stack, level, entity);
        if (mod != null) {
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
    public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (stack.isDamageableItem()) {
            stack.hurtAndBreak(1, attacker, EquipmentSlot.MAINHAND);
        }
    }

    @Override
    public boolean mineBlock(ItemStack stack, Level level, BlockState state, BlockPos pos, LivingEntity entity) {
        if (!level.isClientSide() && state.getDestroySpeed(level, pos) != 0.0F && stack.isDamageableItem()) {
            stack.hurtAndBreak(1, entity, EquipmentSlot.MAINHAND);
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
