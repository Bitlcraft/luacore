package com.luacore.mc.client;

import com.luacore.mc.LuaCoreMod;
import com.luacore.runtime.modloader.LuaModContainer;
import com.luacore.runtime.modloader.LuaModManifest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Auto-generated configuration screen for ANY LuaCore Mod that defines `config_schema` in `luacore.mod.lua`!
 * Persists values into `luacore/config/mods/<mod_id>.json` and exposes live changes to `luacore.config.get(...)`.
 */
public final class LuaModConfigScreen extends Screen {
    private final @Nullable Screen parent;
    private final LuaModContainer modContainer;
    private final Map<String, Object> workingValues = new LinkedHashMap<>();
    private final Map<String, EditBox> textInputs = new LinkedHashMap<>();
    private int scrollOffset = 0;

    public LuaModConfigScreen(@Nullable Screen parent, LuaModContainer modContainer) {
        super(Component.literal("Настройки: " + modContainer.name()));
        this.parent = parent;
        this.modContainer = modContainer;
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            workingValues.putAll(mod.modManager().getModConfigMap(modContainer.id()));
        }
        for (LuaModManifest.ConfigField field : modContainer.manifest().configSchema()) {
            workingValues.putIfAbsent(field.key(), field.defaultValue());
        }
    }

    @Override
    protected void init() {
        super.init();
        rebuildRows();
    }

    private void rebuildRows() {
        clearWidgets();
        textInputs.clear();

        int left = Math.max(20, this.width / 2 - 190);
        int panelW = Math.min(380, this.width - 40);
        int top = 36;
        int bottomLimit = this.height - 40;
        int rowH = 26;

        List<LuaModManifest.ConfigField> fields = modContainer.manifest().configSchema();
        int visibleRows = Math.max(1, (bottomLimit - top) / rowH);
        int maxScroll = Math.max(0, fields.size() - visibleRows);
        scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset));

        for (int i = scrollOffset; i < Math.min(fields.size(), scrollOffset + visibleRows); i++) {
            LuaModManifest.ConfigField f = fields.get(i);
            int y = top + (i - scrollOffset) * rowH;
            int ctrlW = 130;
            int ctrlX = left + panelW - ctrlW;
            Object cur = workingValues.getOrDefault(f.key(), f.defaultValue());

            if ("bool".equals(f.type()) || "boolean".equals(f.type())) {
                boolean on = Boolean.TRUE.equals(cur) || "true".equalsIgnoreCase(String.valueOf(cur));
                Button btn = Button.builder(Component.literal(on ? "§aВКЛ (true)" : "§cВЫКЛ (false)"), b -> {
                    boolean next = !(Boolean.TRUE.equals(workingValues.get(f.key())));
                    workingValues.put(f.key(), next);
                    b.setMessage(Component.literal(next ? "§aВКЛ (true)" : "§cВЫКЛ (false)"));
                }).bounds(ctrlX, y, ctrlW, 20).build();
                if (!f.tooltip().isBlank()) btn.setTooltip(Tooltip.create(Component.literal(f.tooltip())));
                addRenderableWidget(btn);
            } else if (!f.options().isEmpty()) {
                String curStr = String.valueOf(cur);
                Button btn = Button.builder(Component.literal(curStr), b -> {
                    int idx = f.options().indexOf(String.valueOf(workingValues.get(f.key())));
                    String next = f.options().get((idx + 1) % f.options().size());
                    workingValues.put(f.key(), next);
                    b.setMessage(Component.literal(next));
                }).bounds(ctrlX, y, ctrlW, 20).build();
                if (!f.tooltip().isBlank()) btn.setTooltip(Tooltip.create(Component.literal(f.tooltip())));
                addRenderableWidget(btn);
            } else {
                EditBox box = new EditBox(this.font, ctrlX, y, ctrlW, 20, Component.literal(f.label()));
                box.setMaxLength(128);
                box.setValue(cur == null ? "" : String.valueOf(cur));
                box.setResponder(v -> workingValues.put(f.key(), coerceField(f, v)));
                if (!f.tooltip().isBlank()) box.setTooltip(Tooltip.create(Component.literal(f.tooltip())));
                textInputs.put(f.key(), box);
                addRenderableWidget(box);
            }
        }

        int bottomY = this.height - 28;
        addRenderableWidget(Button.builder(Component.literal("Сбросить"), b -> {
            for (LuaModManifest.ConfigField f : fields) {
                workingValues.put(f.key(), f.defaultValue());
            }
            rebuildRows();
        }).bounds(left, bottomY, 96, 20).build());

        addRenderableWidget(Button.builder(Component.literal("§aСохранить"), b -> saveAndClose())
                .bounds(left + panelW - 204, bottomY, 100, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
                .bounds(left + panelW - 98, bottomY, 98, 20).build());
    }

    private Object coerceField(LuaModManifest.ConfigField f, String raw) {
        return switch (f.type()) {
            case "int", "integer" -> {
                try {
                    int v = Integer.parseInt(raw.trim());
                    yield (int) Math.max(f.min(), Math.min(f.max(), v));
                } catch (Exception e) {
                    yield f.defaultValue();
                }
            }
            case "float", "double", "number" -> {
                try {
                    double v = Double.parseDouble(raw.trim().replace(',', '.'));
                    yield Math.max(f.min(), Math.min(f.max(), v));
                } catch (Exception e) {
                    yield f.defaultValue();
                }
            }
            default -> raw;
        };
    }

    private void saveAndClose() {
        LuaCoreMod mod = LuaCoreMod.getOrNull();
        if (mod != null) {
            for (Map.Entry<String, Object> e : workingValues.entrySet()) {
                mod.modManager().setModConfigValue(modContainer.id(), e.getKey(), e.getValue());
            }
            LuaCoreToast.show(Component.literal("§aНастройки сохранены"),
                    Component.literal(modContainer.name()),
                    new ItemStack(Items.WRITABLE_BOOK), 3000L);
        }
        onClose();
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        int left = Math.max(20, this.width / 2 - 190);
        int panelW = Math.min(380, this.width - 40);
        int top = 36;
        int bottomLimit = this.height - 40;
        g.fill(left - 6, top - 6, left + panelW + 6, bottomLimit + 4, 0xCC141724);
        g.fill(left - 6, top - 6, left + panelW + 6, top - 5, 0xFF49527A);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        int left = Math.max(20, this.width / 2 - 190);
        int top = 36;
        int bottomLimit = this.height - 40;
        int rowH = 26;

        g.drawCenteredString(this.font, "§l" + this.title.getString(), this.width / 2, 12, 0xFFFFFFFF);

        List<LuaModManifest.ConfigField> fields = modContainer.manifest().configSchema();
        int visibleRows = Math.max(1, (bottomLimit - top) / rowH);
        for (int i = scrollOffset; i < Math.min(fields.size(), scrollOffset + visibleRows); i++) {
            LuaModManifest.ConfigField f = fields.get(i);
            int y = top + (i - scrollOffset) * rowH;
            g.drawString(this.font, f.label(), left, y + 6, 0xFFEAEFF8, true);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scrollOffset += (scrollY < 0 ? 1 : -1);
        rebuildRows();
        return true;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}
