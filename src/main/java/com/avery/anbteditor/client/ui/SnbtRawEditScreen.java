package com.avery.anbteditor.client.ui;

import com.avery.anbteditor.core.SnbtUtils;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * 原始 SNBT 檢視與直接編輯介面。
 */
public final class SnbtRawEditScreen extends Screen {

    private final Screen parent;
    private final String initialSnbt;
    private final Consumer<CompoundTag> onApplied;
    private MultiLineEditBox editor;
    private String statusMessage = "";

    public SnbtRawEditScreen(Screen parent, CompoundTag sourceNbt, Consumer<CompoundTag> onApplied) {
        super(Component.literal("原始 SNBT 檢視 / 編輯"));
        this.parent = parent;
        this.initialSnbt = SnbtUtils.toPrettySnbt(sourceNbt);
        this.onApplied = onApplied;
    }

    @Override
    protected void init() {
        clearWidgets();
        editor = MultiLineEditBox.builder()
                .setX(16)
                .setY(32)
                .setPlaceholder(Component.literal("輸入有效的 CompoundTag SNBT..."))
                .build(this.font, this.width - 32, this.height - 72, Component.literal("SNBT"));
        editor.setValue(initialSnbt);
        addRenderableWidget(editor);

        addRenderableWidget(Button.builder(Component.literal("套用 SNBT"), btn -> applySnbt())
                .bounds(this.width - 206, this.height - 28, 96, 20).build());
        addRenderableWidget(Button.builder(Component.literal("取消"), btn -> onClose())
                .bounds(this.width - 104, this.height - 28, 88, 20).build());
    }

    private void applySnbt() {
        try {
            CompoundTag parsed = SnbtUtils.parseCompound(editor.getValue());
            onApplied.accept(parsed);
            onClose();
        } catch (Exception e) {
            statusMessage = "SNBT 解析失敗: " + e.getMessage();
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
        if (!statusMessage.isEmpty()) {
            graphics.text(this.font, statusMessage, 16, this.height - 22, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() {
        this.minecraft.setScreenAndShow(parent);
    }
}
