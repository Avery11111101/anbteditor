package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.SnbtUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.component.ItemAttributeModifiers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/**
 * 屬性修飾符視覺化編輯器：動態讀取 Attribute 註冊表並以中文顯示屬性、裝備欄位與運算方式。
 */
public final class AttributeModifiersEditScreen extends Screen {

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final List<Holder.Reference<Attribute>> allAttributes = new ArrayList<>();
    private final List<ItemAttributeModifiers.Entry> entries = new ArrayList<>();

    private ModifierListWidget listWidget;
    private int selectedIndex = -1;

    private Holder<Attribute> currentAttribute;
    private int slotIndex = 1; // 預設 MAINHAND
    private int opIndex = 0;   // 預設 ADD_VALUE
    private EditBox amountBox;
    private EditBox modifierIdBox;
    private Button attrButton;
    private Button slotButton;
    private Button opButton;
    private String statusMessage = "";

    public AttributeModifiersEditScreen(
            Screen parent,
            HolderLookup.Provider registries,
            Identifier componentId,
            ItemAttributeModifiers initial,
            BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("屬性修飾符編輯器"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.onSaved = onSaved;

        registries.lookup(Registries.ATTRIBUTE).ifPresent(lookup ->
                lookup.listElements().forEach(allAttributes::add)
        );
        allAttributes.sort(Comparator.comparing(TranslationHelper::attributeName));
        if (!allAttributes.isEmpty()) {
            currentAttribute = allAttributes.get(0);
        }
        if (initial != null) {
            entries.addAll(initial.modifiers());
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int topY = 30;
        int formHeight = 96;
        int listHeight = Math.max(60, this.height - topY - formHeight - 38);

        addRenderableWidget(Button.builder(Component.literal("刪除選取"), btn -> removeSelected())
                .bounds(16, topY, 76, 20).build());
        addRenderableWidget(Button.builder(Component.literal("清除全部"), btn -> {
            entries.clear();
            selectedIndex = -1;
            refreshList();
        }).bounds(96, topY, 76, 20).build());
        addRenderableWidget(Button.builder(Component.literal("進階 SNBT"), btn -> openRawSnbt())
                .bounds(this.width - 102, topY, 86, 20).build());

        listWidget = new ModifierListWidget(this.minecraft, this.width - 32, listHeight, topY + 24, 20);
        listWidget.setX(16);
        refreshList();
        addRenderableWidget(listWidget);

        int formY = topY + 24 + listHeight + 8;
        int halfW = Math.max(140, (this.width - 40) / 2);

        attrButton = addRenderableWidget(Button.builder(
                Component.literal("屬性: " + TranslationHelper.attributeName(currentAttribute)),
                btn -> this.minecraft.setScreenAndShow(new AttributePickerScreen())
        ).bounds(16, formY, halfW, 20).build());

        EquipmentSlotGroup[] slots = EquipmentSlotGroup.values();
        slotButton = addRenderableWidget(Button.builder(
                Component.literal("欄位: " + TranslationHelper.slotName(slots[slotIndex])),
                btn -> {
                    slotIndex = (slotIndex + 1) % slots.length;
                    btn.setMessage(Component.literal("欄位: " + TranslationHelper.slotName(slots[slotIndex])));
                }
        ).bounds(24 + halfW, formY, halfW, 20).build());

        int row2Y = formY + 24;
        AttributeModifier.Operation[] ops = AttributeModifier.Operation.values();
        opButton = addRenderableWidget(Button.builder(
                Component.literal("運算: " + TranslationHelper.operationName(ops[opIndex])),
                btn -> {
                    opIndex = (opIndex + 1) % ops.length;
                    btn.setMessage(Component.literal("運算: " + TranslationHelper.operationName(ops[opIndex])));
                }
        ).bounds(16, row2Y, halfW, 20).build());

        amountBox = new EditBox(this.font, 24 + halfW, row2Y, 100, 20, Component.literal("數值"));
        amountBox.setHint(Component.literal("數值 (如 10)"));
        amountBox.setValue("1.0");
        addRenderableWidget(amountBox);

        modifierIdBox = new EditBox(this.font, 24 + halfW + 106, row2Y, Math.max(80, halfW - 106), 20, Component.literal("ID"));
        modifierIdBox.setMaxLength(128);
        modifierIdBox.setHint(Component.literal("ID (留空自動產生)"));
        addRenderableWidget(modifierIdBox);

        int row3Y = row2Y + 24;
        addRenderableWidget(Button.builder(Component.literal("+ 新增修飾符"), btn -> addOrUpdate(false))
                .bounds(16, row3Y, 110, 20).build());
        addRenderableWidget(Button.builder(Component.literal("更新選取項"), btn -> addOrUpdate(true))
                .bounds(132, row3Y, 100, 20).build());

        addRenderableWidget(Button.builder(Component.literal("儲存並套用"), btn -> saveAndClose())
                .bounds(this.width - 216, this.height - 26, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("取消"), btn -> onClose())
                .bounds(this.width - 110, this.height - 26, 94, 20).build());
    }

    private void refreshList() {
        if (listWidget != null) {
            listWidget.reload();
        }
    }

    private void selectEntry(int idx) {
        if (idx < 0 || idx >= entries.size()) return;
        selectedIndex = idx;
        ItemAttributeModifiers.Entry entry = entries.get(idx);
        currentAttribute = entry.attribute();
        attrButton.setMessage(Component.literal("屬性: " + TranslationHelper.attributeName(currentAttribute)));

        EquipmentSlotGroup[] slots = EquipmentSlotGroup.values();
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == entry.slot()) {
                slotIndex = i;
                break;
            }
        }
        slotButton.setMessage(Component.literal("欄位: " + TranslationHelper.slotName(slots[slotIndex])));

        AttributeModifier.Operation[] ops = AttributeModifier.Operation.values();
        for (int i = 0; i < ops.length; i++) {
            if (ops[i] == entry.modifier().operation()) {
                opIndex = i;
                break;
            }
        }
        opButton.setMessage(Component.literal("運算: " + TranslationHelper.operationName(ops[opIndex])));
        amountBox.setValue(TranslationHelper.trimDouble(entry.modifier().amount()));
        modifierIdBox.setValue(entry.modifier().id().toString());
    }

    private void removeSelected() {
        if (selectedIndex >= 0 && selectedIndex < entries.size()) {
            entries.remove(selectedIndex);
            selectedIndex = -1;
            refreshList();
        }
    }

    private void addOrUpdate(boolean updateSelected) {
        if (currentAttribute == null) {
            statusMessage = "找不到可用屬性";
            return;
        }
        if (updateSelected && (selectedIndex < 0 || selectedIndex >= entries.size())) {
            statusMessage = "請先在上方清單選取一個修飾符";
            return;
        }
        double amount;
        try {
            amount = Double.parseDouble(amountBox.getValue().trim());
        } catch (NumberFormatException e) {
            statusMessage = "數值必須為有效數字";
            return;
        }

        String rawId = modifierIdBox.getValue().trim();
        Identifier modId;
        if (rawId.isEmpty()) {
            modId = Identifier.fromNamespaceAndPath("anbteditor", "custom_" + (entries.size() + 1) + "_" + (System.currentTimeMillis() % 10000));
        } else {
            modId = Identifier.tryParse(rawId.contains(":") ? rawId : "anbteditor:" + rawId);
            if (modId == null) {
                statusMessage = "無效的修飾符 ID: " + rawId;
                return;
            }
        }

        EquipmentSlotGroup slot = EquipmentSlotGroup.values()[slotIndex];
        AttributeModifier.Operation op = AttributeModifier.Operation.values()[opIndex];
        ItemAttributeModifiers.Entry newEntry = new ItemAttributeModifiers.Entry(
                currentAttribute,
                new AttributeModifier(modId, amount, op),
                slot
        );

        if (updateSelected) {
            entries.set(selectedIndex, newEntry);
            statusMessage = "";
        } else {
            entries.add(newEntry);
            selectedIndex = entries.size() - 1;
            statusMessage = "";
        }
        refreshList();
    }

    private ItemAttributeModifiers buildResult() {
        return new ItemAttributeModifiers(List.copyOf(entries));
    }

    private void saveAndClose() {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        var encoded = ItemAttributeModifiers.CODEC.encodeStart(ops, buildResult());
        if (encoded.isError()) {
            statusMessage = "序列化失敗: " + encoded.error().map(e -> e.message()).orElse("未知錯誤");
            return;
        }
        onSaved.accept(componentId, encoded.getOrThrow());
        onClose();
    }

    private void openRawSnbt() {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        String snbt = ItemAttributeModifiers.CODEC.encodeStart(ops, buildResult())
                .result()
                .map(SnbtUtils::toCompactSnbt)
                .orElse("{}");
        this.minecraft.setScreenAndShow(new ComponentEditScreen(parent, registries, false, componentId, snbt, onSaved));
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
        if (!statusMessage.isEmpty()) {
            graphics.text(this.font, statusMessage, 16, this.height - 20, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(parent);
        }
    }

    private final class ModifierListWidget extends ObjectSelectionList<ModifierListWidget.Row> {
        public ModifierListWidget(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        @Override
        public int getRowWidth() {
            return Math.max(240, this.width - 24);
        }

        public void reload() {
            clearEntries();
            for (int i = 0; i < entries.size(); i++) {
                addEntry(new Row(i, entries.get(i)));
            }
        }

        public final class Row extends ObjectSelectionList.Entry<Row> {
            private final int index;
            private final ItemAttributeModifiers.Entry entry;

            public Row(int index, ItemAttributeModifiers.Entry entry) {
                this.index = index;
                this.entry = entry;
            }

            @Override
            //? if >=26.4 {
            public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
            //?} else {
            /*public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
            *///?}
                Font font = Minecraft.getInstance().font;
                int x = getContentX();
                int y = getContentY();
                int w = getContentWidth();

                if (index == selectedIndex) {
                    graphics.fill(x, y, x + w, y + getContentHeight(), 0x553366AA);
                } else if (hovered) {
                    graphics.fill(x, y, x + w, y + getContentHeight(), 0x33FFFFFF);
                }

                String slotText = "[" + TranslationHelper.slotName(entry.slot()) + "] ";
                String attrText = TranslationHelper.attributeName(entry.attribute());
                String valText = " " + TranslationHelper.formatModifierAmount(entry.modifier().amount(), entry.modifier().operation());
                String opText = " (" + TranslationHelper.operationName(entry.modifier().operation()) + ")";

                int curX = x + 6;
                graphics.text(font, slotText, curX, y + 5, 0xFF55FFFF);
                curX += font.width(slotText);
                graphics.text(font, attrText, curX, y + 5, 0xFFFFFFFF);
                curX += font.width(attrText);
                graphics.text(font, valText, curX, y + 5, 0xFF55FF55);
                curX += font.width(valText);
                graphics.text(font, opText, curX, y + 5, 0xFFAAAAAA);
            }

            @Override
            public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
                setSelected(this);
                selectEntry(index);
                return true;
            }

            @Override
            public Component getNarration() {
                return Component.literal(TranslationHelper.attributeName(entry.attribute()));
            }
        }
    }

    /**
     * 搜尋並選取屬性的子視窗，全部以中文名稱顯示。
     */
    private final class AttributePickerScreen extends Screen {
        private EditBox searchBox;
        private PickerList pickerList;

        protected AttributePickerScreen() {
            super(Component.literal("選擇屬性 (Attribute)"));
        }

        @Override
        protected void init() {
            clearWidgets();
            searchBox = new EditBox(this.font, 24, 34, this.width - 48, 20, Component.literal("搜尋屬性"));
            searchBox.setHint(Component.literal("搜尋屬性中文名稱或 ID..."));
            searchBox.setResponder(q -> reloadPicker());
            addRenderableWidget(searchBox);

            pickerList = new PickerList(this.minecraft, this.width - 48, Math.max(60, this.height - 102), 62, 20);
            pickerList.setX(24);
            reloadPicker();
            addRenderableWidget(pickerList);

            addRenderableWidget(Button.builder(Component.literal("取消"), btn -> onClose())
                    .bounds(this.width / 2 - 50, this.height - 28, 100, 20).build());
        }

        private void reloadPicker() {
            if (pickerList == null) return;
            String q = searchBox != null ? searchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
            pickerList.clearAll();
            for (Holder.Reference<Attribute> h : allAttributes) {
                String zh = TranslationHelper.attributeName(h);
                String id = h.key().identifier().toString();
                if (q.isEmpty() || zh.toLowerCase(Locale.ROOT).contains(q) || id.toLowerCase(Locale.ROOT).contains(q)) {
                    pickerList.addItem(h);
                }
            }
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
        }

        @Override
        public void onClose() {
            if (this.minecraft != null) {
                this.minecraft.setScreenAndShow(AttributeModifiersEditScreen.this);
            }
        }

        private final class PickerList extends ObjectSelectionList<PickerList.Item> {
            public PickerList(Minecraft mc, int w, int h, int y, int itemH) {
                super(mc, w, h, y, itemH);
            }

            @Override
            public int getRowWidth() {
                return Math.max(200, this.width - 24);
            }

            public void clearAll() {
                clearEntries();
            }

            public void addItem(Holder.Reference<Attribute> h) {
                addEntry(new Item(h));
            }

            public final class Item extends ObjectSelectionList.Entry<Item> {
                private final Holder.Reference<Attribute> holder;

                public Item(Holder.Reference<Attribute> holder) {
                    this.holder = holder;
                }

                @Override
                //? if >=26.4 {
                public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
                //?} else {
                /*public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
                *///?}
                    Font font = Minecraft.getInstance().font;
                    int x = getContentX();
                    int y = getContentY();
                    int w = getContentWidth();
                    if (hovered) {
                        graphics.fill(x, y, x + w, y + getContentHeight(), 0x33FFFFFF);
                    }
                    String zh = TranslationHelper.attributeName(holder);
                    String id = " (" + holder.key().identifier() + ")";
                    graphics.text(font, zh, x + 6, y + 5, 0xFFFFFFFF);
                    graphics.text(font, id, x + 6 + font.width(zh), y + 5, 0xFF888888);
                }

                @Override
                public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
                    currentAttribute = holder;
                    onClose();
                    return true;
                }

                @Override
                public Component getNarration() {
                    return Component.literal(TranslationHelper.attributeName(holder));
                }
            }
        }
    }
}
