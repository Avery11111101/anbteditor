package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.SnbtUtils;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.function.BiConsumer;

/**
 * 傷害抗性組件編輯器（minecraft:damage_resistant）：
 * 提供常見傷害類型標籤快捷按鈕與自訂標籤輸入框。
 */
public final class DamageResistantEditScreen extends Screen {

    private record DamagePreset(String label, String tagValue) {
    }

    private static final List<DamagePreset> PRESETS = List.of(
            new DamagePreset("火焰 (#is_fire)", "#minecraft:is_fire"),
            new DamagePreset("爆炸 (#is_explosion)", "#minecraft:is_explosion"),
            new DamagePreset("投射物 (#is_projectile)", "#minecraft:is_projectile"),
            new DamagePreset("摔落 (#is_fall)", "#minecraft:is_fall"),
            new DamagePreset("溺水 (#is_drowning)", "#minecraft:is_drowning"),
            new DamagePreset("雷擊 (#is_lightning)", "#minecraft:is_lightning"),
            new DamagePreset("無視護甲 (#bypasses_armor)", "#minecraft:bypasses_armor")
    );

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;

    private String typesValue = "#minecraft:is_fire";
    private EditBox typesBox;
    private String errorMessage = "";

    public DamageResistantEditScreen(
            Screen parent,
            HolderLookup.Provider registries,
            Identifier componentId,
            Tag initialTag,
            BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("傷害抗性編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.initialTag = initialTag;
        this.onSaved = onSaved;

        if (initialTag instanceof CompoundTag ct) {
            String existing = ct.getStringOr("types", "");
            if (!existing.isEmpty()) {
                this.typesValue = existing;
            }
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2;
        int boxW = Math.min(340, this.width - 40);
        int leftX = centerX - boxW / 2;

        typesBox = new EditBox(this.font, leftX, 48, boxW, 20, Component.literal("傷害類型標籤"));
        typesBox.setMaxLength(256);
        typesBox.setValue(typesValue);
        typesBox.setHint(Component.literal("例如 #minecraft:is_fire"));
        typesBox.setResponder(v -> {
            typesValue = v;
            errorMessage = "";
        });
        addRenderableWidget(typesBox);

        // 常見傷害標籤快捷按鈕（2 欄排版）
        int gridY = 84;
        int gap = 8;
        int colW = (boxW - gap) / 2;
        for (int i = 0; i < PRESETS.size(); i++) {
            DamagePreset preset = PRESETS.get(i);
            int col = i % 2;
            int row = i / 2;
            int bx = leftX + col * (colW + gap);
            int by = gridY + row * 24;
            addRenderableWidget(Button.builder(Component.literal(preset.label()), btn -> {
                typesValue = preset.tagValue();
                if (typesBox != null) {
                    typesBox.setValue(typesValue);
                }
                errorMessage = "";
            }).bounds(bx, by, colW, 20).build());
        }

        // 底部按鈕列
        int bottomY = this.height - 28;
        addRenderableWidget(Button.builder(Component.literal("儲存並套用"), btn -> saveAndClose())
                .bounds(centerX - 150, bottomY, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("取消"), btn -> onClose())
                .bounds(centerX - 42, bottomY, 80, 20).build());
        addRenderableWidget(Button.builder(Component.literal("進階 SNBT"), btn -> openRawSnbt())
                .bounds(centerX + 46, bottomY, 100, 20).build());
    }

    private void saveAndClose() {
        String raw = typesBox != null ? typesBox.getValue().trim() : typesValue.trim();
        if (raw.isEmpty()) {
            errorMessage = "請輸入傷害類型標籤（例如 #minecraft:is_fire）";
            return;
        }

        String normalized;
        if (raw.startsWith("#")) {
            Identifier parsed = raw.length() > 1 ? Identifier.tryParse(raw.substring(1)) : null;
            if (parsed == null) {
                errorMessage = "無效的標籤格式，應為 #namespace:path";
                return;
            }
            normalized = "#" + parsed;
        } else {
            Identifier parsed = Identifier.tryParse(raw);
            if (parsed == null) {
                errorMessage = "無效的資源 ID 格式，應為 #namespace:path 或 namespace:path";
                return;
            }
            normalized = parsed.toString();
        }

        CompoundTag result = new CompoundTag();
        result.putString("types", normalized);
        onSaved.accept(componentId, result);
        onClose();
    }

    private void openRawSnbt() {
        String snbt;
        if (initialTag != null) {
            snbt = SnbtUtils.toCompactSnbt(initialTag);
        } else {
            CompoundTag fallback = new CompoundTag();
            fallback.putString("types", typesBox != null ? typesBox.getValue().trim() : typesValue);
            snbt = SnbtUtils.toCompactSnbt(fallback);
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
        graphics.centeredText(this.font, "傷害類型標籤 (types)，支援 #標籤 或單一傷害類型 ID", this.width / 2, 34, 0xFFAAAAAA);

        int boxW = Math.min(340, this.width - 40);
        int leftX = this.width / 2 - boxW / 2;
        graphics.text(this.font, "常見傷害抗性標籤：", leftX, 72, 0xFFAAAAAA);

        if (!errorMessage.isEmpty()) {
            graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 46, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(parent);
        }
    }
}
