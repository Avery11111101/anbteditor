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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 附魔視覺化編輯器：動態讀取註冊表中的所有附魔並以中文翻譯顯示，支援搜尋與任意等級設定。
 */
public final class EnchantmentEditScreen extends Screen {

    private enum FilterCategory {
        ALL("全部"),
        SUPPORTED("物品專用"),
        GENERIC("通用附魔"),
        OTHER("其他附魔");

        final String label;
        FilterCategory(String label) { this.label = label; }
    }

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final ItemStack targetStack;
    private boolean hideTooltip;
    private final Consumer<Boolean> onHideTooltipChanged;
    private FilterCategory filterCategory = FilterCategory.ALL;
    private final List<Holder.Reference<Enchantment>> allEnchantments = new ArrayList<>();
    private final Map<Identifier, Integer> levels = new LinkedHashMap<>();

    private EditBox searchBox;
    private EditBox levelBox;
    private EnchantmentListWidget listWidget;
    private Holder.Reference<Enchantment> selectedEnchantment;
    private String statusMessage = "";

    public EnchantmentEditScreen(
            Screen parent,
            HolderLookup.Provider registries,
            Identifier componentId,
            ItemEnchantments initial,
            BiConsumer<Identifier, Tag> onSaved
    ) {
        this(parent, registries, componentId, initial, ItemStack.EMPTY, false, null, onSaved);
    }

    public EnchantmentEditScreen(
            Screen parent,
            HolderLookup.Provider registries,
            Identifier componentId,
            ItemEnchantments initial,
            ItemStack targetStack,
            boolean hideTooltip,
            Consumer<Boolean> onHideTooltipChanged,
            BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("附魔編輯器 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.targetStack = targetStack == null ? ItemStack.EMPTY : targetStack;
        this.hideTooltip = hideTooltip;
        this.onHideTooltipChanged = onHideTooltipChanged;
        this.onSaved = onSaved;

        registries.lookup(Registries.ENCHANTMENT).ifPresent(lookup ->
                lookup.listElements().forEach(allEnchantments::add)
        );
        allEnchantments.sort(Comparator.comparing(h -> TranslationHelper.enchantmentName(h)));

        if (initial != null) {
            for (var entry : initial.entrySet()) {
                entry.getKey().unwrapKey().ifPresent(k -> levels.put(k.identifier(), entry.getIntValue()));
            }
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int topY = 34;
        int listBottom = this.height - 62;
        int listHeight = Math.max(60, listBottom - (topY + 26));

        searchBox = new EditBox(this.font, 16, topY, Math.min(170, this.width - 360), 20, Component.literal("搜尋附魔"));
        searchBox.setHint(Component.literal("搜尋附魔中文名稱或 ID..."));
        searchBox.setResponder(q -> refreshList());
        addRenderableWidget(searchBox);

        int bx = 16 + searchBox.getWidth() + 4;
        addRenderableWidget(Button.builder(Component.literal("分類: " + filterCategory.label), btn -> {
            FilterCategory[] vals = FilterCategory.values();
            filterCategory = vals[(filterCategory.ordinal() + 1) % vals.length];
            btn.setMessage(Component.literal("分類: " + filterCategory.label));
            refreshList();
        }).bounds(bx, topY, 92, 20).build());
        bx += 96;

        if (onHideTooltipChanged != null) {
            addRenderableWidget(Button.builder(Component.literal("隱藏文字: " + (hideTooltip ? "§a開" : "§7關")), btn -> {
                hideTooltip = !hideTooltip;
                btn.setMessage(Component.literal("隱藏文字: " + (hideTooltip ? "§a開" : "§7關")));
            }).bounds(bx, topY, 84, 20).build());
        }

        addRenderableWidget(Button.builder(Component.literal("清除全部"), btn -> {
            levels.clear();
            if (levelBox != null) levelBox.setValue("0");
            refreshList();
            statusMessage = "已清除所有附魔";
        }).bounds(this.width - 190, topY, 82, 20).build());

        addRenderableWidget(Button.builder(Component.literal("進階 SNBT"), btn -> openRawSnbt())
                .bounds(this.width - 102, topY, 86, 20).build());

        listWidget = new EnchantmentListWidget(this.minecraft, this.width - 32, listHeight, topY + 26, 20);
        listWidget.setX(16);
        refreshList();
        addRenderableWidget(listWidget);

        int ctrlY = this.height - 54;
        int x = 16;
        addRenderableWidget(Button.builder(Component.literal("-"), btn -> adjustSelectedLevel(-1))
                .bounds(x, ctrlY, 24, 20).build());
        x += 28;

        levelBox = new EditBox(this.font, x, ctrlY, 56, 20, Component.literal("等級"));
        levelBox.setHint(Component.literal("等級"));
        levelBox.setValue(selectedEnchantment != null ? String.valueOf(getLevel(selectedEnchantment)) : "0");
        addRenderableWidget(levelBox);
        x += 60;

        addRenderableWidget(Button.builder(Component.literal("+"), btn -> adjustSelectedLevel(1))
                .bounds(x, ctrlY, 24, 20).build());
        x += 28;

        addRenderableWidget(Button.builder(Component.literal("套用等級"), btn -> applyTypedLevel())
                .bounds(x, ctrlY, 72, 20).build());

        addRenderableWidget(Button.builder(Component.literal("儲存並套用"), btn -> saveAndClose())
                .bounds(this.width - 216, this.height - 26, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("取消"), btn -> onClose())
                .bounds(this.width - 110, this.height - 26, 94, 20).build());
    }

    private void refreshList() {
        if (listWidget == null) return;
        String q = searchBox != null ? searchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
        listWidget.clearAll();

        List<Holder.Reference<Enchantment>> sorted = new ArrayList<>(allEnchantments);
        sorted.sort((a, b) -> {
            boolean activeA = getLevel(a) > 0;
            boolean activeB = getLevel(b) > 0;
            if (activeA != activeB) return activeA ? -1 : 1;
            return TranslationHelper.enchantmentName(a).compareTo(TranslationHelper.enchantmentName(b));
        });

        for (Holder.Reference<Enchantment> holder : sorted) {
            if (!matchesCategory(holder)) continue;
            String zhName = TranslationHelper.enchantmentName(holder);
            String idStr = holder.key().identifier().toString();
            if (q.isEmpty()
                    || zhName.toLowerCase(Locale.ROOT).contains(q)
                    || idStr.toLowerCase(Locale.ROOT).contains(q)) {
                listWidget.addRow(holder);
            }
        }
    }

    private boolean matchesCategory(Holder.Reference<Enchantment> holder) {
        if (filterCategory == FilterCategory.ALL) return true;
        String path = holder.key().identifier().getPath();
        boolean isGeneric = path.equals("unbreaking") || path.equals("mending")
                || path.equals("vanishing_curse") || path.equals("binding_curse");
        if (filterCategory == FilterCategory.GENERIC) return isGeneric;
        if (targetStack.isEmpty()) {
            return filterCategory == FilterCategory.OTHER && !isGeneric;
        }
        boolean supported = holder.value().canEnchant(targetStack);
        if (filterCategory == FilterCategory.SUPPORTED) return supported && !isGeneric;
        return !supported && !isGeneric;
    }

    private int getLevel(Holder.Reference<Enchantment> holder) {
        return levels.getOrDefault(holder.key().identifier(), 0);
    }

    private void setLevel(Holder.Reference<Enchantment> holder, int level) {
        Identifier id = holder.key().identifier();
        if (level <= 0) {
            levels.remove(id);
        } else {
            levels.put(id, Math.min(255, level));
        }
    }

    private void selectRow(Holder.Reference<Enchantment> holder, boolean increment) {
        this.selectedEnchantment = holder;
        if (increment) {
            int next = Math.min(255, getLevel(holder) + 1);
            setLevel(holder, next);
            refreshList();
        }
        if (levelBox != null) {
            levelBox.setValue(String.valueOf(getLevel(holder)));
        }
    }

    private void adjustSelectedLevel(int delta) {
        if (selectedEnchantment == null) {
            statusMessage = "請先從清單選擇一個附魔";
            return;
        }
        int next = Math.max(0, Math.min(255, getLevel(selectedEnchantment) + delta));
        setLevel(selectedEnchantment, next);
        levelBox.setValue(String.valueOf(next));
        refreshList();
    }

    private void applyTypedLevel() {
        if (selectedEnchantment == null) {
            statusMessage = "請先從清單選擇一個附魔";
            return;
        }
        try {
            int val = Integer.parseInt(levelBox.getValue().trim());
            setLevel(selectedEnchantment, Math.max(0, Math.min(255, val)));
            refreshList();
            statusMessage = "";
        } catch (NumberFormatException e) {
            statusMessage = "等級必須為整數 (0 ~ 255)";
        }
    }

    private ItemEnchantments buildResult() {
        ItemEnchantments.Mutable mutable = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        for (Holder.Reference<Enchantment> holder : allEnchantments) {
            int lvl = getLevel(holder);
            if (lvl > 0) {
                mutable.set(holder, lvl);
            }
        }
        return mutable.toImmutable();
    }

    private void saveAndClose() {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        var encoded = ItemEnchantments.CODEC.encodeStart(ops, buildResult());
        if (encoded.isError()) {
            statusMessage = "序列化失敗: " + encoded.error().map(e -> e.message()).orElse("未知錯誤");
            return;
        }
        if (onHideTooltipChanged != null) {
            onHideTooltipChanged.accept(hideTooltip);
        }
        onSaved.accept(componentId, encoded.getOrThrow());
        onClose();
    }

    private void openRawSnbt() {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        String snbt = ItemEnchantments.CODEC.encodeStart(ops, buildResult())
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
        graphics.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
        if (selectedEnchantment != null) {
            String sel = "已選取: " + TranslationHelper.enchantmentName(selectedEnchantment)
                    + " (" + selectedEnchantment.key().identifier() + ")";
            graphics.text(this.font, sel, 224, this.height - 48, 0xFF55FFFF);
        }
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

    private final class EnchantmentListWidget extends ObjectSelectionList<EnchantmentListWidget.Entry> {

        private long lastClickTime;
        private Holder.Reference<Enchantment> lastClicked;

        public EnchantmentListWidget(Minecraft minecraft, int width, int height, int y, int itemHeight) {
            super(minecraft, width, height, y, itemHeight);
        }

        @Override
        public int getRowWidth() {
            return Math.max(240, this.width - 24);
        }

        public void clearAll() {
            clearEntries();
        }

        public void addRow(Holder.Reference<Enchantment> holder) {
            addEntry(new Entry(holder));
        }

        public final class Entry extends ObjectSelectionList.Entry<Entry> {
            private final Holder.Reference<Enchantment> holder;

            public Entry(Holder.Reference<Enchantment> holder) {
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

                boolean isSelected = selectedEnchantment != null
                        && selectedEnchantment.key().equals(holder.key());
                if (isSelected) {
                    graphics.fill(x, y, x + w, y + getContentHeight(), 0x553366AA);
                } else if (hovered) {
                    graphics.fill(x, y, x + w, y + getContentHeight(), 0x33FFFFFF);
                }

                int lvl = getLevel(holder);
                String zhName = TranslationHelper.enchantmentName(holder);
                String idStr = " (" + holder.key().identifier() + ")";

                graphics.text(font, zhName, x + 6, y + 5, lvl > 0 ? 0xFF55FF55 : 0xFFE0E0E0);
                graphics.text(font, idStr, x + 6 + font.width(zhName), y + 5, 0xFF888888);

                String lvlText = lvl > 0 ? "Lv. " + lvl : "未附魔";
                int lvlColor = lvl > 0 ? 0xFFFFFF55 : 0xFF666666;
                graphics.text(font, lvlText, x + w - font.width(lvlText) - 8, y + 5, lvlColor);
            }

            @Override
            public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
                setSelected(this);
                long now = System.currentTimeMillis();
                boolean isDouble = doubleClick || (lastClicked == holder && now - lastClickTime < 350L);
                selectRow(holder, isDouble);
                lastClickTime = now;
                lastClicked = holder;
                return true;
            }

            @Override
            public Component getNarration() {
                return Component.literal(TranslationHelper.enchantmentName(holder));
            }
        }
    }
}
