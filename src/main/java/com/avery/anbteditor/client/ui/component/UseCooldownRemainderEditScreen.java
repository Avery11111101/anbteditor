package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import com.mojang.serialization.DataResult;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 使用冷卻與使用返還物品視覺化編輯器：
 * 支援 minecraft:use_cooldown 與 minecraft:use_remainder。
 */
public final class UseCooldownRemainderEditScreen extends Screen {

    private static final List<String> COMMON_REMAINDERS = List.of(
            "minecraft:bowl",
            "minecraft:glass_bottle",
            "minecraft:bucket",
            "minecraft:stick"
    );

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final boolean isRemainder;

    // use_cooldown
    private String secondsText = "1.0";
    private String cooldownGroupText = "";
    // use_remainder
    private String itemIdText = "minecraft:bowl";
    private String countText = "1";
    private CompoundTag preservedComponents = null;
    private int presetIdx = 0;

    private EditBox boxA, boxB;
    private String errorMessage = "";

    public UseCooldownRemainderEditScreen(
            Screen parent, HolderLookup.Provider registries, Identifier componentId,
            Tag initialTag, BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("冷卻/返還編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.initialTag = initialTag;
        this.onSaved = onSaved;
        this.isRemainder = "use_remainder".equals(componentId.getPath());
        loadInitialTag();
    }

    private void loadInitialTag() {
        if (!(initialTag instanceof CompoundTag ct)) return;
        if (!isRemainder) {
            secondsText = formatFloat(ct.getFloatOr("seconds", 1.0f));
            cooldownGroupText = ct.getStringOr("cooldown_group", "");
        } else {
            itemIdText = ct.getStringOr("id", "minecraft:bowl");
            countText = String.valueOf(Math.max(1, ct.getIntOr("count", 1)));
            CompoundTag comps = ct.getCompoundOrEmpty("components");
            if (!comps.isEmpty()) preservedComponents = comps.copy();
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2;
        int boxW = Math.min(340, this.width - 40);
        int leftX = centerX - boxW / 2;
        int y = 52;

        if (!isRemainder) {
            boxA = makeBox(leftX, y, 120, "冷卻秒數", secondsText, "正浮點數 (如 1.0)", v -> secondsText = v);
            addBtn(leftX + 126, y, 36, 20, "-0.5", b -> adjustFloat(-0.5f));
            addBtn(leftX + 166, y, 36, 20, "+0.5", b -> adjustFloat(0.5f));
            addBtn(leftX + 206, y, 36, 20, "+1.0", b -> adjustFloat(1.0f));

            boxB = makeBox(leftX, y + 40, boxW, "冷卻群組 ID", cooldownGroupText, "選填資源 ID，如 minecraft:ender_pearl", v -> cooldownGroupText = v);
        } else {
            boxA = makeBox(leftX, y, boxW - 84, "返還物品 ID", itemIdText, "如 minecraft:bowl", v -> itemIdText = v);
            addBtn(leftX + boxW - 80, y, 80, 20, "常見返還物", b -> {
                presetIdx = (presetIdx + 1) % COMMON_REMAINDERS.size();
                boxA.setValue(COMMON_REMAINDERS.get(presetIdx));
            });

            addBtn(leftX, y + 40, 32, 20, "-1", b -> adjustInt(-1));
            boxB = makeBox(leftX + 36, y + 40, 90, "返還數量", countText, "正整數 (如 1)", v -> countText = v);
            addBtn(leftX + 130, y + 40, 32, 20, "+1", b -> adjustInt(1));
        }

        int bottomY = this.height - 28;
        addBtn(centerX - 141, bottomY, 90, 20, "套用", b -> saveAndClose());
        addBtn(centerX - 43, bottomY, 80, 20, "取消", b -> onClose());
        addBtn(centerX + 45, bottomY, 96, 20, "進階 SNBT", b -> openRawSnbt());
    }

    private EditBox makeBox(int x, int y, int w, String label, String val, String hint, Consumer<String> onChange) {
        EditBox box = new EditBox(this.font, x, y, w, 20, Component.literal(label));
        box.setMaxLength(256);
        box.setValue(val);
        box.setHint(Component.literal(hint));
        box.setResponder(v -> { onChange.accept(v); errorMessage = ""; });
        return addRenderableWidget(box);
    }

    private void addBtn(int x, int y, int w, int h, String label, Consumer<Button> onPress) {
        addRenderableWidget(Button.builder(Component.literal(label), onPress::accept).bounds(x, y, w, h).build());
    }

    private void adjustFloat(float delta) {
        float cur = 1.0f;
        try {
            float parsed = Float.parseFloat(boxA.getValue().trim());
            if (!Float.isNaN(parsed) && !Float.isInfinite(parsed)) cur = parsed;
        } catch (NumberFormatException ignored) { }
        float next = Math.max(0.05f, Math.round((cur + delta) * 1000.0f) / 1000.0f);
        boxA.setValue(formatFloat(next));
    }

    private void adjustInt(int delta) {
        int cur = 1;
        try { cur = Integer.parseInt(boxB.getValue().trim()); } catch (NumberFormatException ignored) { }
        boxB.setValue(String.valueOf(Math.max(1, Math.min(99, cur + delta))));
    }

    private CompoundTag buildResultTagOrNull() {
        CompoundTag tag = new CompoundTag();
        if (!isRemainder) {
            try {
                float sec = Float.parseFloat(boxA.getValue().trim());
                if (Float.isNaN(sec) || Float.isInfinite(sec) || sec <= 0.0f) {
                    errorMessage = "冷卻秒數必須大於 0";
                    return null;
                }
                tag.putFloat("seconds", sec);
            } catch (NumberFormatException e) {
                errorMessage = "請輸入有效的冷卻秒數（浮點數）";
                return null;
            }
            String group = boxB.getValue().trim();
            if (!group.isEmpty()) {
                Identifier gid = Identifier.tryParse(group);
                if (gid == null) {
                    errorMessage = "無效的冷卻群組資源 ID: " + group;
                    return null;
                }
                tag.putString("cooldown_group", gid.toString());
            }
        } else {
            String rawId = boxA.getValue().trim();
            Identifier itemId = rawId.isEmpty() ? null : Identifier.tryParse(rawId);
            if (itemId == null) {
                errorMessage = "請輸入有效的返還物品 ID（例如 minecraft:bowl）";
                return null;
            }
            int count;
            try {
                count = Integer.parseInt(boxB.getValue().trim());
                if (count < 1 || count > 99) {
                    errorMessage = "返還數量須介於 1 至 99";
                    return null;
                }
            } catch (NumberFormatException e) {
                errorMessage = "返還數量必須為正整數";
                return null;
            }
            tag.putString("id", itemId.toString());
            tag.putInt("count", count);
            if (preservedComponents != null && !preservedComponents.isEmpty()) {
                tag.put("components", preservedComponents.copy());
            }
        }
        return tag;
    }

    private void saveAndClose() {
        CompoundTag result = buildResultTagOrNull();
        if (result == null) return;
        DataResult<?> validation = isRemainder
                ? ComponentCodecBridge.decodeValue(DataComponents.USE_REMAINDER, result, registries)
                : ComponentCodecBridge.decodeValue(DataComponents.USE_COOLDOWN, result, registries);
        if (validation.isError()) {
            errorMessage = "Codec 驗證失敗: " + validation.error().map(DataResult.Error::message).orElse("格式不相符");
            return;
        }
        onSaved.accept(componentId, result);
        onClose();
    }

    private void openRawSnbt() {
        CompoundTag current = buildResultTagOrNull();
        Tag fallback = current != null ? current : (initialTag != null ? initialTag : new CompoundTag());
        this.minecraft.setScreenAndShow(new ComponentEditScreen(parent, registries, false, componentId, SnbtUtils.toCompactSnbt(fallback), onSaved));
    }

    private static String formatFloat(float v) {
        if (v == (long) v) return Long.toString((long) v);
        return String.format(Locale.ROOT, "%.4f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    @Override
    //? if >=26.4 {
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
    //?} else {
    /*public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    *///?}
        graphics.centeredText(this.font, this.title, this.width / 2, 14, 0xFFFFFFFF);
        int leftX = this.width / 2 - Math.min(340, this.width - 40) / 2;
        if (!isRemainder) {
            graphics.text(this.font, "冷卻時間（秒，seconds > 0）:", leftX, 40, 0xFFCCCCCC);
            graphics.text(this.font, "冷卻群組 ID（cooldown_group，選填）:", leftX, 80, 0xFFCCCCCC);
        } else {
            graphics.text(this.font, "返還物品資源 ID (id):", leftX, 40, 0xFFCCCCCC);
            graphics.text(this.font, "返還數量 (count):", leftX, 80, 0xFFCCCCCC);
        }
        if (!errorMessage.isEmpty()) {
            graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 46, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }
}
