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
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * 文字與說明編輯器：支援 custom_name / item_name（單行）與 lore（多行），支援 & 色碼快速插入與即時預覽。
 */
public final class TextComponentEditScreen extends Screen {

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final boolean loreMode;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final List<String> lines = new ArrayList<>();

    private EditBox textBox;
    private LoreListWidget loreList;
    private int selectedLine = 0;
    private String statusMessage = "";

    public TextComponentEditScreen(
            Screen parent,
            HolderLookup.Provider registries,
            Identifier componentId,
            Component initialText,
            ItemLore initialLore,
            BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("文字編輯器 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.loreMode = initialLore != null;
        this.onSaved = onSaved;

        if (loreMode) {
            for (Component line : initialLore.lines()) {
                lines.add(toAmpersandText(line));
            }
            if (lines.isEmpty()) {
                lines.add("");
            }
        } else {
            lines.add(initialText != null ? toAmpersandText(initialText) : "");
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = 20;
        int boxW = this.width - 40;
        int y = 32;

        if (loreMode) {
            int listH = Math.max(60, this.height - 154);
            loreList = new LoreListWidget(this.minecraft, boxW, listH, y, 18);
            loreList.setX(left);
            loreList.reload();
            addRenderableWidget(loreList);
            y += listH + 6;

            addRenderableWidget(Button.builder(Component.literal("+ 新增行"), btn -> {
                lines.add("");
                selectedLine = lines.size() - 1;
                textBox.setValue("");
                loreList.reload();
            }).bounds(left, y, 70, 20).build());

            addRenderableWidget(Button.builder(Component.literal("刪除行"), btn -> {
                if (!lines.isEmpty() && selectedLine >= 0 && selectedLine < lines.size()) {
                    lines.remove(selectedLine);
                    if (lines.isEmpty()) lines.add("");
                    selectedLine = Math.min(selectedLine, lines.size() - 1);
                    textBox.setValue(lines.get(selectedLine));
                    loreList.reload();
                }
            }).bounds(left + 74, y, 66, 20).build());

            addRenderableWidget(Button.builder(Component.literal("上移"), btn -> moveLine(-1))
                    .bounds(left + 144, y, 48, 20).build());
            addRenderableWidget(Button.builder(Component.literal("下移"), btn -> moveLine(1))
                    .bounds(left + 196, y, 48, 20).build());
            y += 26;
        }

        textBox = new EditBox(this.font, left, y, boxW, 20, Component.literal("文字內容"));
        textBox.setMaxLength(1024);
        textBox.setValue(selectedLine >= 0 && selectedLine < lines.size() ? lines.get(selectedLine) : "");
        textBox.setHint(Component.literal("輸入文字（支援 & 色碼，例如 &6&l神劍）"));
        textBox.setResponder(val -> {
            if (selectedLine >= 0 && selectedLine < lines.size()) {
                lines.set(selectedLine, val);
                if (loreList != null) loreList.reload();
            }
        });
        addRenderableWidget(textBox);
        y += 26;

        // 快速色碼按鈕
        String[][] codes = {
                {"&6金", "&6"}, {"&c紅", "&c"}, {"&a綠", "&a"}, {"&b青", "&b"},
                {"&d粉", "&d"}, {"&f白", "&f"}, {"&l粗體", "&l"}, {"&o斜體", "&o"}, {"&r重置", "&r"}
        };
        int cx = left;
        for (String[] pair : codes) {
            if (cx + 42 > this.width - 20) break;
            addRenderableWidget(Button.builder(Component.literal(pair[0]), btn -> insertCode(pair[1]))
                    .bounds(cx, y, 40, 18).build());
            cx += 44;
        }

        addRenderableWidget(Button.builder(Component.literal("進階 SNBT"), btn -> openRawSnbt())
                .bounds(left, this.height - 26, 86, 20).build());
        addRenderableWidget(Button.builder(Component.literal("儲存並套用"), btn -> saveAndClose())
                .bounds(this.width - 216, this.height - 26, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("取消"), btn -> onClose())
                .bounds(this.width - 110, this.height - 26, 94, 20).build());
    }

    private void moveLine(int delta) {
        int target = selectedLine + delta;
        if (selectedLine < 0 || selectedLine >= lines.size() || target < 0 || target >= lines.size()) {
            return;
        }
        String tmp = lines.get(selectedLine);
        lines.set(selectedLine, lines.get(target));
        lines.set(target, tmp);
        selectedLine = target;
        loreList.reload();
    }

    private void insertCode(String code) {
        if (textBox != null) {
            textBox.insertText(code);
        }
    }

    private static String toAmpersandText(Component comp) {
        return comp.getString().replace('§', '&');
    }

    private static Component fromAmpersandText(String raw) {
        return Component.literal(raw.replace('&', '§'));
    }

    private void saveAndClose() {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        if (loreMode) {
            List<Component> compLines = lines.stream()
                    .filter(s -> !s.isEmpty() || lines.size() == 1)
                    .map(TextComponentEditScreen::fromAmpersandText)
                    .toList();
            var encoded = ItemLore.CODEC.encodeStart(ops, new ItemLore(compLines));
            if (encoded.isError()) {
                statusMessage = "序列化失敗";
                return;
            }
            onSaved.accept(componentId, encoded.getOrThrow());
        } else {
            Component comp = fromAmpersandText(lines.isEmpty() ? "" : lines.get(0));
            var encoded = ComponentSerialization.CODEC.encodeStart(ops, comp);
            if (encoded.isError()) {
                statusMessage = "序列化失敗";
                return;
            }
            onSaved.accept(componentId, encoded.getOrThrow());
        }
        onClose();
    }

    private void openRawSnbt() {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        String snbt;
        if (loreMode) {
            List<Component> compLines = lines.stream().map(TextComponentEditScreen::fromAmpersandText).toList();
            snbt = ItemLore.CODEC.encodeStart(ops, new ItemLore(compLines)).result().map(SnbtUtils::toCompactSnbt).orElse("[]");
        } else {
            Component comp = fromAmpersandText(lines.isEmpty() ? "" : lines.get(0));
            snbt = ComponentSerialization.CODEC.encodeStart(ops, comp).result().map(SnbtUtils::toCompactSnbt).orElse("\"\"");
        }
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
        graphics.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
        if (textBox != null) {
            Component preview = fromAmpersandText(textBox.getValue());
            int previewY = this.height - 48;
            graphics.text(this.font, "預覽: ", 20, previewY, 0xFFAAAAAA);
            graphics.text(this.font, preview, 54, previewY, 0xFFFFFFFF);
        }
        if (!statusMessage.isEmpty()) {
            graphics.text(this.font, statusMessage, 114, this.height - 20, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(parent);
        }
    }

    private final class LoreListWidget extends ObjectSelectionList<LoreListWidget.Row> {
        public LoreListWidget(Minecraft mc, int w, int h, int y, int itemH) {
            super(mc, w, h, y, itemH);
        }

        @Override
        public int getRowWidth() {
            return Math.max(200, this.width - 24);
        }

        public void reload() {
            clearEntries();
            for (int i = 0; i < lines.size(); i++) {
                addEntry(new Row(i, lines.get(i)));
            }
        }

        public final class Row extends ObjectSelectionList.Entry<Row> {
            private final int idx;
            private final String raw;

            public Row(int idx, String raw) {
                this.idx = idx;
                this.raw = raw;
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
                if (idx == selectedLine) {
                    graphics.fill(x, y, x + w, y + getContentHeight(), 0x553366AA);
                } else if (hovered) {
                    graphics.fill(x, y, x + w, y + getContentHeight(), 0x33FFFFFF);
                }
                graphics.text(font, (idx + 1) + ". ", x + 6, y + 4, 0xFF888888);
                graphics.text(font, fromAmpersandText(raw), x + 28, y + 4, 0xFFFFFFFF);
            }

            @Override
            public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
                selectedLine = idx;
                setSelected(this);
                if (textBox != null) {
                    textBox.setValue(lines.get(idx));
                }
                return true;
            }

            @Override
            public Component getNarration() {
                return Component.literal(raw);
            }
        }
    }
}
