package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import com.mojang.serialization.DataResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * 藥水內容與可疑燉菜效果視覺化編輯器：
 * 支援 minecraft:potion_contents 與 minecraft:suspicious_stew_effects。
 */
public final class PotionContentsEditScreen extends Screen {

    private record EffectEntry(String id, int amplifier, int duration, boolean ambient, boolean showParticles, boolean showIcon) {
        CompoundTag toTag(boolean stew) {
            CompoundTag et = new CompoundTag();
            et.putString("id", id);
            if (!stew) {
                et.putInt("amplifier", amplifier);
                et.putBoolean("ambient", ambient);
                et.putBoolean("show_particles", showParticles);
                et.putBoolean("show_icon", showIcon);
            }
            et.putInt("duration", duration);
            return et;
        }
    }

    private static final List<String> COMMON_POTIONS = List.of(
            "", "minecraft:water", "minecraft:night_vision", "minecraft:invisibility", "minecraft:leaping",
            "minecraft:fire_resistance", "minecraft:swiftness", "minecraft:slowness", "minecraft:water_breathing",
            "minecraft:healing", "minecraft:harming", "minecraft:poison", "minecraft:regeneration",
            "minecraft:strength", "minecraft:weakness", "minecraft:slow_falling"
    );
    private static final List<String> COMMON_EFFECTS = List.of(
            "minecraft:speed", "minecraft:regeneration", "minecraft:strength", "minecraft:resistance",
            "minecraft:fire_resistance", "minecraft:night_vision", "minecraft:jump_boost", "minecraft:haste",
            "minecraft:absorption", "minecraft:saturation", "minecraft:invisibility", "minecraft:water_breathing",
            "minecraft:slow_falling", "minecraft:poison", "minecraft:wither", "minecraft:weakness", "minecraft:slowness"
    );

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final boolean isStew;
    private final List<EffectEntry> effects = new ArrayList<>();

    private int selectedIndex = -1, potionPresetIdx = 0, effectPresetIdx = 0;
    private String potionId = "", customColorText = "", customNamePreserved = null;
    private String effectIdText = "minecraft:speed", amplifierText = "0", durationText, errorMessage = "";
    private boolean ambient = false, showParticles = true, showIcon = true;
    private EditBox potionBox, colorBox, effectIdBox, amplifierBox, durationBox;
    private EffectListWidget listWidget;

    public PotionContentsEditScreen(
            Screen parent, HolderLookup.Provider registries, Identifier componentId,
            Tag initialTag, BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("藥水/效果編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.initialTag = initialTag;
        this.onSaved = onSaved;
        this.isStew = "suspicious_stew_effects".equals(componentId.getPath());
        this.durationText = isStew ? "160" : "600";
        loadInitialTag();
    }

    private void loadInitialTag() {
        ListTag raw = new ListTag();
        if (!isStew) {
            if (initialTag instanceof StringTag st) potionId = st.value();
            else if (initialTag instanceof CompoundTag ct) {
                potionId = ct.getStringOr("potion", "");
                ct.getInt("custom_color").ifPresent(c -> customColorText = String.format(Locale.ROOT, "#%06X", c & 0xFFFFFF));
                ct.getString("custom_name").ifPresent(n -> customNamePreserved = n);
                raw = ct.getListOrEmpty("custom_effects");
            }
        } else {
            raw = initialTag instanceof ListTag lt ? lt
                    : (initialTag instanceof CompoundTag ct ? ct.getListOrEmpty("effects") : new ListTag());
        }
        for (Tag t : raw) {
            if (t instanceof CompoundTag et) {
                effects.add(new EffectEntry(
                        et.getStringOr("id", isStew ? "minecraft:night_vision" : "minecraft:speed"),
                        isStew ? 0 : et.getIntOr("amplifier", 0), et.getIntOr("duration", isStew ? 160 : 600),
                        !isStew && et.getBooleanOr("ambient", false),
                        isStew || et.getBooleanOr("show_particles", true),
                        isStew || et.getBooleanOr("show_icon", true)));
            }
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = 16, contentW = Math.max(260, this.width - 32), centerX = this.width / 2, listTop = 28;
        if (!isStew) {
            int pBoxW = Math.max(80, contentW - 202);
            potionBox = makeBox(left + 74, 26, pBoxW, "基礎藥水 ID", potionId, "如 minecraft:healing（可留空）", v -> { potionId = v; errorMessage = ""; });
            addBtn(left + 78 + pBoxW, 26, 72, 18, "切換藥水", () -> {
                potionPresetIdx = (potionPresetIdx + 1) % COMMON_POTIONS.size();
                potionBox.setValue(COMMON_POTIONS.get(potionPresetIdx));
            });
            addBtn(left + 154 + pBoxW, 26, 44, 18, "清空", () -> potionBox.setValue(""));
            colorBox = makeBox(left + 74, 48, 108, "自訂顏色", customColorText, "#RRGGBB 或整數", v -> { customColorText = v; errorMessage = ""; });
            colorBox.setMaxLength(16);
            addBtn(left + 212, 48, 64, 18, "清除顏色", () -> colorBox.setValue(""));
            listTop = 72;
        }

        int formY = this.height - (isStew ? 92 : 114);
        listWidget = new EffectListWidget(this.minecraft, contentW, Math.max(46, formY - listTop - 6), listTop, 18);
        listWidget.setX(left);
        listWidget.reload();
        addRenderableWidget(listWidget);

        int idW = Math.max(100, contentW - (isStew ? 168 : 238)), fx = left + idW + 4;
        effectIdBox = makeBox(left, formY, idW, "效果 ID", effectIdText, "如 minecraft:speed", v -> effectIdText = v);
        addBtn(fx, formY, 68, 18, "切換效果", () -> {
            effectPresetIdx = (effectPresetIdx + 1) % COMMON_EFFECTS.size();
            effectIdBox.setValue(COMMON_EFFECTS.get(effectPresetIdx));
        });
        fx += 72;
        if (!isStew) {
            amplifierBox = makeBox(fx, formY, 60, "等級", amplifierText, "等級(0)", v -> amplifierText = v);
            fx += 64;
        }
        durationBox = makeBox(fx, formY, isStew ? 90 : 94, "持續 ticks", durationText, "Ticks", v -> durationText = v);

        if (!isStew) {
            int row2Y = formY + 22;
            addToggle(left, row2Y, "環境", () -> ambient, v -> ambient = v);
            addToggle(left + 88, row2Y, "粒子", () -> showParticles, v -> showParticles = v);
            addToggle(left + 176, row2Y, "圖示", () -> showIcon, v -> showIcon = v);
        }
        int actY = formY + (isStew ? 22 : 44);
        addBtn(left, actY, 66, 18, "+ 新增", () -> addOrUpdate(false));
        addBtn(left + 70, actY, 72, 18, "更新選取", () -> addOrUpdate(true));
        addBtn(left + 146, actY, 72, 18, "刪除選取", this::removeSelected);
        addBtn(left + 222, actY, 72, 18, "清空列表", () -> { effects.clear(); selectedIndex = -1; listWidget.reload(); });

        int bottomY = this.height - 26;
        addBtn(centerX - 141, bottomY, 90, 20, "套用", this::saveAndClose);
        addBtn(centerX - 43, bottomY, 80, 20, "取消", this::onClose);
        addBtn(centerX + 45, bottomY, 96, 20, "進階 SNBT", this::openRawSnbt);
    }

    private EditBox makeBox(int x, int y, int w, String label, String val, String hint, Consumer<String> onChange) {
        EditBox box = new EditBox(this.font, x, y, w, 18, Component.literal(label));
        box.setMaxLength(128);
        box.setValue(val);
        box.setHint(Component.literal(hint));
        box.setResponder(onChange);
        return addRenderableWidget(box);
    }

    private void addBtn(int x, int y, int w, int h, String text, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(text), b -> action.run()).bounds(x, y, w, h).build());
    }

    private void addToggle(int x, int y, String label, BooleanSupplier getter, Consumer<Boolean> setter) {
        addRenderableWidget(Button.builder(Component.literal(label + ": " + (getter.getAsBoolean() ? "開" : "關")), b -> {
            boolean next = !getter.getAsBoolean();
            setter.accept(next);
            b.setMessage(Component.literal(label + ": " + (next ? "開" : "關")));
        }).bounds(x, y, 84, 18).build());
    }

    private void selectRow(int idx) {
        if (idx < 0 || idx >= effects.size()) return;
        selectedIndex = idx;
        EffectEntry e = effects.get(idx);
        effectIdText = e.id(); amplifierText = String.valueOf(e.amplifier()); durationText = String.valueOf(e.duration());
        ambient = e.ambient(); showParticles = e.showParticles(); showIcon = e.showIcon();
        init();
    }

    private void addOrUpdate(boolean updateSelected) {
        if (updateSelected && (selectedIndex < 0 || selectedIndex >= effects.size())) { errorMessage = "請先在清單中選取一筆效果"; return; }
        Identifier parsedId = Identifier.tryParse(effectIdBox.getValue().trim());
        if (parsedId == null) { errorMessage = "效果 ID 格式錯誤（例如 minecraft:speed）"; return; }
        int amp = 0, dur;
        try {
            if (!isStew) amp = Math.max(0, Math.min(255, Integer.parseInt(amplifierBox.getValue().trim())));
            dur = Integer.parseInt(durationBox.getValue().trim());
            if (isStew && dur < 1) { errorMessage = "可疑燉菜持續時間必須大於 0"; return; }
        } catch (NumberFormatException e) { errorMessage = "等級與持續時間必須為有效整數"; return; }
        EffectEntry entry = new EffectEntry(parsedId.toString(), amp, dur, ambient, showParticles, showIcon);
        if (updateSelected) effects.set(selectedIndex, entry);
        else { effects.add(entry); selectedIndex = effects.size() - 1; }
        errorMessage = "";
        listWidget.reload();
    }

    private void removeSelected() {
        if (selectedIndex >= 0 && selectedIndex < effects.size()) { effects.remove(selectedIndex); selectedIndex = -1; listWidget.reload(); }
    }

    private static Integer parseColorOrNull(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return null;
        if (s.startsWith("#")) return Integer.parseInt(s.substring(1), 16) & 0xFFFFFF;
        if (s.startsWith("0x") || s.startsWith("0X")) return Integer.parseInt(s.substring(2), 16) & 0xFFFFFF;
        return Integer.parseInt(s) & 0xFFFFFF;
    }

    private Tag buildResultTagOrNull() {
        if (!isStew) {
            CompoundTag tag = new CompoundTag();
            String rawPotion = potionBox != null ? potionBox.getValue().trim() : potionId.trim();
            if (!rawPotion.isEmpty()) {
                Identifier pid = Identifier.tryParse(rawPotion);
                if (pid == null) { errorMessage = "無效的基礎藥水 ID: " + rawPotion; return null; }
                tag.putString("potion", pid.toString());
            }
            String rawColor = colorBox != null ? colorBox.getValue().trim() : customColorText.trim();
            if (!rawColor.isEmpty()) {
                try { tag.putInt("custom_color", parseColorOrNull(rawColor)); }
                catch (NumberFormatException e) { errorMessage = "自訂顏色格式錯誤（需為 #RRGGBB 或整數）"; return null; }
            }
            if (!effects.isEmpty()) {
                ListTag list = new ListTag();
                for (EffectEntry e : effects) list.add(e.toTag(false));
                tag.put("custom_effects", list);
            }
            if (customNamePreserved != null && !customNamePreserved.isEmpty()) tag.putString("custom_name", customNamePreserved);
            return tag;
        }
        ListTag list = new ListTag();
        for (EffectEntry e : effects) list.add(e.toTag(true));
        return list;
    }

    private void saveAndClose() {
        Tag result = buildResultTagOrNull();
        if (result == null) return;
        DataResult<?> validation = isStew
                ? ComponentCodecBridge.decodeValue(DataComponents.SUSPICIOUS_STEW_EFFECTS, result, registries)
                : ComponentCodecBridge.decodeValue(DataComponents.POTION_CONTENTS, result, registries);
        if (validation.isError()) {
            errorMessage = "Codec 驗證失敗: " + validation.error().map(DataResult.Error::message).orElse("格式不相符");
            return;
        }
        onSaved.accept(componentId, result);
        onClose();
    }

    private void openRawSnbt() {
        Tag current = buildResultTagOrNull();
        Tag fallback = current != null ? current : (initialTag != null ? initialTag : (isStew ? new ListTag() : new CompoundTag()));
        this.minecraft.setScreenAndShow(new ComponentEditScreen(parent, registries, false, componentId, SnbtUtils.toCompactSnbt(fallback), onSaved));
    }

    @Override
    //? if >=26.4 {
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
    //?} else {
    /*public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    *///?}
        graphics.centeredText(this.font, this.title, this.width / 2, 10, 0xFFFFFFFF);
        if (!isStew) {
            graphics.text(this.font, "基礎藥水:", 16, 31, 0xFFCCCCCC);
            graphics.text(this.font, "自訂顏色:", 16, 53, 0xFFCCCCCC);
            try {
                Integer c = parseColorOrNull(colorBox != null ? colorBox.getValue() : customColorText);
                graphics.fill(197, 48, 215, 66, 0xFFFFFFFF);
                graphics.fill(198, 49, 214, 65, c != null ? (0xFF000000 | c) : 0xFF333333);
            } catch (NumberFormatException ignored) { }
            if (this.width >= 480) graphics.text(this.font, "留空可清除自訂顏色", 298, 53, 0xFF999999);
        }
        if (!errorMessage.isEmpty()) graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 40, 0xFFFF5555);
    }

    @Override
    public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }

    private final class EffectListWidget extends ObjectSelectionList<EffectListWidget.Row> {
        public EffectListWidget(Minecraft mc, int w, int h, int y, int itemH) { super(mc, w, h, y, itemH); }
        @Override public int getRowWidth() { return Math.max(220, this.width - 24); }
        public void reload() { clearEntries(); for (int i = 0; i < effects.size(); i++) addEntry(new Row(i, effects.get(i))); }

        public final class Row extends ObjectSelectionList.Entry<Row> {
            private final int index;
            private final EffectEntry entry;
            public Row(int index, EffectEntry entry) { this.index = index; this.entry = entry; }

            @Override
            //? if >=26.4 {
            public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
            //?} else {
            /*public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
            *///?}
                Font font = Minecraft.getInstance().font;
                int x = getContentX(), y = getContentY(), w = getContentWidth();
                if (index == selectedIndex) graphics.fill(x, y, x + w, y + getContentHeight(), 0x553366AA);
                else if (hovered) graphics.fill(x, y, x + w, y + getContentHeight(), 0x33FFFFFF);
                Identifier eid = Identifier.tryParse(entry.id());
                MobEffect mobEffect = eid != null ? BuiltInRegistries.MOB_EFFECT.getValue(eid) : null;
                String name = mobEffect != null ? mobEffect.getDisplayName().getString() + " (" + entry.id() + ")" : entry.id();
                String info = isStew ? " | " + entry.duration() + "t"
                        : " | Lv." + (entry.amplifier() + 1) + " (" + entry.amplifier() + ") | " + entry.duration() + "t"
                        + (entry.ambient() ? " [環境]" : "") + (!entry.showParticles() ? " [無粒子]" : "") + (!entry.showIcon() ? " [無圖示]" : "");
                graphics.text(font, font.plainSubstrByWidth(name + info, w - 12), x + 6, y + 4, 0xFFEAEAEA);
            }

            @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) { setSelected(this); selectRow(index); return true; }
            @Override public Component getNarration() { return Component.literal(entry.id()); }
        }
    }
}
