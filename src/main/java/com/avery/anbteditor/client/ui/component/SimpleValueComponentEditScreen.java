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
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.Locale;
import java.util.function.BiConsumer;

/**
 * 數值、浮點數、布林、單位旗標與資源識別碼組件的視覺化編輯器。
 */
public final class SimpleValueComponentEditScreen extends Screen {

    public enum Mode {
        INT,
        FLOAT,
        BOOLEAN,
        UNIT,
        IDENTIFIER
    }

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Mode mode;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;

    private int intValue = 0;
    private float floatValue = 0.0f;
    private boolean boolValue = true;
    private String identifierValue = "";
    private EditBox valueBox;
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

        if (mode == Mode.INT) {
            if (isEnchantable()) {
                if (initialTag instanceof CompoundTag ct) {
                    this.intValue = Math.max(1, ct.getIntOr("value", 15));
                } else if (initialTag instanceof NumericTag nt) {
                    this.intValue = Math.max(1, nt.intValue());
                } else {
                    this.intValue = 15;
                }
            } else if (initialTag instanceof NumericTag nt) {
                this.intValue = nt.intValue();
            }
        } else if (mode == Mode.FLOAT && initialTag instanceof NumericTag nt) {
            this.floatValue = nt.floatValue();
        } else if (mode == Mode.BOOLEAN && initialTag instanceof ByteTag bt) {
            this.boolValue = bt.byteValue() != 0;
        } else if (mode == Mode.IDENTIFIER && initialTag instanceof StringTag st) {
            this.identifierValue = st.value();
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

            valueBox = new EditBox(this.font, centerX - 60, y, 120, 20, Component.literal("整數值"));
            valueBox.setValue(String.valueOf(intValue));
            addRenderableWidget(valueBox);

            addRenderableWidget(Button.builder(Component.literal("+1"), btn -> adjustInt(1))
                    .bounds(centerX + 64, y, 30, 20).build());
            addRenderableWidget(Button.builder(Component.literal("+10"), btn -> adjustInt(10))
                    .bounds(centerX + 98, y, 36, 20).build());
            y += 36;
        } else if (mode == Mode.FLOAT) {
            addRenderableWidget(Button.builder(Component.literal("-1.0"), btn -> adjustFloat(-1.0f))
                    .bounds(centerX - 138, y, 38, 20).build());
            addRenderableWidget(Button.builder(Component.literal("-0.1"), btn -> adjustFloat(-0.1f))
                    .bounds(centerX - 96, y, 32, 20).build());

            valueBox = new EditBox(this.font, centerX - 60, y, 120, 20, Component.literal("浮點數值"));
            valueBox.setValue(formatFloat(floatValue));
            valueBox.setHint(Component.literal("例如 1.0"));
            addRenderableWidget(valueBox);

            addRenderableWidget(Button.builder(Component.literal("+0.1"), btn -> adjustFloat(0.1f))
                    .bounds(centerX + 64, y, 32, 20).build());
            addRenderableWidget(Button.builder(Component.literal("+1.0"), btn -> adjustFloat(1.0f))
                    .bounds(centerX + 100, y, 38, 20).build());
            y += 36;
        } else if (mode == Mode.IDENTIFIER) {
            int boxW = Math.min(320, this.width - 40);
            valueBox = new EditBox(this.font, centerX - boxW / 2, y, boxW, 20, Component.literal("資源 ID"));
            valueBox.setMaxLength(256);
            valueBox.setValue(identifierValue);
            valueBox.setHint(Component.literal("例如 minecraft:diamond_sword"));
            addRenderableWidget(valueBox);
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

    private boolean isEnchantable() {
        return "enchantable".equals(componentId.getPath());
    }

    private void adjustInt(int delta) {
        int minVal = isEnchantable() ? 1 : 0;
        try {
            int cur = Integer.parseInt(valueBox.getValue().trim());
            int next = Math.max(minVal, cur + delta);
            valueBox.setValue(String.valueOf(next));
        } catch (NumberFormatException e) {
            valueBox.setValue(String.valueOf(Math.max(minVal, intValue + delta)));
        }
    }

    private void adjustFloat(float delta) {
        float cur = floatValue;
        try {
            float parsed = Float.parseFloat(valueBox.getValue().trim());
            if (!Float.isNaN(parsed) && !Float.isInfinite(parsed)) {
                cur = parsed;
            }
        } catch (NumberFormatException ignored) {
        }
        // 四捨五入至小數點後四位以避免浮點數累加誤差
        float next = Math.round((cur + delta) * 10000.0f) / 10000.0f;
        valueBox.setValue(formatFloat(next));
    }

    private static String formatFloat(float v) {
        if (v == (long) v) {
            return Long.toString((long) v);
        }
        return String.format(Locale.ROOT, "%.4f", v)
                .replaceAll("0+$", "")
                .replaceAll("\\.$", "");
    }

    private void saveAndClose() {
        Tag result;
        if (mode == Mode.INT) {
            try {
                int val = Integer.parseInt(valueBox.getValue().trim());
                if (isEnchantable()) {
                    if (val < 1) {
                        errorMessage = "附魔能力值 (value) 必須大於 0";
                        return;
                    }
                    CompoundTag ct = new CompoundTag();
                    ct.putInt("value", val);
                    result = ct;
                } else {
                    result = IntTag.valueOf(val);
                }
            } catch (NumberFormatException e) {
                errorMessage = "請輸入有效的整數";
                return;
            }
        } else if (mode == Mode.FLOAT) {
            try {
                float val = Float.parseFloat(valueBox.getValue().trim());
                if (Float.isNaN(val) || Float.isInfinite(val)) {
                    errorMessage = "請輸入有效的有限浮點數";
                    return;
                }
                if ("minimum_attack_charge".equals(componentId.getPath()) && (val < 0.0f || val > 1.0f)) {
                    errorMessage = "minimum_attack_charge 須介於 0.0 至 1.0 之間";
                    return;
                }
                result = FloatTag.valueOf(val);
            } catch (NumberFormatException e) {
                errorMessage = "請輸入有效的浮點數";
                return;
            }
        } else if (mode == Mode.IDENTIFIER) {
            String raw = valueBox.getValue().trim();
            Identifier parsed = raw.isEmpty() ? null : Identifier.tryParse(raw);
            if (parsed == null) {
                errorMessage = "請輸入有效的資源識別碼（例如 minecraft:diamond_sword）";
                return;
            }
            result = StringTag.valueOf(parsed.toString());
        } else if (mode == Mode.BOOLEAN) {
            result = ByteTag.valueOf(boolValue);
        } else {
            result = new CompoundTag();
        }
        onSaved.accept(componentId, result);
        onClose();
    }

    private void openRawSnbt() {
        String fallback = switch (mode) {
            case INT -> isEnchantable() ? "{value:15}" : "0";
            case FLOAT -> "0.0f";
            case BOOLEAN -> "true";
            case UNIT -> "{}";
            case IDENTIFIER -> "\"minecraft:stone\"";
        };
        String snbt = initialTag != null ? SnbtUtils.toCompactSnbt(initialTag) : fallback;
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
        } else if (mode == Mode.INT && isEnchantable()) {
            graphics.centeredText(this.font, "請輸入附魔能力值 (value，須 >= 1)", this.width / 2, 52, 0xFFAAAAAA);
        } else if (mode == Mode.IDENTIFIER) {
            graphics.centeredText(this.font, "請輸入資源 ID（格式：namespace:path，如 minecraft:diamond_sword）", this.width / 2, 52, 0xFFAAAAAA);
        } else if (mode == Mode.FLOAT) {
            graphics.centeredText(this.font, "請輸入浮點數值（Float）", this.width / 2, 52, 0xFFAAAAAA);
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
