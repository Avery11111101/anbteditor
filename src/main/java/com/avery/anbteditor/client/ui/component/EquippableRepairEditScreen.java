package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import com.mojang.serialization.DataResult;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.function.BiConsumer;

/**
 * 可裝備設定與修復材料視覺化編輯器：
 * 支援 minecraft:equippable 與 minecraft:repairable。
 */
public final class EquippableRepairEditScreen extends Screen {

    private record RepairPreset(String label, String value) {}

    private static final List<String> SLOTS = List.of(
            "head", "chest", "legs", "feet", "body", "mainhand", "offhand", "saddle"
    );
    private static final List<String> SLOT_LABELS = List.of(
            "頭部 (head)", "胸部 (chest)", "腿部 (legs)", "腳部 (feet)",
            "身體 (body)", "主手 (mainhand)", "副手 (offhand)", "鞍 (saddle)"
    );
    private static final List<String> EQUIP_SOUNDS = List.of(
            "", "minecraft:item.armor.equip_diamond", "minecraft:item.armor.equip_iron",
            "minecraft:item.armor.equip_netherite", "minecraft:item.armor.equip_elytra", "minecraft:item.armor.equip_generic"
    );
    private static final List<RepairPreset> REPAIR_PRESETS = List.of(
            new RepairPreset("鑽石 (diamond)", "minecraft:diamond"),
            new RepairPreset("鐵錠 (iron_ingot)", "minecraft:iron_ingot"),
            new RepairPreset("獄髓錠 (netherite_ingot)", "minecraft:netherite_ingot"),
            new RepairPreset("金錠 (gold_ingot)", "minecraft:gold_ingot"),
            new RepairPreset("木材 (#planks)", "#minecraft:planks"),
            new RepairPreset("石材 (#stone_tool_materials)", "#minecraft:stone_tool_materials")
    );

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final boolean isRepairable;

    // EQUIPPABLE 狀態
    private int slotIdx = 0, soundPresetIdx = 0;
    private String equipSoundText = "", assetIdText = "";
    private boolean dispensable = true, swappable = true, damageOnHurt = true, equipOnInteract = false;

    // REPAIRABLE 狀態
    private String repairItemsText = "minecraft:diamond";

    private EditBox boxA, boxB;
    private String errorMessage = "";

    public EquippableRepairEditScreen(
            Screen parent, HolderLookup.Provider registries, Identifier componentId,
            Tag initialTag, BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("裝備/修復編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.initialTag = initialTag;
        this.onSaved = onSaved;
        this.isRepairable = "repairable".equals(componentId.getPath());
        loadInitialTag();
    }

    private void loadInitialTag() {
        if (!(initialTag instanceof CompoundTag ct)) return;
        if (!isRepairable) {
            int idx = SLOTS.indexOf(ct.getStringOr("slot", "head"));
            slotIdx = idx >= 0 ? idx : 0;
            equipSoundText = ComponentUiHelper.readSoundText(ct, "equip_sound");
            assetIdText = ct.getStringOr("asset_id", "");
            dispensable = ct.getBooleanOr("dispensable", true);
            swappable = ct.getBooleanOr("swappable", true);
            damageOnHurt = ct.getBooleanOr("damage_on_hurt", true);
            equipOnInteract = ct.getBooleanOr("equip_on_interact", false);
        } else {
            repairItemsText = ComponentUiHelper.readHolderSetText(ct, "items", "minecraft:diamond");
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2;
        int boxW = Math.min(350, this.width - 36);
        int leftX = centerX - boxW / 2;

        if (!isRepairable) {
            initEquippableWidgets(leftX, boxW);
        } else {
            initRepairableWidgets(leftX, boxW);
        }

        ComponentUiHelper.addBottomBar(this::addRenderableWidget, centerX, this.height - 26,
                this::saveAndClose, this::onClose, this::openRawSnbt);
    }

    private void initEquippableWidgets(int leftX, int boxW) {
        ComponentUiHelper.addBtn(this::addRenderableWidget, leftX, 46, boxW, 20,
                "裝備欄位: " + SLOT_LABELS.get(slotIdx), btn -> {
                    slotIdx = (slotIdx + 1) % SLOTS.size();
                    btn.setMessage(Component.literal("裝備欄位: " + SLOT_LABELS.get(slotIdx)));
                });

        boxA = ComponentUiHelper.makeBox(font, this::addRenderableWidget, leftX, 82, boxW - 76, 20,
                "穿戴音效 ID", equipSoundText, "選填，如 minecraft:item.armor.equip_diamond",
                v -> { equipSoundText = v; errorMessage = ""; });
        ComponentUiHelper.addBtn(this::addRenderableWidget, leftX + boxW - 72, 82, 72, 20, "切換音效", b -> {
            soundPresetIdx = (soundPresetIdx + 1) % EQUIP_SOUNDS.size();
            boxA.setValue(EQUIP_SOUNDS.get(soundPresetIdx));
        });

        boxB = ComponentUiHelper.makeBox(font, this::addRenderableWidget, leftX, 120, boxW, 20,
                "裝備外觀資產 ID", assetIdText, "選填，如 minecraft:diamond",
                v -> { assetIdText = v; errorMessage = ""; });

        int half = (boxW - 8) / 2;
        ComponentUiHelper.addToggle(this::addRenderableWidget, leftX, 148, half, 20,
                "發射器穿戴", () -> dispensable, v -> dispensable = v);
        ComponentUiHelper.addToggle(this::addRenderableWidget, leftX + half + 8, 148, half, 20,
                "右鍵替換", () -> swappable, v -> swappable = v);
        ComponentUiHelper.addToggle(this::addRenderableWidget, leftX, 174, half, 20,
                "受傷損耗耐久", () -> damageOnHurt, v -> damageOnHurt = v);
        ComponentUiHelper.addToggle(this::addRenderableWidget, leftX + half + 8, 174, half, 20,
                "右鍵生物穿戴", () -> equipOnInteract, v -> equipOnInteract = v);
    }

    private void initRepairableWidgets(int leftX, int boxW) {
        boxA = ComponentUiHelper.makeBox(font, this::addRenderableWidget, leftX, 50, boxW, 20,
                "修復材料 ID 或標籤", repairItemsText, "例如 minecraft:diamond 或 #minecraft:planks",
                v -> { repairItemsText = v; errorMessage = ""; });

        int gap = 8;
        int colW = (boxW - gap) / 2;
        for (int i = 0; i < REPAIR_PRESETS.size(); i++) {
            RepairPreset preset = REPAIR_PRESETS.get(i);
            int bx = leftX + (i % 2) * (colW + gap);
            int by = 88 + (i / 2) * 24;
            ComponentUiHelper.addBtn(this::addRenderableWidget, bx, by, colW, 20, preset.label(), b -> {
                repairItemsText = preset.value();
                if (boxA != null) boxA.setValue(repairItemsText);
                errorMessage = "";
            });
        }
    }

    private CompoundTag buildResultTagOrNull() {
        CompoundTag tag = new CompoundTag();
        try {
            if (!isRepairable) {
                tag.putString("slot", SLOTS.get(slotIdx));
                ComponentUiHelper.writeOptionalIdentifier(tag, "equip_sound", boxA.getValue(), "穿戴音效");
                ComponentUiHelper.writeOptionalIdentifier(tag, "asset_id", boxB.getValue(), "外觀資產 ID");
                tag.putBoolean("dispensable", dispensable);
                tag.putBoolean("swappable", swappable);
                tag.putBoolean("damage_on_hurt", damageOnHurt);
                tag.putBoolean("equip_on_interact", equipOnInteract);
                if (initialTag instanceof CompoundTag src) {
                    ComponentUiHelper.copyIfPresent(src, tag,
                            "camera_overlay", "allowed_entities", "can_be_sheared", "shearing_sound");
                }
            } else {
                tag.put("items", ComponentUiHelper.parseHolderSetTag(boxA.getValue(), "修復材料 (items)"));
            }
            return tag;
        } catch (IllegalArgumentException e) {
            errorMessage = e.getMessage();
            return null;
        }
    }

    private void saveAndClose() {
        CompoundTag result = buildResultTagOrNull();
        if (result == null) return;
        DataResult<?> validation = isRepairable
                ? ComponentCodecBridge.decodeValue(DataComponents.REPAIRABLE, result, registries)
                : ComponentCodecBridge.decodeValue(DataComponents.EQUIPPABLE, result, registries);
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
        graphics.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
        int leftX = this.width / 2 - Math.min(350, this.width - 36) / 2;
        if (!isRepairable) {
            graphics.text(this.font, "穿戴位置 (slot):", leftX, 34, 0xFFCCCCCC);
            graphics.text(this.font, "穿戴音效 ID (equip_sound，選填):", leftX, 70, 0xFFCCCCCC);
            graphics.text(this.font, "盔甲外觀資產 ID (asset_id，選填):", leftX, 108, 0xFFCCCCCC);
        } else {
            graphics.text(this.font, "修復材料 (items，支援物品 ID、#標籤 或逗號分隔):", leftX, 38, 0xFFCCCCCC);
            graphics.text(this.font, "常用修復材料快捷填入:", leftX, 76, 0xFFAAAAAA);
        }
        if (!errorMessage.isEmpty()) {
            graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 44, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }
}
