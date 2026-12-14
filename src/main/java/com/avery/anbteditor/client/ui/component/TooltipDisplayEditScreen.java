package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.RegistryExplorer;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * 提示框顯示設定編輯器（minecraft:tooltip_display）：
 * 支援隱藏整體提示框（hide_tooltip）與勾選隱藏特定組件（hidden_components）。
 */
public final class TooltipDisplayEditScreen extends Screen {

    private static final Identifier TOOLTIP_DISPLAY_ID = Identifier.withDefaultNamespace("tooltip_display");

    private static final List<String> COMMON_COMPONENT_PATHS = List.of(
            "enchantments",
            "stored_enchantments",
            "attribute_modifiers",
            "unbreakable",
            "can_break",
            "can_place_on",
            "dyed_color",
            "lore",
            "potion_contents",
            "trim",
            "fireworks",
            "firework_explosion",
            "written_book_content",
            "jukebox_playable",
            "instrument",
            "ominous_bottle_amplifier",
            "bundle_contents",
            "container",
            "charged_projectiles",
            "suspicious_stew_effects",
            "bees",
            "banner_patterns",
            "pot_decorations",
            "block_state",
            "map_id"
    );

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;

    private boolean hideTooltip = false;
    private final Set<Identifier> hiddenComponents = new LinkedHashSet<>();
    private final Set<Identifier> stackComponents = new LinkedHashSet<>();
    private final List<Identifier> allCandidates = new ArrayList<>();

    private EditBox filterBox;
    private ComponentCheckListWidget listWidget;

    public TooltipDisplayEditScreen(
            Screen parent,
            ItemStack workingStack,
            HolderLookup.Provider registries,
            Identifier componentId,
            Tag initialTag,
            BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("提示框顯示設定 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.initialTag = initialTag;
        this.onSaved = onSaved;

        if (initialTag instanceof CompoundTag ct) {
            this.hideTooltip = ct.getBooleanOr("hide_tooltip", false);
            ListTag hiddenList = ct.getListOrEmpty("hidden_components");
            for (Tag tag : hiddenList) {
                if (tag instanceof StringTag st) {
                    Identifier parsed = Identifier.tryParse(st.value());
                    if (parsed != null) {
                        hiddenComponents.add(parsed);
                    }
                }
            }
        }

        if (workingStack != null && !workingStack.isEmpty() && registries != null) {
            for (ComponentCodecBridge.ComponentEntry entry : ComponentCodecBridge.readComponents(workingStack, registries)) {
                if (!entry.id().equals(TOOLTIP_DISPLAY_ID)) {
                    stackComponents.add(entry.id());
                }
            }
        }

        Set<Identifier> ordered = new LinkedHashSet<>(stackComponents);
        ordered.addAll(hiddenComponents);
        for (String path : COMMON_COMPONENT_PATHS) {
            Identifier id = Identifier.withDefaultNamespace(path);
            if (RegistryExplorer.findComponentType(id).isPresent()) {
                ordered.add(id);
            }
        }
        allCandidates.addAll(ordered);
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = 16;
        int topY = 32;

        // 整體隱藏開關
        addRenderableWidget(Button.builder(
                Component.literal(hideTooltipLabel()),
                btn -> {
                    hideTooltip = !hideTooltip;
                    btn.setMessage(Component.literal(hideTooltipLabel()));
                }
        ).bounds(left, topY, 152, 20).build());

        // 搜尋過濾欄
        int filterX = left + 158;
        int filterW = Math.max(80, this.width - filterX - 96);
        filterBox = new EditBox(this.font, filterX, topY, filterW, 20, Component.literal("搜尋組件"));
        filterBox.setHint(Component.literal("搜尋組件名稱或 ID..."));
        filterBox.setResponder(q -> refreshList());
        addRenderableWidget(filterBox);

        // 清除勾選按鈕
        addRenderableWidget(Button.builder(Component.literal("清除勾選"), btn -> {
            hiddenComponents.clear();
            refreshList();
        }).bounds(this.width - 90, topY, 74, 20).build());

        int listTop = topY + 28;
        int listBottom = this.height - 36;
        int listHeight = Math.max(60, listBottom - listTop);
        listWidget = new ComponentCheckListWidget(this.minecraft, this.width - 32, listHeight, listTop, 20);
        listWidget.setX(left);
        refreshList();
        addRenderableWidget(listWidget);

        int centerX = this.width / 2;
        int bottomY = this.height - 28;
        addRenderableWidget(Button.builder(Component.literal("儲存並套用"), btn -> saveAndClose())
                .bounds(centerX - 150, bottomY, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("取消"), btn -> onClose())
                .bounds(centerX - 42, bottomY, 80, 20).build());
        addRenderableWidget(Button.builder(Component.literal("進階 SNBT"), btn -> openRawSnbt())
                .bounds(centerX + 46, bottomY, 100, 20).build());
    }

    private String hideTooltipLabel() {
        return "隱藏全部提示: " + (hideTooltip ? "§a開啟" : "§7關閉");
    }

    private void refreshList() {
        if (listWidget == null) {
            return;
        }
        String q = filterBox != null ? filterBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
        listWidget.clearAll();

        for (Identifier id : allCandidates) {
            String displayName = TranslationHelper.componentDisplayName(id);
            if (q.isEmpty()
                    || id.toString().toLowerCase(Locale.ROOT).contains(q)
                    || displayName.toLowerCase(Locale.ROOT).contains(q)) {
                listWidget.addRow(id);
            }
        }
    }

    private CompoundTag buildResultTag() {
        CompoundTag result = new CompoundTag();
        result.putBoolean("hide_tooltip", hideTooltip);
        ListTag hiddenList = new ListTag();
        for (Identifier id : hiddenComponents) {
            hiddenList.add(StringTag.valueOf(id.toString()));
        }
        result.put("hidden_components", hiddenList);
        return result;
    }

    private void saveAndClose() {
        onSaved.accept(componentId, buildResultTag());
        onClose();
    }

    private void openRawSnbt() {
        String snbt = initialTag != null
                ? SnbtUtils.toCompactSnbt(initialTag)
                : SnbtUtils.toCompactSnbt(buildResultTag());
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
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(parent);
        }
    }

    private final class ComponentCheckListWidget extends ObjectSelectionList<ComponentCheckListWidget.Entry> {

        public ComponentCheckListWidget(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        @Override
        public int getRowWidth() {
            return Math.max(240, this.width - 24);
        }

        public void clearAll() {
            clearEntries();
        }

        public void addRow(Identifier id) {
            addEntry(new Entry(id));
        }

        public final class Entry extends ObjectSelectionList.Entry<Entry> {

            private final Identifier id;

            public Entry(Identifier id) {
                this.id = id;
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

                boolean checked = hiddenComponents.contains(id);
                if (checked) {
                    graphics.fill(x, y, x + w, y + getContentHeight(), 0x44335588);
                } else if (hovered) {
                    graphics.fill(x, y, x + w, y + getContentHeight(), 0x33FFFFFF);
                }

                String box = checked ? "[✓] " : "[ ] ";
                int boxColor = checked ? 0xFF55FF55 : 0xFF888888;
                graphics.text(font, box, x + 6, y + 5, boxColor);

                String label = TranslationHelper.componentDisplayName(id);
                int labelColor = checked ? 0xFFFFFFFF : 0xFFCCCCCC;
                graphics.text(font, label, x + 6 + font.width(box), y + 5, labelColor);

                if (stackComponents.contains(id)) {
                    String badge = "[物品已有]";
                    graphics.text(font, badge, x + w - font.width(badge) - 8, y + 5, 0xFF55FFFF);
                }
            }

            @Override
            public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
                if (hiddenComponents.contains(id)) {
                    hiddenComponents.remove(id);
                } else {
                    hiddenComponents.add(id);
                }
                setSelected(this);
                return true;
            }

            @Override
            public Component getNarration() {
                return Component.literal(TranslationHelper.componentDisplayName(id));
            }
        }
    }
}
