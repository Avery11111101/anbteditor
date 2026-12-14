package com.avery.anbteditor.client.ui.tree;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * 通用 NBT 樹狀清單元件，支援縮排顯示、展開收合與雙擊編輯。
 */
public final class NbtTreeListWidget extends ObjectSelectionList<NbtTreeListWidget.Entry> {

    private final Consumer<NbtTreeNode> onEditRequested;
    private long lastClickTime;
    private NbtTreeNode lastClickedNode;

    public NbtTreeListWidget(
            Minecraft minecraft,
            int width,
            int height,
            int y,
            int itemHeight,
            Consumer<NbtTreeNode> onEditRequested
    ) {
        super(minecraft, width, height, y, itemHeight);
        this.onEditRequested = onEditRequested;
    }

    @Override
    public int getRowWidth() {
        return Math.max(220, this.width - 24);
    }

    public void loadFromRoot(NbtTreeNode root) {
        NbtTreeNode previouslySelected = getSelected() != null ? getSelected().node() : null;
        clearEntries();
        for (NbtTreeNode node : root.flattenVisible()) {
            Entry entry = new Entry(node);
            addEntry(entry);
            if (node == previouslySelected) {
                setSelected(entry);
            }
        }
    }

    public NbtTreeNode getSelectedNode() {
        Entry selected = getSelected();
        return selected != null ? selected.node() : null;
    }

    public final class Entry extends ObjectSelectionList.Entry<Entry> {

        private final NbtTreeNode node;

        public Entry(NbtTreeNode node) {
            this.node = node;
        }

        public NbtTreeNode node() {
            return node;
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

            if (getSelected() == this) {
                graphics.fill(x, y, x + w, y + getContentHeight(), 0x553366AA);
            } else if (hovered) {
                graphics.fill(x, y, x + w, y + getContentHeight(), 0x33FFFFFF);
            }

            int indentX = x + 4 + node.depth() * 12;
            String prefix = node.isContainer() ? (node.isExpanded() ? "[-] " : "[+] ") : "    ";
            String badge = "[" + node.typeBadge() + "] ";
            String keyText = node.displayKey();
            String preview = node.valuePreview();

            int curX = indentX;
            graphics.text(font, prefix, curX, y + 4, 0xFFAAAAAA);
            curX += font.width(prefix);

            graphics.text(font, badge, curX, y + 4, 0xFF55FFFF);
            curX += font.width(badge);

            graphics.text(font, keyText, curX, y + 4, 0xFFFFFF55);
            curX += font.width(keyText);

            String sep = ": ";
            graphics.text(font, sep, curX, y + 4, 0xFFCCCCCC);
            curX += font.width(sep);

            int maxPreviewWidth = Math.max(40, (x + w) - curX - 6);
            String clipped = font.plainSubstrByWidth(preview, maxPreviewWidth);
            graphics.text(font, clipped, curX, y + 4, 0xFFE0E0E0);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            setSelected(this);
            int indentX = getContentX() + 4 + node.depth() * 12;
            if (node.isContainer() && event.x() >= indentX && event.x() <= indentX + 20) {
                node.toggleExpanded();
                NbtTreeNode root = node;
                while (root.parent() != null) {
                    root = root.parent();
                }
                loadFromRoot(root);
                return true;
            }
            long now = System.currentTimeMillis();
            if (doubleClick || (lastClickedNode == node && now - lastClickTime < 350L)) {
                onEditRequested.accept(node);
            }
            lastClickTime = now;
            lastClickedNode = node;
            return true;
        }

        @Override
        public Component getNarration() {
            return Component.literal(node.displayKey() + ": " + node.valuePreview());
        }
    }
}
