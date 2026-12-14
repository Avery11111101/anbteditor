package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.core.ComponentCodecBridge;
import com.mojang.serialization.DataResult;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.DamageResistant;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * 物品基礎屬性與外觀設定整合編輯器。
 * 包含：名稱（含顏色/樣式）、數量、無法破壞、最大堆疊、修復花費、防火、稀有度、CustomModelData、附魔光效覆寫。
 */
public final class ItemBasicPropertiesScreen extends Screen {

    private static final Rarity[] RARITIES = {Rarity.COMMON, Rarity.UNCOMMON, Rarity.RARE, Rarity.EPIC};
    private static final String[] RARITY_LABELS = {"普通 (Common)", "罕見 (Uncommon)", "稀有 (Rare)", "史詩 (Epic)"};
    private static final ChatFormatting[] COLORS = {
            ChatFormatting.WHITE, ChatFormatting.GRAY, ChatFormatting.DARK_GRAY, ChatFormatting.BLACK,
            ChatFormatting.RED, ChatFormatting.DARK_RED, ChatFormatting.GOLD, ChatFormatting.YELLOW,
            ChatFormatting.GREEN, ChatFormatting.DARK_GREEN, ChatFormatting.AQUA, ChatFormatting.DARK_AQUA,
            ChatFormatting.BLUE, ChatFormatting.DARK_BLUE, ChatFormatting.LIGHT_PURPLE, ChatFormatting.DARK_PURPLE
    };

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final ItemStack workingCopy;
    private final Consumer<ItemStack> onApplied;

    private EditBox nameBox;
    private EditBox countBox;
    private EditBox maxStackBox;
    private EditBox repairCostBox;
    private EditBox customModelDataBox;

    private boolean unbreakable;
    private boolean fireResistant;
    private int rarityIndex;
    private Boolean glintOverride; // null = 預設, true = 強制開啟, false = 強制關閉

    private int selectedColorIdx = 0;
    private boolean bold;
    private boolean italic;
    private boolean underlined;
    private boolean strikethrough;
    private String statusMessage = "";

    public ItemBasicPropertiesScreen(
            Screen parent,
            HolderLookup.Provider registries,
            ItemStack sourceStack,
            Consumer<ItemStack> onApplied
    ) {
        super(Component.literal("基礎屬性與外觀設定"));
        this.parent = parent;
        this.registries = registries;
        this.workingCopy = sourceStack.copy();
        this.onApplied = onApplied;

        this.unbreakable = workingCopy.has(DataComponents.UNBREAKABLE);
        DamageResistant dr = workingCopy.get(DataComponents.DAMAGE_RESISTANT);
        this.fireResistant = dr != null && dr.types().equals(DamageTypeTags.IS_FIRE);
        Rarity currentRarity = workingCopy.getOrDefault(DataComponents.RARITY, Rarity.COMMON);
        this.rarityIndex = 0;
        for (int i = 0; i < RARITIES.length; i++) {
            if (RARITIES[i] == currentRarity) {
                this.rarityIndex = i;
                break;
            }
        }
        this.glintOverride = workingCopy.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);

        Component customName = workingCopy.get(DataComponents.CUSTOM_NAME);
        if (customName != null) {
            Style style = customName.getStyle();
            this.bold = style.isBold();
            this.italic = style.isItalic();
            this.underlined = style.isUnderlined();
            this.strikethrough = style.isStrikethrough();
            if (style.getColor() != null) {
                for (int i = 0; i < COLORS.length; i++) {
                    TextColor tc = TextColor.fromLegacyFormat(COLORS[i]);
                    if (tc != null && tc.equals(style.getColor())) {
                        selectedColorIdx = i;
                        break;
                    }
                }
            }
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int leftX = 16;
        int colW = Math.min(240, (this.width - 48) / 2);
        int rightX = leftX + colW + 16;
        int y = 34;

        // 左欄：基礎屬性
        Component currentName = workingCopy.get(DataComponents.CUSTOM_NAME);
        nameBox = new EditBox(this.font, leftX, y + 12, colW, 18, Component.literal("物品名稱"));
        nameBox.setMaxLength(256);
        nameBox.setValue(currentName != null ? currentName.getString() : "");
        nameBox.setHint(Component.literal("留空則使用預設名稱"));
        addRenderableWidget(nameBox);

        // 顏色與樣式快捷列
        int styleY = y + 34;
        addRenderableWidget(Button.builder(
                Component.literal("顏色: " + COLORS[selectedColorIdx].name()).withStyle(COLORS[selectedColorIdx]),
                btn -> {
                    selectedColorIdx = (selectedColorIdx + 1) % COLORS.length;
                    init();
                }
        ).bounds(leftX, styleY, 108, 18).build());

        addRenderableWidget(Button.builder(Component.literal(bold ? "粗體:開" : "粗體:關"), btn -> {
            bold = !bold;
            init();
        }).bounds(leftX + 112, styleY, 58, 18).build());

        addRenderableWidget(Button.builder(Component.literal(italic ? "斜體:開" : "斜體:關"), btn -> {
            italic = !italic;
            init();
        }).bounds(leftX + 174, styleY, 58, 18).build());

        int styleY2 = styleY + 22;
        addRenderableWidget(Button.builder(Component.literal(underlined ? "底線:開" : "底線:關"), btn -> {
            underlined = !underlined;
            init();
        }).bounds(leftX, styleY2, 68, 18).build());

        addRenderableWidget(Button.builder(Component.literal(strikethrough ? "刪除線:開" : "刪除線:關"), btn -> {
            strikethrough = !strikethrough;
            init();
        }).bounds(leftX + 72, styleY2, 76, 18).build());

        int numY = styleY2 + 32;
        countBox = new EditBox(this.font, leftX, numY, 72, 18, Component.literal("數量"));
        countBox.setValue(String.valueOf(workingCopy.getCount()));
        addRenderableWidget(countBox);

        maxStackBox = new EditBox(this.font, leftX + 82, numY, 72, 18, Component.literal("最大堆疊"));
        maxStackBox.setValue(String.valueOf(workingCopy.getMaxStackSize()));
        addRenderableWidget(maxStackBox);

        repairCostBox = new EditBox(this.font, leftX + 164, numY, 72, 18, Component.literal("修復花費"));
        repairCostBox.setValue(String.valueOf(workingCopy.getOrDefault(DataComponents.REPAIR_COST, 0)));
        addRenderableWidget(repairCostBox);

        // 右欄：開關與外觀設定
        int ry = 34;
        addRenderableWidget(Button.builder(
                Component.literal("無法破壞: " + (unbreakable ? "§a開" : "§7關")),
                btn -> {
                    unbreakable = !unbreakable;
                    init();
                }
        ).bounds(rightX, ry, colW, 20).build());
        ry += 24;

        addRenderableWidget(Button.builder(
                Component.literal("防火 (Fire Resistant): " + (fireResistant ? "§a開" : "§7關")),
                btn -> {
                    fireResistant = !fireResistant;
                    init();
                }
        ).bounds(rightX, ry, colW, 20).build());
        ry += 24;

        addRenderableWidget(Button.builder(
                Component.literal("稀有度: " + RARITY_LABELS[rarityIndex]),
                btn -> {
                    rarityIndex = (rarityIndex + 1) % RARITIES.length;
                    init();
                }
        ).bounds(rightX, ry, colW, 20).build());
        ry += 24;

        String glintLabel = glintOverride == null ? "預設" : (glintOverride ? "§a強制開啟" : "§c強制關閉");
        addRenderableWidget(Button.builder(
                Component.literal("附魔光效覆寫: " + glintLabel),
                btn -> {
                    if (glintOverride == null) glintOverride = Boolean.TRUE;
                    else if (glintOverride) glintOverride = Boolean.FALSE;
                    else glintOverride = null;
                    init();
                }
        ).bounds(rightX, ry, colW, 20).build());
        ry += 34;

        customModelDataBox = new EditBox(this.font, rightX, ry, colW, 18, Component.literal("CustomModelData"));
        CustomModelData cmd = workingCopy.get(DataComponents.CUSTOM_MODEL_DATA);
        if (cmd != null && !cmd.floats().isEmpty()) {
            float f = cmd.floats().get(0);
            customModelDataBox.setValue(f == (int) f ? String.valueOf((int) f) : String.valueOf(f));
        } else {
            customModelDataBox.setValue("");
        }
        customModelDataBox.setHint(Component.literal("整數（留空清除）"));
        addRenderableWidget(customModelDataBox);

        // 底部按鈕
        addRenderableWidget(Button.builder(Component.literal("套用變更"), btn -> applyAndClose())
                .bounds(this.width - 196, this.height - 28, 90, 20).build());
        addRenderableWidget(Button.builder(Component.literal("取消"), btn -> onClose())
                .bounds(this.width - 100, this.height - 28, 84, 20).build());
    }

    private void applyAndClose() {
        try {
            int count = Integer.parseInt(countBox.getValue().trim());
            int maxStack = Math.max(1, Math.min(99, Integer.parseInt(maxStackBox.getValue().trim())));
            int repairCost = Math.max(0, Integer.parseInt(repairCostBox.getValue().trim()));

            workingCopy.set(DataComponents.MAX_STACK_SIZE, maxStack);
            workingCopy.setCount(Math.max(1, Math.min(maxStack, count)));

            if (repairCost > 0) {
                workingCopy.set(DataComponents.REPAIR_COST, repairCost);
            } else {
                workingCopy.remove(DataComponents.REPAIR_COST);
            }

            String rawName = nameBox.getValue();
            if (rawName == null || rawName.isBlank()) {
                workingCopy.remove(DataComponents.CUSTOM_NAME);
            } else {
                MutableComponent comp = Component.literal(rawName).withStyle(style -> style
                        .withColor(COLORS[selectedColorIdx])
                        .withBold(bold)
                        .withItalic(italic)
                        .withUnderlined(underlined)
                        .withStrikethrough(strikethrough)
                );
                workingCopy.set(DataComponents.CUSTOM_NAME, comp);
            }

            if (unbreakable) {
                workingCopy.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
            } else {
                workingCopy.remove(DataComponents.UNBREAKABLE);
            }

            if (fireResistant) {
                registries.lookup(Registries.DAMAGE_TYPE)
                        .flatMap(l -> l.get(DamageTypeTags.IS_FIRE))
                        .ifPresent(set -> workingCopy.set(DataComponents.DAMAGE_RESISTANT, new DamageResistant(set)));
            } else {
                workingCopy.remove(DataComponents.DAMAGE_RESISTANT);
            }

            workingCopy.set(DataComponents.RARITY, RARITIES[rarityIndex]);

            if (glintOverride != null) {
                workingCopy.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, glintOverride);
            } else {
                workingCopy.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
            }

            String cmdText = customModelDataBox.getValue().trim();
            if (cmdText.isEmpty()) {
                workingCopy.remove(DataComponents.CUSTOM_MODEL_DATA);
            } else {
                float val = Float.parseFloat(cmdText);
                workingCopy.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(val), List.of(), List.of(), List.of()));
            }

            onApplied.accept(workingCopy);
            onClose();
        } catch (NumberFormatException e) {
            statusMessage = "數值格式錯誤，請確認數量、堆疊、修復花費或模型數據為有效數字";
        }
    }

    @Override
    //? if >=26.4 {
    public void extractRenderState(GuiGraphicsExtractor guiGraphics) {
        super.extractRenderState(guiGraphics);
    //?} else {
    /*public void extractRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
    *///?}
        guiGraphics.centeredText(this.font, this.title, this.width / 2, 10, 0xFFFFFFFF);

        int leftX = 16;
        int colW = Math.min(240, (this.width - 48) / 2);
        int rightX = leftX + colW + 16;

        guiGraphics.text(this.font, "物品名稱 (Display Name)", leftX, 34, 0xFFCCCCCC);
        int numLabelY = 34 + 34 + 22 + 20;
        guiGraphics.text(this.font, "數量", leftX, numLabelY, 0xFFCCCCCC);
        guiGraphics.text(this.font, "最大堆疊", leftX + 82, numLabelY, 0xFFCCCCCC);
        guiGraphics.text(this.font, "修復花費", leftX + 164, numLabelY, 0xFFCCCCCC);

        guiGraphics.text(this.font, "自定義模型數據 (CustomModelData)", rightX, 34 + 24 * 4 + 2, 0xFFCCCCCC);

        if (!statusMessage.isEmpty()) {
            guiGraphics.text(this.font, statusMessage, 16, this.height - 44, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() {
        this.minecraft.setScreenAndShow(parent);
    }
}
