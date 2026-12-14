package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.ComponentCodecBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * 物品組件友善檢視清單，顯示目前 ItemStack 的所有 Data Components（含中文名稱與摘要）。
 */
public final class ComponentListWidget extends ObjectSelectionList<ComponentListWidget.Entry> {

    private final Consumer<ComponentCodecBridge.ComponentEntry> onEditRequested;
    private HolderLookup.Provider registries;
    private long lastClickTime;
    private ComponentCodecBridge.ComponentEntry lastClicked;

    public ComponentListWidget(
            Minecraft minecraft,
            int width,
            int height,
            int y,
            int itemHeight,
            Consumer<ComponentCodecBridge.ComponentEntry> onEditRequested
    ) {
        super(minecraft, width, height, y, itemHeight);
        this.onEditRequested = onEditRequested;
    }

    @Override
    public int getRowWidth() {
        return Math.max(240, this.width - 24);
    }

    public void setComponents(
            List<ComponentCodecBridge.ComponentEntry> entries,
            HolderLookup.Provider registries,
            String filter
    ) {
        this.registries = registries;
        String q = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
        clearEntries();
        for (ComponentCodecBridge.ComponentEntry entry : entries) {
            String idStr = entry.id().toString().toLowerCase(Locale.ROOT);
            String zhStr = TranslationHelper.componentDisplayName(entry.id()).toLowerCase(Locale.ROOT);
            if (q.isEmpty() || idStr.contains(q) || zhStr.contains(q)) {
                addEntry(new Entry(entry));
            }
        }
    }

    public ComponentCodecBridge.ComponentEntry getSelectedEntry() {
        Entry e = getSelected();
        return e != null ? e.entry() : null;
    }

    public final class Entry extends ObjectSelectionList.Entry<Entry> {

        private final ComponentCodecBridge.ComponentEntry entry;

        public Entry(ComponentCodecBridge.ComponentEntry entry) {
            this.entry = entry;
        }

        public ComponentCodecBridge.ComponentEntry entry() {
            return entry;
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

            String label = TranslationHelper.componentDisplayName(entry.id());
            String badge = entry.isPrototypeDefault() ? "[預設] " : "[自訂] ";
            int badgeColor = entry.isPrototypeDefault() ? 0xFF888888 : 0xFF55FF55;

            int curX = x + 6;
            graphics.text(font, badge, curX, y + 4, badgeColor);
            curX += font.width(badge);

            graphics.text(font, label, curX, y + 4, 0xFF55FFFF);
            curX += font.width(label);

            String sep = " = ";
            graphics.text(font, sep, curX, y + 4, 0xFFCCCCCC);
            curX += font.width(sep);

            int maxW = Math.max(40, (x + w) - curX - 6);
            String val = registries != null
                    ? TranslationHelper.summarizeComponent(entry, registries)
                    : entry.serializedValue().toString();
            graphics.text(font, font.plainSubstrByWidth(val, maxW), curX, y + 4, 0xFFE0E0E0);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            setSelected(this);
            long now = System.currentTimeMillis();
            if (doubleClick || (lastClicked == entry && now - lastClickTime < 350L)) {
                onEditRequested.accept(entry);
            }
            lastClickTime = now;
            lastClicked = entry;
            return true;
        }

        @Override
        public Component getNarration() {
            return Component.literal(TranslationHelper.componentDisplayName(entry.id()));
        }
    }
}
