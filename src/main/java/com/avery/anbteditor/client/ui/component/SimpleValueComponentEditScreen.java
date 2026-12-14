package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.SnbtUtils;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.function.BiConsumer;

/**
 * 數值、布林與單位旗標組件的視覺化編輯器（如 damage, max_damage, max_stack_size, repair_cost, unbreakable, glint）。
 */
public final class SimpleValueComponentEditScreen extends Screen {

    public enum Mode {
        INT,
        BOOLEAN,
        UNIT
    }

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Mode mode;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;

    private int intValue = 0;
    private boolean boolValue = true;
    private EditBox intBox;
    private String errorMessage = "";

    public SimpleValueComponentEditScreen(
            Screen parent,
            HolderLookup.Provider registries,
            Identifier componentId,
            Mode mode,
            Tag initialTag,
            BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("數值/開關編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.mode = mode;
        this.initialTag = initialTag;
        this.onSaved = onSaved;

        if (mode == Mode.INT && initialTag instanceof IntTag it) {
            this.intValue = it.intValue();
        } else if (mode == Mode.BOOLEAN && initialTag instanceof ByteTag bt) {
            this.boolValue = bt.byteValue() != 0;
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2;
        int y = 70;

        if (mode == Mode.INT) {
            addRenderableWidget(Button.builder(Component.literal("-10"), btn -> adjustInt(-10))
                    .bounds(centerX - 134, y, 36, 20).build());
            addRenderableWidget(Button.builder(Component.literal("-1"), btn -> adjustInt(-1))
                    .bounds(centerX - 94, y, 30, 20).build());

            intBox = new EditBox(this.font, centerX - 60, y, 120, 20, Component.literal("數值"));
            intBox.setValue(String.valueOf(intValue));
            addRenderableWidget(intBox);

            addRenderableWidget(Button.builder(Component.literal("+1"), btn -> adjustInt(1))
                    .bounds(centerX + 64, y, 30, 20).build());
            addRenderableWidget(Button.builder(Component.literal("+10"), btn -> adjustInt(10))
                    .bounds(centerX + 98, y, 36, 20).build());
            y += 36;
        } else if (mode == Mode.BOOLEAN) {
            addRenderableWidget(Button.builder(
                    Component.literal("狀態: " + (boolValue ? "開啟 (true)" : "關閉 (false)")),
                    btn -> {
                        boolValue = !boolValue;
                        btn.setMessage(Component.literal("狀態: " + (boolValue ? "開啟 (true)" : "關閉 (false)")));
                    }
            ).bounds(centerX - 90, y, 180, 20).build());
            y += 36;
        } else {
            y += 28;
        }

        addRenderableWidget(Button.builder(Component.literal("儲存並套用"), btn -> saveAndClose())
                .bounds(centerX - 105, y, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("取消"), btn -> onClose())
                .bounds(centerX + 5, y, 100, 20).build());

        addRenderableWidget(Button.builder(Component.literal("進階 SNBT"), btn -> openRawSnbt())
                .bounds(centerX - 50, y + 28, 100, 20).build());
    }

    private void adjustInt(int delta) {
        try {
            int cur = Integer.parseInt(intBox.getValue().trim());
            int next = Math.max(0, cur + delta);
            intBox.setValue(String.valueOf(next));
        } catch (NumberFormatException e) {
            intBox.setValue(String.valueOf(Math.max(0, intValue + delta)));
        }
    }

    private void saveAndClose() {
        Tag result;
        if (mode == Mode.INT) {
            try {
                int val = Integer.parseInt(intBox.getValue().trim());
                result = IntTag.valueOf(val);
            } catch (NumberFormatException e) {
                errorMessage = "請輸入有效的整數";
                return;
            }
        } else if (mode == Mode.BOOLEAN) {
            result = ByteTag.valueOf(boolValue);
        } else {
            result = new CompoundTag();
        }
        onSaved.accept(componentId, result);
        onClose();
    }

    private void openRawSnbt() {
        String snbt = initialTag != null ? SnbtUtils.toCompactSnbt(initialTag) : "{}";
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
        graphics.centeredText(this.font, this.title, this.width / 2, 24, 0xFFFFFFFF);
        if (mode == Mode.UNIT) {
            graphics.centeredText(this.font, "此組件為開關型旗標，點擊「儲存並套用」即可啟用。", this.width / 2, 74, 0xFF55FF55);
        }
        if (!errorMessage.isEmpty()) {
            graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 32, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(parent);
        }
    }
}
