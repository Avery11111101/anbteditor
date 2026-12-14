package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.SnbtUtils;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/**
 * 顏色組件視覺化編輯器（如 dyed_color、map_color），支援 Hex、RGB 輸入、即時預覽與 16 種原版染料預設色。
 */
public final class ColorComponentEditScreen extends Screen {

    private record DyePreset(String label, int rgb) {
    }

    private record SwatchRect(Button button, int rgb) {
    }

    /**
     * 16 種原版染料標準色盤。
     */
    private static final List<DyePreset> VANILLA_DYES = List.of(
            new DyePreset("白色", 0xF9FFFE),
            new DyePreset("橙色", 0xF9801D),
            new DyePreset("洋紅", 0xC74EBD),
            new DyePreset("淺藍", 0x3AB3DA),
            new DyePreset("黃色", 0xFED83D),
            new DyePreset("淺綠", 0x80C71F),
            new DyePreset("粉紅", 0xF38BAA),
            new DyePreset("灰色", 0x474F52),
            new DyePreset("淺灰", 0x9D9D97),
            new DyePreset("青色", 0x169C9C),
            new DyePreset("紫色", 0x8932B8),
            new DyePreset("藍色", 0x3C44AA),
            new DyePreset("棕色", 0x835432),
            new DyePreset("綠色", 0x5E7C16),
            new DyePreset("紅色", 0xB02E26),
            new DyePreset("黑色", 0x1D1D21)
    );

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;

    private int currentColor = 0xFFFFFF;
    private boolean inputValid = true;
    private boolean updatingBoxes = false;

    private EditBox hexBox;
    private EditBox rBox;
    private EditBox gBox;
    private EditBox bBox;
    private final List<SwatchRect> dyeSwatches = new ArrayList<>();
    private String errorMessage = "";

    public ColorComponentEditScreen(
            Screen parent,
            HolderLookup.Provider registries,
            Identifier componentId,
            Tag initialTag,
            BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("顏色編輯器 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.initialTag = initialTag;
        this.onSaved = onSaved;

        if (initialTag instanceof NumericTag nt) {
            this.currentColor = nt.intValue() & 0x00FFFFFF;
        } else if (initialTag instanceof CompoundTag ct && ct.get("rgb") instanceof NumericTag nt) {
            this.currentColor = nt.intValue() & 0x00FFFFFF;
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        dyeSwatches.clear();

        int centerX = this.width / 2;
        int panelLeft = centerX - 166;
        int inputX = panelLeft + 56;

        // Hex 輸入欄
        hexBox = new EditBox(this.font, inputX + 34, 34, 96, 18, Component.literal("Hex 色碼"));
        hexBox.setMaxLength(7);
        hexBox.setValue(formatHex(currentColor));
        hexBox.setHint(Component.literal("#RRGGBB"));
        hexBox.setResponder(this::onHexChanged);
        addRenderableWidget(hexBox);

        // R / G / B 數值輸入欄 (0-255)
        rBox = new EditBox(this.font, inputX + 14, 58, 42, 18, Component.literal("R"));
        rBox.setMaxLength(3);
        rBox.setValue(String.valueOf((currentColor >> 16) & 0xFF));
        rBox.setResponder(v -> onRgbChanged());
        addRenderableWidget(rBox);

        gBox = new EditBox(this.font, inputX + 74, 58, 42, 18, Component.literal("G"));
        gBox.setMaxLength(3);
        gBox.setValue(String.valueOf((currentColor >> 8) & 0xFF));
        gBox.setResponder(v -> onRgbChanged());
        addRenderableWidget(gBox);

        bBox = new EditBox(this.font, inputX + 134, 58, 42, 18, Component.literal("B"));
        bBox.setMaxLength(3);
        bBox.setValue(String.valueOf(currentColor & 0xFF));
        bBox.setResponder(v -> onRgbChanged());
        addRenderableWidget(bBox);

        // 16 種原版染料快捷按鈕 (4 欄 × 4 列)
        int gridY = 96;
        int btnW = 80;
        int btnH = 18;
        int gapX = 4;
        int gapY = 4;
        for (int i = 0; i < VANILLA_DYES.size(); i++) {
            DyePreset preset = VANILLA_DYES.get(i);
            int col = i % 4;
            int row = i / 4;
            int bx = panelLeft + col * (btnW + gapX);
            int by = gridY + row * (btnH + gapY);

            Button btn = Button.builder(Component.literal("   " + preset.label()), b -> applyPresetColor(preset.rgb()))
                    .bounds(bx, by, btnW, btnH)
                    .build();
            addRenderableWidget(btn);
            dyeSwatches.add(new SwatchRect(btn, preset.rgb()));
        }

        // 底部操作列
        int bottomY = this.height - 28;
        addRenderableWidget(Button.builder(Component.literal("套用"), btn -> saveAndClose())
                .bounds(centerX - 141, bottomY, 90, 20).build());
        addRenderableWidget(Button.builder(Component.literal("取消"), btn -> onClose())
                .bounds(centerX - 43, bottomY, 80, 20).build());
        addRenderableWidget(Button.builder(Component.literal("進階 SNBT"), btn -> openRawSnbt())
                .bounds(centerX + 45, bottomY, 96, 20).build());
    }

    private void onHexChanged(String text) {
        if (updatingBoxes) {
            return;
        }
        String clean = text.trim();
        if (clean.startsWith("#")) {
            clean = clean.substring(1);
        }
        if (clean.length() != 6) {
            inputValid = false;
            errorMessage = "Hex 色碼須為 6 位十六進位數字（如 #FF5500）";
            return;
        }
        try {
            int parsed = Integer.parseInt(clean, 16) & 0x00FFFFFF;
            currentColor = parsed;
            inputValid = true;
            errorMessage = "";
            updatingBoxes = true;
            rBox.setValue(String.valueOf((parsed >> 16) & 0xFF));
            gBox.setValue(String.valueOf((parsed >> 8) & 0xFF));
            bBox.setValue(String.valueOf(parsed & 0xFF));
            updatingBoxes = false;
        } catch (NumberFormatException e) {
            inputValid = false;
            errorMessage = "Hex 色碼格式錯誤（如 #FF5500）";
        }
    }

    private void onRgbChanged() {
        if (updatingBoxes) {
            return;
        }
        try {
            int r = Integer.parseInt(rBox.getValue().trim());
            int g = Integer.parseInt(gBox.getValue().trim());
            int b = Integer.parseInt(bBox.getValue().trim());
            if (r < 0 || r > 255 || g < 0 || g > 255 || b < 0 || b > 255) {
                inputValid = false;
                errorMessage = "R / G / B 數值須介於 0 至 255";
                return;
            }
            currentColor = ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
            inputValid = true;
            errorMessage = "";
            updatingBoxes = true;
            hexBox.setValue(formatHex(currentColor));
            updatingBoxes = false;
        } catch (NumberFormatException e) {
            inputValid = false;
            errorMessage = "R / G / B 必須為有效整數 (0-255)";
        }
    }

    private void applyPresetColor(int rgb) {
        currentColor = rgb & 0x00FFFFFF;
        inputValid = true;
        errorMessage = "";
        updatingBoxes = true;
        if (hexBox != null) hexBox.setValue(formatHex(currentColor));
        if (rBox != null) rBox.setValue(String.valueOf((currentColor >> 16) & 0xFF));
        if (gBox != null) gBox.setValue(String.valueOf((currentColor >> 8) & 0xFF));
        if (bBox != null) bBox.setValue(String.valueOf(currentColor & 0xFF));
        updatingBoxes = false;
    }

    private static String formatHex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0x00FFFFFF);
    }

    private void saveAndClose() {
        if (!inputValid) {
            if (errorMessage.isEmpty()) {
                errorMessage = "請修正無效的顏色輸入值";
            }
            return;
        }
        onSaved.accept(componentId, IntTag.valueOf(currentColor & 0x00FFFFFF));
        onClose();
    }

    private void openRawSnbt() {
        String snbt = initialTag != null
                ? SnbtUtils.toCompactSnbt(initialTag)
                : String.valueOf(currentColor & 0x00FFFFFF);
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

        int centerX = this.width / 2;
        int panelLeft = centerX - 166;
        int inputX = panelLeft + 56;

        // 即時顏色預覽方塊
        int previewSize = 44;
        graphics.fill(panelLeft - 1, 33, panelLeft + previewSize + 1, 33 + previewSize + 2, 0xFFFFFFFF);
        graphics.fill(panelLeft, 34, panelLeft + previewSize, 34 + previewSize, 0xFF000000 | (currentColor & 0x00FFFFFF));

        graphics.text(this.font, "Hex:", inputX, 39, 0xFFCCCCCC);
        graphics.text(this.font, "十進位: " + (currentColor & 0x00FFFFFF), inputX + 136, 39, 0xFF999999);
        graphics.text(this.font, "R", inputX + 2, 63, 0xFFFF7777);
        graphics.text(this.font, "G", inputX + 62, 63, 0xFF77FF77);
        graphics.text(this.font, "B", inputX + 122, 63, 0xFF77AAFF);

        graphics.text(this.font, "原版染料常用色：", panelLeft, 84, 0xFFAAAAAA);

        // 在各染料快捷按鈕左側繪製色塊預覽
        for (SwatchRect swatch : dyeSwatches) {
            int sx = swatch.button().getX() + 5;
            int sy = swatch.button().getY() + 4;
            graphics.fill(sx - 1, sy - 1, sx + 11, sy + 11, 0xFF222222);
            graphics.fill(sx, sy, sx + 10, sy + 10, 0xFF000000 | swatch.rgb());
        }

        if (!errorMessage.isEmpty()) {
            graphics.centeredText(this.font, errorMessage, centerX, this.height - 46, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(parent);
        }
    }
}
