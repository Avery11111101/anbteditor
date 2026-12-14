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
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static com.avery.anbteditor.client.ui.component.ComponentUiHelper.*;

/**
 * 工具、武器與格擋攻擊組件視覺化編輯器：
 * 支援 minecraft:tool、minecraft:weapon、minecraft:blocks_attacks。
 */
public final class ToolWeaponEditScreen extends Screen {

    private enum Mode { TOOL, WEAPON, BLOCKS_ATTACKS }

    private record ToolRuleEntry(String blocks, Float speed, Boolean correctForDrops) {
        CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.put("blocks", parseHolderSetTag(blocks, "方塊/標籤"));
            if (speed != null) tag.putFloat("speed", speed);
            if (correctForDrops != null) tag.putBoolean("correct_for_drops", correctForDrops);
            return tag;
        }
    }

    private static final List<String> COMMON_BLOCK_TAGS = List.of(
            "#minecraft:mineable/pickaxe", "#minecraft:mineable/axe",
            "#minecraft:mineable/shovel", "#minecraft:mineable/hoe", "#minecraft:sword_efficient"
    );
    private static final List<String> COMMON_BYPASS_TAGS = List.of(
            "", "#minecraft:bypasses_shield", "#minecraft:bypasses_armor", "#minecraft:is_explosion"
    );
    private static final List<String> COMMON_BLOCK_SOUNDS = List.of(
            "", "minecraft:item.shield.block", "minecraft:entity.player.attack.nodamage"
    );

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final Mode mode;

    private String defaultSpeedText = "1.0", damagePerBlockText = "1", itemDamageText = "1", disableBlockingText = "0";
    private String blockDelayText = "0", disableCooldownScaleText = "1.0", bypassedByText = "", blockSoundText = "";
    private String ruleBlocksText = "#minecraft:mineable/pickaxe", ruleSpeedText = "6.0", errorMessage = "";
    private boolean canDestroyInCreative = true;
    private Boolean ruleCorrect = Boolean.TRUE;
    private int selectedRuleIdx = -1, blockTagPresetIdx = 0, bypassPresetIdx = 0, soundPresetIdx = 0;
    private final List<ToolRuleEntry> rules = new ArrayList<>();
    private RuleListWidget ruleListWidget;
    private EditBox boxA, boxB, boxC, boxD;

    public ToolWeaponEditScreen(
            Screen parent, HolderLookup.Provider registries, Identifier componentId,
            Tag initialTag, BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("工具/武器/防禦編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.initialTag = initialTag;
        this.onSaved = onSaved;
        this.mode = switch (componentId.getPath()) {
            case "weapon" -> Mode.WEAPON;
            case "blocks_attacks" -> Mode.BLOCKS_ATTACKS;
            default -> Mode.TOOL;
        };
        loadInitialTag();
    }

    private void loadInitialTag() {
        if (!(initialTag instanceof CompoundTag ct)) return;
        switch (mode) {
            case TOOL -> {
                defaultSpeedText = formatFloat(ct.getFloatOr("default_mining_speed", 1.0f));
                damagePerBlockText = String.valueOf(ct.getIntOr("damage_per_block", 1));
                canDestroyInCreative = ct.getBooleanOr("can_destroy_blocks_in_creative", true);
                for (Tag elem : ct.getListOrEmpty("rules")) {
                    if (elem instanceof CompoundTag rt) {
                        String blk = readHolderSetText(rt, "blocks", "");
                        if (!blk.isEmpty()) {
                            rules.add(new ToolRuleEntry(blk, rt.getFloat("speed").orElse(null), rt.getBoolean("correct_for_drops").orElse(null)));
                        }
                    }
                }
            }
            case WEAPON -> {
                itemDamageText = String.valueOf(ct.getIntOr("item_damage_per_attack", 1));
                disableBlockingText = formatFloat(ct.getFloatOr("disable_blocking_for_seconds", 0.0f));
            }
            case BLOCKS_ATTACKS -> {
                blockDelayText = formatFloat(ct.getFloatOr("block_delay_seconds", 0.0f));
                disableCooldownScaleText = formatFloat(ct.getFloatOr("disable_cooldown_scale", 1.0f));
                bypassedByText = readHolderSetText(ct, "bypassed_by", "");
                blockSoundText = readSoundText(ct, "block_sound");
            }
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2;
        int boxW = Math.min(360, this.width - 32);
        int leftX = centerX - boxW / 2;

        switch (mode) {
            case TOOL -> initToolWidgets(leftX, boxW);
            case WEAPON -> initWeaponWidgets(leftX, boxW);
            case BLOCKS_ATTACKS -> initBlocksAttacksWidgets(leftX, boxW);
        }

        ComponentUiHelper.addBottomBar(this::addRenderableWidget, centerX, this.height - 26,
                this::saveAndClose, this::onClose, this::openRawSnbt);
    }

    private EditBox box(int x, int y, int w, int h, String label, String val, String hint, Consumer<String> onChange) {
        return makeBox(font, this::addRenderableWidget, x, y, w, h, label, val, hint, onChange);
    }

    private void btn(int x, int y, int w, int h, String label, Consumer<Button> onPress) {
        addBtn(this::addRenderableWidget, x, y, w, h, label, onPress);
    }

    private void initToolWidgets(int leftX, int boxW) {
        int half = (boxW - 8) / 2;
        boxA = box(leftX, 34, half, 18, "預設速度", defaultSpeedText, "如 1.0", v -> { defaultSpeedText = v; errorMessage = ""; });
        boxB = box(leftX + half + 8, 34, half, 18, "每方塊耐久損耗", damagePerBlockText, "非負整數 (如 1)", v -> { damagePerBlockText = v; errorMessage = ""; });
        addToggle(this::addRenderableWidget, leftX, 56, boxW, 18, "創造模式可破壞方塊", () -> canDestroyInCreative, v -> canDestroyInCreative = v);
        int formY = this.height - 96;
        ruleListWidget = new RuleListWidget(this.minecraft, boxW, Math.max(46, formY - 82), 78, 18);
        ruleListWidget.setX(leftX);
        ruleListWidget.reload();
        addRenderableWidget(ruleListWidget);
        int blkW = Math.max(100, boxW - 140);
        boxC = box(leftX, formY, blkW, 18, "方塊/標籤", ruleBlocksText, "#minecraft:mineable/pickaxe", v -> ruleBlocksText = v);
        btn(leftX + blkW + 4, formY, 64, 18, "常見標籤", b -> { blockTagPresetIdx = (blockTagPresetIdx + 1) % COMMON_BLOCK_TAGS.size(); boxC.setValue(COMMON_BLOCK_TAGS.get(blockTagPresetIdx)); });
        boxD = box(leftX + blkW + 72, formY, 68, 18, "速度", ruleSpeedText, "選填(>0)", v -> ruleSpeedText = v);
        int row2Y = formY + 22;
        btn(leftX, row2Y, 130, 18, correctText(), b -> { ruleCorrect = ruleCorrect == null ? Boolean.TRUE : (ruleCorrect ? Boolean.FALSE : null); b.setMessage(Component.literal(correctText())); });
        btn(leftX + 134, row2Y, 54, 18, "+ 新增", b -> addOrUpdateRule(false));
        btn(leftX + 192, row2Y, 54, 18, "更新", b -> addOrUpdateRule(true));
        btn(leftX + 250, row2Y, 54, 18, "刪除", b -> removeSelectedRule());
        if (boxW >= 350) btn(leftX + 308, row2Y, 52, 18, "清空", b -> { rules.clear(); selectedRuleIdx = -1; ruleListWidget.reload(); });
    }

    private void initWeaponWidgets(int leftX, int boxW) {
        boxA = box(leftX, 52, 130, 20, "每次攻擊耐久損耗", itemDamageText, "非負整數 (預設 1)", v -> { itemDamageText = v; errorMessage = ""; });
        btn(leftX + 136, 52, 34, 20, "-1", b -> adjustWeaponInt(-1));
        btn(leftX + 174, 52, 34, 20, "+1", b -> adjustWeaponInt(1));

        boxB = box(leftX, 94, 130, 20, "破盾冷卻秒數", disableBlockingText, "秒數 (預設 0)", v -> { disableBlockingText = v; errorMessage = ""; });
        btn(leftX + 136, 94, 48, 20, "0秒", b -> boxB.setValue("0"));
        btn(leftX + 188, 94, 54, 20, "1.6秒", b -> boxB.setValue("1.6"));
        btn(leftX + 246, 94, 54, 20, "5.0秒", b -> boxB.setValue("5"));
    }

    private void initBlocksAttacksWidgets(int leftX, int boxW) {
        int half = (boxW - 8) / 2;
        boxA = box(leftX, 50, half, 20, "舉盾延遲秒數", blockDelayText, "預設 0.0", v -> { blockDelayText = v; errorMessage = ""; });
        boxB = box(leftX + half + 8, 50, half, 20, "破盾冷卻倍率", disableCooldownScaleText, "預設 1.0", v -> { disableCooldownScaleText = v; errorMessage = ""; });
        boxC = box(leftX, 90, boxW - 76, 20, "穿透傷害標籤", bypassedByText, "選填，如 #minecraft:bypasses_shield", v -> { bypassedByText = v; errorMessage = ""; });
        btn(leftX + boxW - 72, 90, 72, 20, "切換標籤", b -> { bypassPresetIdx = (bypassPresetIdx + 1) % COMMON_BYPASS_TAGS.size(); boxC.setValue(COMMON_BYPASS_TAGS.get(bypassPresetIdx)); });
        boxD = box(leftX, 130, boxW - 76, 20, "格擋音效 ID", blockSoundText, "選填，如 minecraft:item.shield.block", v -> { blockSoundText = v; errorMessage = ""; });
        btn(leftX + boxW - 72, 130, 72, 20, "切換音效", b -> { soundPresetIdx = (soundPresetIdx + 1) % COMMON_BLOCK_SOUNDS.size(); boxD.setValue(COMMON_BLOCK_SOUNDS.get(soundPresetIdx)); });
    }

    private void adjustWeaponInt(int delta) {
        int cur = 1;
        try { cur = Integer.parseInt(boxA.getValue().trim()); } catch (NumberFormatException ignored) { }
        boxA.setValue(String.valueOf(Math.max(0, cur + delta)));
    }

    private String correctText() {
        return ruleCorrect == null ? "正確工具: 未指定" : (ruleCorrect ? "正確工具: §a是" : "正確工具: §c否");
    }

    private void selectRule(int idx) {
        if (idx < 0 || idx >= rules.size()) return;
        selectedRuleIdx = idx;
        ToolRuleEntry entry = rules.get(idx);
        ruleBlocksText = entry.blocks();
        ruleSpeedText = entry.speed() != null ? formatFloat(entry.speed()) : "";
        ruleCorrect = entry.correctForDrops();
        init();
    }

    private void addOrUpdateRule(boolean update) {
        if (update && (selectedRuleIdx < 0 || selectedRuleIdx >= rules.size())) {
            errorMessage = "請先在清單中選取一筆挖掘規則";
            return;
        }
        try {
            String rawBlocks = boxC.getValue().trim();
            parseHolderSetTag(rawBlocks, "方塊/標籤");
            String rawSpeed = boxD.getValue().trim();
            Float spd = rawSpeed.isEmpty() ? null : parseFiniteFloat(rawSpeed, "挖掘速度");
            if (spd != null && spd <= 0.0f) { errorMessage = "挖掘速度必須大於 0"; return; }
            ToolRuleEntry entry = new ToolRuleEntry(rawBlocks, spd, ruleCorrect);
            if (update) rules.set(selectedRuleIdx, entry);
            else { rules.add(entry); selectedRuleIdx = rules.size() - 1; }
            errorMessage = "";
            ruleListWidget.reload();
        } catch (IllegalArgumentException e) { errorMessage = e.getMessage(); }
    }

    private void removeSelectedRule() {
        if (selectedRuleIdx >= 0 && selectedRuleIdx < rules.size()) {
            rules.remove(selectedRuleIdx);
            selectedRuleIdx = -1;
            ruleListWidget.reload();
        }
    }

    private CompoundTag buildResultTagOrNull() {
        CompoundTag tag = new CompoundTag();
        try {
            switch (mode) {
                case TOOL -> {
                    ListTag list = new ListTag();
                    for (ToolRuleEntry r : rules) list.add(r.toTag());
                    tag.put("rules", list);
                    tag.putFloat("default_mining_speed", parseFiniteFloat(boxA.getValue(), "預設挖掘速度"));
                    tag.putInt("damage_per_block", parseNonNegativeInt(boxB.getValue(), "每方塊耐久損耗"));
                    tag.putBoolean("can_destroy_blocks_in_creative", canDestroyInCreative);
                }
                case WEAPON -> {
                    tag.putInt("item_damage_per_attack", parseNonNegativeInt(boxA.getValue(), "每次攻擊耐久損耗"));
                    tag.putFloat("disable_blocking_for_seconds", parseNonNegativeFloat(boxB.getValue(), "破盾冷卻秒數"));
                }
                case BLOCKS_ATTACKS -> {
                    tag.putFloat("block_delay_seconds", parseNonNegativeFloat(boxA.getValue(), "舉盾延遲秒數"));
                    tag.putFloat("disable_cooldown_scale", parseNonNegativeFloat(boxB.getValue(), "破盾冷卻倍率"));
                    String bypassRaw = boxC.getValue().trim();
                    if (!bypassRaw.isEmpty()) tag.put("bypassed_by", parseHolderSetTag(bypassRaw, "穿透傷害標籤"));
                    writeOptionalIdentifier(tag, "block_sound", boxD.getValue(), "格擋音效");
                    if (initialTag instanceof CompoundTag src) copyIfPresent(src, tag, "damage_reductions", "item_damage", "disabled_sound");
                }
            }
            return tag;
        } catch (IllegalArgumentException e) { errorMessage = e.getMessage(); return null; }
    }

    private void saveAndClose() {
        CompoundTag result = buildResultTagOrNull();
        if (result == null) return;
        DataComponentType<?> type = switch (mode) {
            case TOOL -> DataComponents.TOOL;
            case WEAPON -> DataComponents.WEAPON;
            case BLOCKS_ATTACKS -> DataComponents.BLOCKS_ATTACKS;
        };
        DataResult<?> validation = ComponentCodecBridge.decodeValue(type, result, registries);
        if (validation.isError()) {
            errorMessage = "Codec 驗證失敗: " + validation.error().map(DataResult.Error::message).orElse("格式不相符");
            return;
        }
        onSaved.accept(componentId, result);
        onClose();
    }

    private void openRawSnbt() {
        CompoundTag current = buildResultTagOrNull();
        Tag fallback = current != null ? current : (initialTag != null ? initialTag : new CompoundTag());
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
        int boxW = Math.min(360, this.width - 32), leftX = this.width / 2 - boxW / 2, half = (boxW - 8) / 2;
        switch (mode) {
            case TOOL -> {
                graphics.text(this.font, "預設挖掘速度:", leftX, 23, 0xFFCCCCCC);
                graphics.text(this.font, "每方塊耐久損耗:", leftX + half + 8, 23, 0xFFCCCCCC);
            }
            case WEAPON -> {
                graphics.text(this.font, "每次攻擊損耗耐久 (item_damage_per_attack):", leftX, 40, 0xFFCCCCCC);
                graphics.text(this.font, "禁用盾牌秒數 (disable_blocking_for_seconds):", leftX, 82, 0xFFCCCCCC);
            }
            case BLOCKS_ATTACKS -> {
                graphics.text(this.font, "舉盾延遲 (秒):", leftX, 38, 0xFFCCCCCC);
                graphics.text(this.font, "破盾冷卻倍率:", leftX + half + 8, 38, 0xFFCCCCCC);
                graphics.text(this.font, "可穿透傷害標籤 (bypassed_by，選填):", leftX, 78, 0xFFCCCCCC);
                graphics.text(this.font, "格擋音效 ID (block_sound，選填):", leftX, 118, 0xFFCCCCCC);
            }
        }
        if (!errorMessage.isEmpty()) graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 44, 0xFFFF5555);
    }

    @Override
    public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }

    private final class RuleListWidget extends ObjectSelectionList<RuleListWidget.Row> {
        RuleListWidget(Minecraft mc, int w, int h, int y, int itemH) { super(mc, w, h, y, itemH); }
        @Override public int getRowWidth() { return Math.max(220, this.width - 20); }
        void reload() { clearEntries(); for (int i = 0; i < rules.size(); i++) addEntry(new Row(i, rules.get(i))); }

        final class Row extends ObjectSelectionList.Entry<Row> {
            private final int index;
            private final ToolRuleEntry entry;
            Row(int index, ToolRuleEntry entry) { this.index = index; this.entry = entry; }

            @Override
            //? if >=26.4 {
            public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
            //?} else {
            /*public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
            *///?}
                Font f = Minecraft.getInstance().font;
                int x = getContentX(), y = getContentY(), w = getContentWidth();
                if (index == selectedRuleIdx) graphics.fill(x, y, x + w, y + getContentHeight(), 0x553366AA);
                else if (hovered) graphics.fill(x, y, x + w, y + getContentHeight(), 0x33FFFFFF);
                String spd = entry.speed() != null ? " | 速度:" + formatFloat(entry.speed()) : "";
                String corr = entry.correctForDrops() != null ? (entry.correctForDrops() ? " | §a可掉落" : " | §c不可掉落") : "";
                graphics.text(f, f.plainSubstrByWidth(entry.blocks() + spd + corr, w - 10), x + 5, y + 4, 0xFFEAEAEA);
            }
            @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) { setSelected(this); selectRule(index); return true; }
            @Override public Component getNarration() { return Component.literal(entry.blocks()); }
        }
    }
}
