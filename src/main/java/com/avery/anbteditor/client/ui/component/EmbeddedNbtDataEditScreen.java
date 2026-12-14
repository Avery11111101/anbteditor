package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.SnbtRawEditScreen;
import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import com.mojang.serialization.DataResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import static com.avery.anbteditor.client.ui.component.ComponentUiHelper.*;

/**
 * 內嵌實體、方塊實體、蜜蜂與硫磺方塊資料視覺化編輯器：
 * 支援 minecraft:entity_data、minecraft:bucket_entity_data、
 * minecraft:block_entity_data、minecraft:bees 與 minecraft:sulfur_cube_content。
 */
public final class EmbeddedNbtDataEditScreen extends Screen {

    private enum Mode { ENTITY_DATA, BUCKET_ENTITY_DATA, BLOCK_ENTITY_DATA, BEES, SULFUR_CUBE_CONTENT }

    private static final class BeeEntry {
        CompoundTag entityData;
        int ticksInHive, minTicksInHive;
        BeeEntry(CompoundTag entityData, int ticksInHive, int minTicksInHive) { this.entityData = entityData; this.ticksInHive = ticksInHive; this.minTicksInHive = minTicksInHive; }
    }

    private static final List<String> ENTITY_PRESETS = List.of("minecraft:pig", "minecraft:armor_stand", "minecraft:villager", "minecraft:zombie", "minecraft:bee", "minecraft:allay");
    private static final List<String> BLOCK_ENTITY_PRESETS = List.of("minecraft:chest", "minecraft:barrel", "minecraft:spawner", "minecraft:beehive", "minecraft:sign", "minecraft:skull");
    private static final List<String> SULFUR_PRESETS = List.of("minecraft:stone", "minecraft:cobblestone", "minecraft:netherrack", "minecraft:tuff", "minecraft:deepslate");

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final Mode mode;
    private final List<BeeEntry> bees = new ArrayList<>();
    private CompoundTag workingTag = new CompoundTag();
    private boolean rawSnbtMode = false, noAi = false, invulnerable = false, silent = false;
    private int selectedBeeIdx = -1, presetIdx = 0;
    private String idText = "", customNameText = "", originalCustomNamePlain = "", healthText = "", ageText = "", variantText = "", countText = "1", ticksText = "0", minTicksText = "600", errorMessage = "";
    private Tag originalCustomNameTag = null, originalVariantTag = null;
    private EditBox idBox, customNameBox, healthBox, ageBox, variantBox, countBox, ticksBox, minTicksBox;
    private MultiLineEditBox snbtBox;
    private BeeListWidget beeList;

    public EmbeddedNbtDataEditScreen(Screen parent, HolderLookup.Provider registries, Identifier componentId, Tag initialTag, BiConsumer<Identifier, Tag> onSaved) {
        super(Component.literal("內嵌資料編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent; this.registries = registries; this.componentId = componentId;
        this.initialTag = initialTag; this.onSaved = onSaved;
        this.mode = switch (componentId.getPath()) {
            case "bucket_entity_data" -> Mode.BUCKET_ENTITY_DATA;
            case "block_entity_data" -> Mode.BLOCK_ENTITY_DATA;
            case "bees" -> Mode.BEES;
            case "sulfur_cube_content" -> Mode.SULFUR_CUBE_CONTENT;
            default -> Mode.ENTITY_DATA;
        };
        loadInitialTag();
    }

    private void loadInitialTag() {
        if (mode == Mode.BEES) {
            if (initialTag instanceof ListTag lt) {
                for (Tag elem : lt) if (elem instanceof CompoundTag ct) {
                    CompoundTag ed = ct.getCompoundOrEmpty("entity_data").copy();
                    if (ed.isEmpty()) ed.putString("id", "minecraft:bee");
                    bees.add(new BeeEntry(ed, ct.getIntOr("ticks_in_hive", 0), ct.getIntOr("min_ticks_in_hive", 600)));
                }
            }
            return;
        }
        workingTag = initialTag instanceof CompoundTag ct ? ct.copy() : new CompoundTag();
        if (workingTag.isEmpty()) {
            if (mode == Mode.ENTITY_DATA) workingTag.putString("id", "minecraft:pig");
            else if (mode == Mode.BLOCK_ENTITY_DATA) workingTag.putString("id", "minecraft:chest");
            else if (mode == Mode.SULFUR_CUBE_CONTENT) { workingTag.putString("id", "minecraft:stone"); workingTag.putInt("count", 1); }
        }
        syncQuickFieldsFromWorkingTag();
    }

    private void syncQuickFieldsFromWorkingTag() {
        idText = workingTag.getStringOr("id", mode == Mode.BLOCK_ENTITY_DATA ? "minecraft:chest" : (mode == Mode.BUCKET_ENTITY_DATA ? "" : "minecraft:pig"));
        countText = Integer.toString(Math.max(1, workingTag.getIntOr("count", 1)));
        noAi = workingTag.getBooleanOr("NoAI", false);
        invulnerable = workingTag.getBooleanOr("Invulnerable", false);
        silent = workingTag.getBooleanOr("Silent", false);
        healthText = workingTag.contains("Health") ? formatFloat(workingTag.getFloatOr("Health", 20.0f)) : "";
        ageText = workingTag.contains("Age") ? Integer.toString(workingTag.getIntOr("Age", 0)) : "";
        originalCustomNameTag = workingTag.get("CustomName") != null ? workingTag.get("CustomName").copy() : null;
        customNameText = readCustomName(originalCustomNameTag);
        originalCustomNamePlain = customNameText;
        originalVariantTag = workingTag.get("Variant") != null ? workingTag.get("Variant").copy() : null;
        variantText = originalVariantTag instanceof StringTag st ? st.value()
                : (originalVariantTag instanceof NumericTag nt ? Integer.toString(nt.intValue()) : "");
    }

    private String readCustomName(Tag tag) {
        if (tag instanceof StringTag st) return st.value();
        if (tag == null) return "";
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        return ComponentSerialization.CODEC.parse(ops, tag).result().map(Component::getString).orElse("");
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2, boxW = Math.min(370, this.width - 32), leftX = centerX - boxW / 2;
        if (mode == Mode.BEES) initBeesWidgets(leftX, boxW);
        else {
            addBtn(this::addRenderableWidget, leftX + boxW - 108, 28, 108, 18, rawSnbtMode ? "返回快捷欄位" : "切換進階 SNBT", b -> toggleSnbtMode());
            if (rawSnbtMode) {
                snbtBox = MultiLineEditBox.builder().setX(leftX).setY(52)
                        .setPlaceholder(Component.literal("輸入完整 CompoundTag SNBT..."))
                        .build(this.font, boxW, Math.max(70, this.height - 96), Component.literal("SNBT"));
                snbtBox.setValue(SnbtUtils.toPrettySnbt(workingTag));
                addRenderableWidget(snbtBox);
            } else if (mode == Mode.SULFUR_CUBE_CONTENT) initSulfurWidgets(leftX, boxW);
            else initNbtQuickWidgets(leftX, boxW);
        }
        addBottomBar(this::addRenderableWidget, centerX, this.height - 26, this::saveAndClose, this::onClose, this::openRawSnbt);
    }

    private void initSulfurWidgets(int leftX, int boxW) {
        idBox = makeBox(font, this::addRenderableWidget, leftX, 64, boxW - 76, 18, "物品 ID", idText, "如 minecraft:stone", v -> { idText = v; errorMessage = ""; });
        addBtn(this::addRenderableWidget, leftX + boxW - 72, 64, 72, 18, "常見方塊", b -> { presetIdx = (presetIdx + 1) % SULFUR_PRESETS.size(); idBox.setValue(SULFUR_PRESETS.get(presetIdx)); });
        countBox = makeBox(font, this::addRenderableWidget, leftX, 108, 100, 18, "數量", countText, "正整數 (1-99)", v -> { countText = v; errorMessage = ""; });
    }

    private void initNbtQuickWidgets(int leftX, int boxW) {
        int y = 58;
        if (mode != Mode.BUCKET_ENTITY_DATA) {
            List<String> presets = mode == Mode.BLOCK_ENTITY_DATA ? BLOCK_ENTITY_PRESETS : ENTITY_PRESETS;
            idBox = makeBox(font, this::addRenderableWidget, leftX, y, boxW - 76, 18, "識別碼 (id)", idText, "如 " + presets.get(0), v -> { idText = v; errorMessage = ""; });
            addBtn(this::addRenderableWidget, leftX + boxW - 72, y, 72, 18, mode == Mode.BLOCK_ENTITY_DATA ? "常見方塊" : "常見實體", b -> { presetIdx = (presetIdx + 1) % presets.size(); idBox.setValue(presets.get(presetIdx)); });
            y += 26;
        }
        if (mode == Mode.BLOCK_ENTITY_DATA) {
            customNameBox = makeBox(font, this::addRenderableWidget, leftX, y + 12, boxW, 18, "CustomName", customNameText, "選填，自訂名稱", v -> { customNameText = v; errorMessage = ""; });
            return;
        }
        int triW = (boxW - 12) / 3, half = (boxW - 8) / 2, row2Y = y + 34, row3Y = y + 68;
        addToggle(this::addRenderableWidget, leftX, y, triW, 18, "NoAI", () -> noAi, v -> noAi = v);
        addToggle(this::addRenderableWidget, leftX + triW + 6, y, triW, 18, "Invulnerable", () -> invulnerable, v -> invulnerable = v);
        addToggle(this::addRenderableWidget, leftX + (triW + 6) * 2, y, triW, 18, "Silent", () -> silent, v -> silent = v);
        customNameBox = makeBox(font, this::addRenderableWidget, leftX, row2Y, half, 18, "CustomName", customNameText, "選填自訂名稱", v -> { customNameText = v; errorMessage = ""; });
        variantBox = makeBox(font, this::addRenderableWidget, leftX + half + 8, row2Y, half, 18, "Variant", variantText, "選填變種 ID 或整數", v -> { variantText = v; errorMessage = ""; });
        healthBox = makeBox(font, this::addRenderableWidget, leftX, row3Y, half, 18, "Health", healthText, "選填生命值 (浮點數)", v -> { healthText = v; errorMessage = ""; });
        ageBox = makeBox(font, this::addRenderableWidget, leftX + half + 8, row3Y, half, 18, "Age", ageText, "選填年齡 (整數，如 -24000)", v -> { ageText = v; errorMessage = ""; });
    }

    private void initBeesWidgets(int leftX, int boxW) {
        int formY = this.height - 96;
        beeList = new BeeListWidget(this.minecraft, boxW, Math.max(52, formY - 36), 30, 18);
        beeList.setX(leftX); beeList.reload(); addRenderableWidget(beeList);
        ticksBox = makeBox(font, this::addRenderableWidget, leftX, formY, 72, 18, "ticks_in_hive", ticksText, "已入巢 Ticks", v -> ticksText = v);
        minTicksBox = makeBox(font, this::addRenderableWidget, leftX + 76, formY, 72, 18, "min_ticks_in_hive", minTicksText, "最少 Ticks", v -> minTicksText = v);
        addBtn(this::addRenderableWidget, leftX + 152, formY, boxW - 152, 18, "編輯選取 entity_data SNBT", b -> openBeeEntityEditor());
        int row2Y = formY + 22;
        addBtn(this::addRenderableWidget, leftX, row2Y, 72, 18, "+ 新增蜜蜂", b -> addOrUpdateBee(false));
        addBtn(this::addRenderableWidget, leftX + 76, row2Y, 54, 18, "更新", b -> addOrUpdateBee(true));
        addBtn(this::addRenderableWidget, leftX + 134, row2Y, 54, 18, "刪除", b -> removeSelectedBee());
        addBtn(this::addRenderableWidget, leftX + 192, row2Y, 54, 18, "清空", b -> { bees.clear(); selectedBeeIdx = -1; beeList.reload(); });
    }

    private void toggleSnbtMode() {
        try {
            if (rawSnbtMode) { workingTag = SnbtUtils.parseCompound(snbtBox.getValue()); syncQuickFieldsFromWorkingTag(); rawSnbtMode = false; }
            else { applyQuickFieldsToWorkingTag(); rawSnbtMode = true; }
            errorMessage = ""; init();
        } catch (Exception e) { errorMessage = e.getMessage(); }
    }

    private void applyQuickFieldsToWorkingTag() {
        if (mode == Mode.SULFUR_CUBE_CONTENT) {
            Identifier itemId = Identifier.tryParse(idBox.getValue().trim());
            if (itemId == null) throw new IllegalArgumentException("物品 ID 格式錯誤（例如 minecraft:stone）");
            int count = parseNonNegativeInt(countBox.getValue(), "數量 (count)");
            if (count < 1 || count > 99) throw new IllegalArgumentException("數量須介於 1 至 99");
            workingTag.putString("id", itemId.toString()); workingTag.putInt("count", count);
            return;
        }
        if (mode == Mode.ENTITY_DATA || mode == Mode.BLOCK_ENTITY_DATA) {
            Identifier parsedId = Identifier.tryParse(idBox.getValue().trim());
            if (parsedId == null) throw new IllegalArgumentException("請輸入有效的 id（例如 minecraft:pig）");
            workingTag.putString("id", parsedId.toString());
        }
        String name = customNameBox.getValue().trim();
        if (name.isEmpty()) workingTag.remove("CustomName");
        else if (originalCustomNameTag != null && name.equals(originalCustomNamePlain)) workingTag.put("CustomName", originalCustomNameTag.copy());
        else workingTag.putString("CustomName", name);
        if (mode == Mode.BLOCK_ENTITY_DATA) return;

        if (noAi) workingTag.putBoolean("NoAI", true); else workingTag.remove("NoAI");
        if (invulnerable) workingTag.putBoolean("Invulnerable", true); else workingTag.remove("Invulnerable");
        if (silent) workingTag.putBoolean("Silent", true); else workingTag.remove("Silent");

        String hpRaw = healthBox.getValue().trim();
        if (hpRaw.isEmpty()) workingTag.remove("Health"); else workingTag.putFloat("Health", parseNonNegativeFloat(hpRaw, "Health"));
        String ageRaw = ageBox.getValue().trim();
        if (ageRaw.isEmpty()) workingTag.remove("Age");
        else { try { workingTag.putInt("Age", Integer.parseInt(ageRaw)); } catch (NumberFormatException e) { throw new IllegalArgumentException("Age 必須為有效整數"); } }
        String varRaw = variantBox.getValue().trim();
        if (varRaw.isEmpty()) workingTag.remove("Variant");
        else if ((originalVariantTag == null || originalVariantTag instanceof NumericTag) && varRaw.matches("-?\\d+")) workingTag.putInt("Variant", Integer.parseInt(varRaw));
        else workingTag.putString("Variant", varRaw);
    }

    private void selectBee(int idx) {
        if (idx < 0 || idx >= bees.size()) return;
        selectedBeeIdx = idx; BeeEntry b = bees.get(idx);
        ticksText = Integer.toString(b.ticksInHive); minTicksText = Integer.toString(b.minTicksInHive); init();
    }

    private void openBeeEntityEditor() {
        if (selectedBeeIdx < 0 || selectedBeeIdx >= bees.size()) { errorMessage = "請先在蜜蜂清單中選取一隻蜜蜂"; return; }
        BeeEntry target = bees.get(selectedBeeIdx);
        this.minecraft.setScreenAndShow(new SnbtRawEditScreen(this, target.entityData, updated -> { target.entityData = updated; if (beeList != null) beeList.reload(); }));
    }

    private void addOrUpdateBee(boolean update) {
        if (update && (selectedBeeIdx < 0 || selectedBeeIdx >= bees.size())) { errorMessage = "請先在清單中選取一隻蜜蜂"; return; }
        try {
            int ticks = parseNonNegativeInt(ticksBox.getValue(), "ticks_in_hive"), minTicks = parseNonNegativeInt(minTicksBox.getValue(), "min_ticks_in_hive");
            if (update) { BeeEntry e = bees.get(selectedBeeIdx); e.ticksInHive = ticks; e.minTicksInHive = minTicks; }
            else { CompoundTag ed = new CompoundTag(); ed.putString("id", "minecraft:bee"); bees.add(new BeeEntry(ed, ticks, minTicks)); selectedBeeIdx = bees.size() - 1; }
            errorMessage = ""; beeList.reload();
        } catch (IllegalArgumentException e) { errorMessage = e.getMessage(); }
    }

    private void removeSelectedBee() { if (selectedBeeIdx >= 0 && selectedBeeIdx < bees.size()) { bees.remove(selectedBeeIdx); selectedBeeIdx = -1; beeList.reload(); } }

    private Tag buildResultTagOrNull() {
        try {
            if (mode == Mode.BEES) {
                ListTag list = new ListTag();
                for (BeeEntry b : bees) {
                    CompoundTag ct = new CompoundTag();
                    ct.put("entity_data", b.entityData.copy()); ct.putInt("ticks_in_hive", b.ticksInHive); ct.putInt("min_ticks_in_hive", b.minTicksInHive);
                    list.add(ct);
                }
                return list;
            }
            if (rawSnbtMode) workingTag = SnbtUtils.parseCompound(snbtBox.getValue());
            else applyQuickFieldsToWorkingTag();
            return workingTag.copy();
        } catch (Exception e) { errorMessage = e.getMessage(); return null; }
    }

    private void saveAndClose() {
        Tag result = buildResultTagOrNull();
        if (result == null) return;
        DataComponentType<?> type = switch (mode) {
            case ENTITY_DATA -> DataComponents.ENTITY_DATA;
            case BUCKET_ENTITY_DATA -> DataComponents.BUCKET_ENTITY_DATA;
            case BLOCK_ENTITY_DATA -> DataComponents.BLOCK_ENTITY_DATA;
            case BEES -> DataComponents.BEES;
            case SULFUR_CUBE_CONTENT -> DataComponents.SULFUR_CUBE_CONTENT;
        };
        DataResult<?> validation = ComponentCodecBridge.decodeValue(type, result, registries);
        if (validation.isError()) { errorMessage = "Codec 驗證失敗: " + validation.error().map(DataResult.Error::message).orElse("格式不相符"); return; }
        onSaved.accept(componentId, result); onClose();
    }
    private void openRawSnbt() {
        Tag current = buildResultTagOrNull();
        Tag fallback = current != null ? current : (initialTag != null ? initialTag : (mode == Mode.BEES ? new ListTag() : new CompoundTag()));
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
        int boxW = Math.min(370, this.width - 32), leftX = this.width / 2 - boxW / 2;
        int y = mode == Mode.ENTITY_DATA ? 84 : 58;
        if (mode != Mode.BEES && !rawSnbtMode) {
            int half = (boxW - 8) / 2;
            if (mode == Mode.SULFUR_CUBE_CONTENT) {
                graphics.text(this.font, "吸收方塊物品 ID (id):", leftX, 52, 0xFFCCCCCC);
                graphics.text(this.font, "數量 (count):", leftX, 96, 0xFFCCCCCC);
            } else if (mode == Mode.BLOCK_ENTITY_DATA) {
                graphics.text(this.font, "方塊實體 ID (id):", leftX, 46, 0xFFCCCCCC);
                graphics.text(this.font, "自訂名稱 (CustomName，選填):", leftX, 84, 0xFFCCCCCC);
            } else {
                if (mode == Mode.ENTITY_DATA) graphics.text(this.font, "實體 ID (id):", leftX, 46, 0xFFCCCCCC);
                graphics.text(this.font, "CustomName:", leftX, y + 23, 0xFFCCCCCC);
                graphics.text(this.font, "Variant:", leftX + half + 8, y + 23, 0xFFCCCCCC);
                graphics.text(this.font, "Health:", leftX, y + 57, 0xFFCCCCCC);
                graphics.text(this.font, "Age:", leftX + half + 8, y + 57, 0xFFCCCCCC);
            }
        }
        if (!errorMessage.isEmpty()) graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 42, 0xFFFF5555);
    }

    @Override public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }

    private final class BeeListWidget extends ObjectSelectionList<BeeListWidget.Row> {
        BeeListWidget(Minecraft mc, int w, int h, int y, int itemH) { super(mc, w, h, y, itemH); }
        @Override public int getRowWidth() { return Math.max(220, this.width - 20); }
        void reload() { clearEntries(); for (int i = 0; i < bees.size(); i++) addEntry(new Row(i, bees.get(i))); }

        final class Row extends ObjectSelectionList.Entry<Row> {
            private final int index;
            private final BeeEntry entry;
            Row(int index, BeeEntry entry) { this.index = index; this.entry = entry; }
            private String summary() {
                String id = entry.entityData.getStringOr("id", "minecraft:bee"), name = readCustomName(entry.entityData.get("CustomName"));
                return "#" + (index + 1) + " " + id + (name.isEmpty() ? "" : " \"" + name + "\"") + " | 入巢:" + entry.ticksInHive + " / 最少:" + entry.minTicksInHive;
            }
            @Override
            //? if >=26.4 {
            public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
            //?} else {
            /*public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
            *///?}
                Font f = Minecraft.getInstance().font;
                int x = getContentX(), y = getContentY(), w = getContentWidth();
                if (index == selectedBeeIdx) graphics.fill(x, y, x + w, y + getContentHeight(), 0x553366AA);
                else if (hovered) graphics.fill(x, y, x + w, y + getContentHeight(), 0x33FFFFFF);
                graphics.text(f, f.plainSubstrByWidth(summary(), w - 10), x + 5, y + 4, 0xFFEAEAEA);
            }
            @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) { setSelected(this); selectBee(index); return true; }
            @Override public Component getNarration() { return Component.literal(summary()); }
        }
    }
}
