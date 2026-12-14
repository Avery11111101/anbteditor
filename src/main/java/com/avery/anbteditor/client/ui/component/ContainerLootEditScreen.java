package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import com.mojang.serialization.DataResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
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
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;

import static com.avery.anbteditor.client.ui.component.ComponentUiHelper.*;

/**
 * 容器內容、收納袋、已裝填投射物與戰利品表視覺化編輯器：
 * 支援 minecraft:container、minecraft:bundle_contents、
 * minecraft:charged_projectiles 與 minecraft:container_loot。
 */
public final class ContainerLootEditScreen extends Screen {

    private enum Mode { CONTAINER, BUNDLE_CONTENTS, CHARGED_PROJECTILES, CONTAINER_LOOT }

    private record ItemEntry(int slot, String itemId, int count, CompoundTag components) {
        CompoundTag toItemTag() {
            CompoundTag item = new CompoundTag();
            item.putString("id", itemId);
            item.putInt("count", count);
            if (components != null && !components.isEmpty()) {
                item.put("components", components.copy());
            }
            return item;
        }
    }

    private static final List<String> COMMON_ITEMS = List.of(
            "minecraft:diamond", "minecraft:emerald", "minecraft:golden_apple",
            "minecraft:totem_of_undying", "minecraft:ender_pearl", "minecraft:torch");
    private static final List<String> COMMON_PROJECTILES = List.of(
            "minecraft:arrow", "minecraft:spectral_arrow", "minecraft:tipped_arrow", "minecraft:firework_rocket");
    private static final List<String> COMMON_LOOT_TABLES = List.of(
            "minecraft:chests/simple_dungeon", "minecraft:chests/end_city_treasure",
            "minecraft:chests/bastion_treasure", "minecraft:chests/ancient_city", "minecraft:chests/woodland_mansion");

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final Mode mode;
    private final List<ItemEntry> items = new ArrayList<>();

    private int selectedIdx = -1, presetIdx = 0;
    private String slotText = "0", itemIdText, countText = "1";
    private String lootTableText = "minecraft:chests/simple_dungeon", seedText = "0", errorMessage = "";
    private EditBox boxSlot, boxItem, boxCount, boxLoot, boxSeed;
    private ItemListWidget listWidget;

    public ContainerLootEditScreen(
            Screen parent, HolderLookup.Provider registries, Identifier componentId,
            Tag initialTag, BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("容器/戰利品編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.initialTag = initialTag;
        this.onSaved = onSaved;
        this.mode = switch (componentId.getPath()) {
            case "bundle_contents" -> Mode.BUNDLE_CONTENTS;
            case "charged_projectiles" -> Mode.CHARGED_PROJECTILES;
            case "container_loot" -> Mode.CONTAINER_LOOT;
            default -> Mode.CONTAINER;
        };
        this.itemIdText = mode == Mode.CHARGED_PROJECTILES ? "minecraft:arrow" : "minecraft:diamond";
        loadInitialTag();
    }

    private void loadInitialTag() {
        if (mode == Mode.CONTAINER_LOOT) {
            if (initialTag instanceof CompoundTag ct) {
                lootTableText = ct.getStringOr("loot_table", "minecraft:chests/simple_dungeon");
                seedText = Long.toString(ct.getLongOr("seed", 0L));
            }
            return;
        }
        if (!(initialTag instanceof ListTag lt)) return;
        for (Tag elem : lt) {
            if (!(elem instanceof CompoundTag ct)) continue;
            if (mode == Mode.CONTAINER) {
                int slot = ct.getIntOr("slot", 0);
                CompoundTag item = ct.getCompoundOrEmpty("item");
                addLoadedItem(slot, item);
            } else {
                addLoadedItem(0, ct);
            }
        }
    }

    private void addLoadedItem(int slot, CompoundTag itemTag) {
        String id = itemTag.getStringOr("id", "");
        if (id.isEmpty()) return;
        int count = Math.max(1, itemTag.getIntOr("count", 1));
        CompoundTag comps = itemTag.getCompoundOrEmpty("components");
        items.add(new ItemEntry(slot, id, count, comps.isEmpty() ? null : comps.copy()));
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2, boxW = Math.min(360, this.width - 32), leftX = centerX - boxW / 2;
        if (mode == Mode.CONTAINER_LOOT) {
            initLootWidgets(leftX, boxW);
        } else {
            initItemListWidgets(leftX, boxW);
        }
        addBottomBar(this::addRenderableWidget, centerX, this.height - 26, this::saveAndClose, this::onClose, this::openRawSnbt);
    }

    private void initLootWidgets(int leftX, int boxW) {
        boxLoot = makeBox(font, this::addRenderableWidget, leftX, 50, boxW - 78, 20,
                "戰利品表 ID", lootTableText, "如 minecraft:chests/simple_dungeon", v -> { lootTableText = v; errorMessage = ""; });
        addBtn(this::addRenderableWidget, leftX + boxW - 74, 50, 74, 20, "常見戰利品", b -> {
            presetIdx = (presetIdx + 1) % COMMON_LOOT_TABLES.size();
            boxLoot.setValue(COMMON_LOOT_TABLES.get(presetIdx));
        });
        boxSeed = makeBox(font, this::addRenderableWidget, leftX, 94, boxW - 78, 20,
                "隨機種子", seedText, "長整數 (0 代表開啟時隨機)", v -> { seedText = v; errorMessage = ""; });
        addBtn(this::addRenderableWidget, leftX + boxW - 74, 94, 74, 20, "隨機種子", b ->
                boxSeed.setValue(Long.toString(ThreadLocalRandom.current().nextLong())));
    }

    private void initItemListWidgets(int leftX, int boxW) {
        int formY = this.height - 96;
        listWidget = new ItemListWidget(this.minecraft, boxW, Math.max(52, formY - 36), 30, 18);
        listWidget.setX(leftX);
        listWidget.reload();
        addRenderableWidget(listWidget);

        int itemX = leftX;
        int itemW = boxW - 74;
        if (mode == Mode.CONTAINER) {
            boxSlot = makeBox(font, this::addRenderableWidget, leftX, formY, 50, 18,
                    "格位", slotText, "格位 0-255", v -> slotText = v);
            itemX = leftX + 54;
            itemW = boxW - 128;
        }
        boxItem = makeBox(font, this::addRenderableWidget, itemX, formY, itemW, 18,
                "物品 ID", itemIdText, "如 minecraft:diamond", v -> itemIdText = v);
        List<String> presets = mode == Mode.CHARGED_PROJECTILES ? COMMON_PROJECTILES : COMMON_ITEMS;
        addBtn(this::addRenderableWidget, leftX + boxW - 70, formY, 70, 18, "常見物品", b -> {
            presetIdx = (presetIdx + 1) % presets.size();
            boxItem.setValue(presets.get(presetIdx));
        });

        int row2Y = formY + 22;
        boxCount = makeBox(font, this::addRenderableWidget, leftX, row2Y, 54, 18,
                "數量", countText, "數量 1-99", v -> countText = v);
        addBtn(this::addRenderableWidget, leftX + 58, row2Y, 54, 18, "+ 新增", b -> addOrUpdateItem(false));
        addBtn(this::addRenderableWidget, leftX + 116, row2Y, 50, 18, "更新", b -> addOrUpdateItem(true));
        addBtn(this::addRenderableWidget, leftX + 170, row2Y, 50, 18, "刪除", b -> removeSelectedItem());
        addBtn(this::addRenderableWidget, leftX + 224, row2Y, 50, 18, "清空", b -> { items.clear(); selectedIdx = -1; listWidget.reload(); });
    }

    private void selectRow(int idx) {
        if (idx < 0 || idx >= items.size()) return;
        selectedIdx = idx; ItemEntry e = items.get(idx);
        slotText = Integer.toString(e.slot()); itemIdText = e.itemId(); countText = Integer.toString(e.count());
        init();
    }

    private void addOrUpdateItem(boolean update) {
        if (update && (selectedIdx < 0 || selectedIdx >= items.size())) { errorMessage = "請先在清單中選取一項物品"; return; }
        try {
            int slot = 0;
            if (mode == Mode.CONTAINER) {
                slot = parseNonNegativeInt(boxSlot.getValue(), "格位 (slot)");
                if (slot > 255) throw new IllegalArgumentException("格位 (slot) 須介於 0 至 255");
                for (int i = 0; i < items.size(); i++)
                    if (items.get(i).slot() == slot && (!update || i != selectedIdx))
                        throw new IllegalArgumentException("格位 " + slot + " 已有其他物品");
            }
            Identifier itemId = Identifier.tryParse(boxItem.getValue().trim());
            if (itemId == null) throw new IllegalArgumentException("物品 ID 格式錯誤（例如 minecraft:diamond）");
            int count = parseNonNegativeInt(boxCount.getValue(), "數量 (count)");
            if (count < 1 || count > 99) throw new IllegalArgumentException("數量須介於 1 至 99");
            // 更新既有的項目時保留原有的 components；新增項目則建立純淨物品
            CompoundTag preserved = update ? items.get(selectedIdx).components() : null;
            ItemEntry entry = new ItemEntry(slot, itemId.toString(), count, preserved);
            if (update) items.set(selectedIdx, entry);
            else {
                items.add(entry); selectedIdx = items.size() - 1;
                if (mode == Mode.CONTAINER && boxSlot != null) { slotText = Integer.toString(Math.min(255, slot + 1)); boxSlot.setValue(slotText); }
            }
            errorMessage = ""; listWidget.reload();
        } catch (IllegalArgumentException e) { errorMessage = e.getMessage(); }
    }

    private void removeSelectedItem() {
        if (selectedIdx >= 0 && selectedIdx < items.size()) { items.remove(selectedIdx); selectedIdx = -1; listWidget.reload(); }
    }

    private Tag buildResultTagOrNull() {
        try {
            if (mode == Mode.CONTAINER_LOOT) {
                Identifier lootId = Identifier.tryParse(boxLoot.getValue().trim());
                if (lootId == null) throw new IllegalArgumentException("戰利品表 ID 格式錯誤");
                String rawSeed = boxSeed.getValue().trim();
                long seed;
                try { seed = rawSeed.isEmpty() ? 0L : Long.parseLong(rawSeed); }
                catch (NumberFormatException e) { throw new IllegalArgumentException("隨機種子必須為有效長整數"); }
                CompoundTag ct = new CompoundTag();
                ct.putString("loot_table", lootId.toString());
                if (seed != 0L) ct.putLong("seed", seed);
                return ct;
            }
            ListTag list = new ListTag();
            for (ItemEntry entry : items) {
                if (mode == Mode.CONTAINER) {
                    CompoundTag slotTag = new CompoundTag();
                    slotTag.putInt("slot", entry.slot()); slotTag.put("item", entry.toItemTag());
                    list.add(slotTag);
                } else list.add(entry.toItemTag());
            }
            return list;
        } catch (IllegalArgumentException e) { errorMessage = e.getMessage(); return null; }
    }

    private void saveAndClose() {
        Tag result = buildResultTagOrNull();
        if (result == null) return;
        DataComponentType<?> type = switch (mode) {
            case CONTAINER -> DataComponents.CONTAINER;
            case BUNDLE_CONTENTS -> DataComponents.BUNDLE_CONTENTS;
            case CHARGED_PROJECTILES -> DataComponents.CHARGED_PROJECTILES;
            case CONTAINER_LOOT -> DataComponents.CONTAINER_LOOT;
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
        Tag current = buildResultTagOrNull();
        Tag fallback = current != null ? current : (initialTag != null ? initialTag : (mode == Mode.CONTAINER_LOOT ? new CompoundTag() : new ListTag()));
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
        if (mode == Mode.CONTAINER_LOOT) {
            int leftX = this.width / 2 - Math.min(360, this.width - 32) / 2;
            graphics.text(this.font, "戰利品表 ID (loot_table):", leftX, 38, 0xFFCCCCCC);
            graphics.text(this.font, "隨機種子 (seed，長整數，0 為隨機):", leftX, 82, 0xFFCCCCCC);
        }
        if (!errorMessage.isEmpty()) {
            graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 42, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }

    private final class ItemListWidget extends ObjectSelectionList<ItemListWidget.Row> {
        ItemListWidget(Minecraft mc, int w, int h, int y, int itemH) { super(mc, w, h, y, itemH); }
        @Override public int getRowWidth() { return Math.max(220, this.width - 20); }
        void reload() { clearEntries(); for (int i = 0; i < items.size(); i++) addEntry(new Row(i, items.get(i))); }

        final class Row extends ObjectSelectionList.Entry<Row> {
            private final int index;
            private final ItemEntry entry;
            Row(int index, ItemEntry entry) { this.index = index; this.entry = entry; }

            private String summary() {
                String prefix = mode == Mode.CONTAINER ? "[格位 " + entry.slot() + "] " : "#" + (index + 1) + " ";
                String compSuffix = (entry.components() != null && !entry.components().isEmpty()) ? " [保留組件]" : "";
                return prefix + entry.itemId() + " x" + entry.count() + compSuffix;
            }

            @Override
            //? if >=26.4 {
            public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
            //?} else {
            /*public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
            *///?}
                Font f = Minecraft.getInstance().font;
                int x = getContentX(), y = getContentY(), w = getContentWidth();
                if (index == selectedIdx) graphics.fill(x, y, x + w, y + getContentHeight(), 0x553366AA);
                else if (hovered) graphics.fill(x, y, x + w, y + getContentHeight(), 0x33FFFFFF);
                graphics.text(f, f.plainSubstrByWidth(summary(), w - 10), x + 5, y + 4, 0xFFEAEAEA);
            }

            @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) { setSelected(this); selectRow(index); return true; }
            @Override public Component getNarration() { return Component.literal(summary()); }
        }
    }
}
