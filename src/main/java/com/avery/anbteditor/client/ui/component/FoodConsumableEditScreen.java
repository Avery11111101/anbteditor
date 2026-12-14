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
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.component.DeathProtection;

import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * 食物、消耗品、使用效果與防死保護視覺化編輯器：
 * 支援 minecraft:food、minecraft:consumable、minecraft:use_effects、minecraft:death_protection。
 */
public final class FoodConsumableEditScreen extends Screen {

    private enum Mode { FOOD, CONSUMABLE, USE_EFFECTS, DEATH_PROTECTION }

    private static final List<String> ANIMATIONS = List.of(
            "eat", "drink", "block", "bow", "spear", "crossbow", "spyglass", "toot_horn", "brush", "none", "trident", "bundle"
    );
    private static final List<String> CONSUME_SOUNDS = List.of(
            "", "minecraft:entity.generic.eat", "minecraft:entity.generic.drink",
            "minecraft:item.honey_bottle.drink", "minecraft:item.ominous_bottle.dispose", "minecraft:item.totem.use"
    );
    private static final List<String> DEATH_EFFECT_PRESETS = List.of(
            "{type:\"minecraft:clear_all_effects\"}",
            "{type:\"minecraft:teleport_randomly\",diameter:16.0f}",
            "{type:\"minecraft:play_sound\",sound:\"minecraft:item.totem.use\"}",
            "{type:\"minecraft:apply_effects\",effects:[{id:\"minecraft:regeneration\",amplifier:1,duration:200}]}"
    );
    private static final List<String> DEATH_EFFECT_LABELS = List.of(
            "清除全部效果", "隨機傳送 (16m)", "播放音效", "套用藥水效果"
    );

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final Mode mode;

    // FOOD
    private String nutritionText = "4", saturationText = "2.4";
    private boolean canAlwaysEat = false;
    // CONSUMABLE
    private String consumeSecondsText = "1.6", soundText = "";
    private int animIdx = 0, soundPresetIdx = 0;
    private boolean hasConsumeParticles = true;
    private ListTag preservedOnConsumeEffects = null;
    // USE_EFFECTS
    private String speedMultiplierText = "0.2";
    private boolean canSprint = false, interactVibrations = true;
    // DEATH_PROTECTION
    private String deathEffectsSnbt = "[]";
    private int deathPresetIdx = 0;

    private EditBox boxA, boxB, boxC;
    private String errorMessage = "";

    public FoodConsumableEditScreen(
            Screen parent, HolderLookup.Provider registries, Identifier componentId,
            Tag initialTag, BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("食物/消耗品編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.initialTag = initialTag;
        this.onSaved = onSaved;
        this.mode = switch (componentId.getPath()) {
            case "consumable" -> Mode.CONSUMABLE;
            case "use_effects" -> Mode.USE_EFFECTS;
            case "death_protection" -> Mode.DEATH_PROTECTION;
            default -> Mode.FOOD;
        };
        loadInitialTag();
    }

    private void loadInitialTag() {
        if (!(initialTag instanceof CompoundTag ct)) {
            if (mode == Mode.DEATH_PROTECTION) {
                deathEffectsSnbt = encodeTotemEffectsSnbt();
            }
            return;
        }
        switch (mode) {
            case FOOD -> {
                nutritionText = String.valueOf(ct.getIntOr("nutrition", 4));
                saturationText = formatFloat(ct.getFloatOr("saturation", 2.4f));
                canAlwaysEat = ct.getBooleanOr("can_always_eat", false);
            }
            case CONSUMABLE -> {
                consumeSecondsText = formatFloat(ct.getFloatOr("consume_seconds", 1.6f));
                String anim = ct.getStringOr("animation", "eat");
                int idx = ANIMATIONS.indexOf(anim);
                animIdx = idx >= 0 ? idx : 0;
                soundText = ct.getStringOr("sound", "");
                hasConsumeParticles = ct.getBooleanOr("has_consume_particles", true);
                ListTag onConsume = ct.getListOrEmpty("on_consume_effects");
                if (!onConsume.isEmpty()) preservedOnConsumeEffects = onConsume.copy();
            }
            case USE_EFFECTS -> {
                speedMultiplierText = formatFloat(ct.getFloatOr("speed_multiplier", 0.2f));
                canSprint = ct.getBooleanOr("can_sprint", false);
                interactVibrations = ct.getBooleanOr("interact_vibrations", true);
            }
            case DEATH_PROTECTION -> {
                ListTag list = ct.getListOrEmpty("death_effects");
                deathEffectsSnbt = SnbtUtils.toCompactSnbt(list);
            }
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2;
        int boxW = Math.min(340, this.width - 40);
        int leftX = centerX - boxW / 2;
        int y = 46;

        switch (mode) {
            case FOOD -> {
                boxA = makeBox(leftX, y, 120, "飽食度", nutritionText, "整數 (如 4)", v -> nutritionText = v);
                boxB = makeBox(leftX + 132, y, boxW - 132, "飽和度", saturationText, "浮點數 (如 2.4)", v -> saturationText = v);
                addToggle(leftX, y + 34, boxW, "隨時可吃 (can_always_eat)", () -> canAlwaysEat, v -> canAlwaysEat = v);
            }
            case CONSUMABLE -> {
                boxA = makeBox(leftX, y, 120, "消耗秒數", consumeSecondsText, "秒數 (如 1.6)", v -> consumeSecondsText = v);
                addBtn(leftX + 128, y, boxW - 128, 20, "動畫: " + ANIMATIONS.get(animIdx), btn -> {
                    animIdx = (animIdx + 1) % ANIMATIONS.size();
                    btn.setMessage(Component.literal("動畫: " + ANIMATIONS.get(animIdx)));
                });
                boxB = makeBox(leftX, y + 38, boxW - 76, "消耗音效 ID", soundText, "可留空使用預設音效", v -> soundText = v);
                addBtn(leftX + boxW - 72, y + 38, 72, 20, "切換音效", btn -> {
                    soundPresetIdx = (soundPresetIdx + 1) % CONSUME_SOUNDS.size();
                    boxB.setValue(CONSUME_SOUNDS.get(soundPresetIdx));
                });
                addToggle(leftX, y + 66, boxW, "顯示消耗粒子 (has_consume_particles)", () -> hasConsumeParticles, v -> hasConsumeParticles = v);
            }
            case USE_EFFECTS -> {
                boxA = makeBox(leftX, y, boxW, "移動速度倍率", speedMultiplierText, "0.0 ~ 1.0（預設 0.2）", v -> speedMultiplierText = v);
                addToggle(leftX, y + 32, boxW, "使用時可疾跑 (can_sprint)", () -> canSprint, v -> canSprint = v);
                addToggle(leftX, y + 58, boxW, "觸發幽匿震動 (interact_vibrations)", () -> interactVibrations, v -> interactVibrations = v);
            }
            case DEATH_PROTECTION -> {
                boxC = makeBox(leftX, y, boxW, "death_effects (SNBT 清單)", deathEffectsSnbt, "[{type:\"minecraft:clear_all_effects\"}]", v -> deathEffectsSnbt = v);
                boxC.setMaxLength(16384);
                int half = (boxW - 6) / 2;
                addBtn(leftX, y + 30, half, 20, "套用不死圖騰預設", b -> boxC.setValue(encodeTotemEffectsSnbt()));
                addBtn(leftX + half + 6, y + 30, half, 20, "清空死亡效果 ([])", b -> boxC.setValue("[]"));
                addBtn(leftX, y + 56, boxW - 92, 20, "預設項: " + DEATH_EFFECT_LABELS.get(deathPresetIdx), b -> {
                    deathPresetIdx = (deathPresetIdx + 1) % DEATH_EFFECT_PRESETS.size();
                    b.setMessage(Component.literal("預設項: " + DEATH_EFFECT_LABELS.get(deathPresetIdx)));
                });
                addBtn(leftX + boxW - 88, y + 56, 88, 20, "+ 加入至清單", b -> appendDeathEffectPreset());
            }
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

    private void addToggle(int x, int y, int w, String label, BooleanSupplier getter, Consumer<Boolean> setter) {
        addBtn(x, y, w, 20, label + ": " + (getter.getAsBoolean() ? "§a開啟" : "§7關閉"), btn -> {
            boolean next = !getter.getAsBoolean();
            setter.accept(next);
            btn.setMessage(Component.literal(label + ": " + (next ? "§a開啟" : "§7關閉")));
        });
    }

    private String encodeTotemEffectsSnbt() {
        var res = DeathProtection.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), DeathProtection.TOTEM_OF_UNDYING).result();
        if (res.isPresent() && res.get() instanceof CompoundTag ct) {
            return SnbtUtils.toCompactSnbt(ct.getListOrEmpty("death_effects"));
        }
        return "[{type:\"minecraft:clear_all_effects\"}]";
    }

    private void appendDeathEffectPreset() {
        try {
            Tag parsed = SnbtUtils.parseTag(boxC.getValue());
            if (!(parsed instanceof ListTag list)) {
                errorMessage = "death_effects 必須是 SNBT 清單 [...]";
                return;
            }
            list.add(SnbtUtils.parseTag(DEATH_EFFECT_PRESETS.get(deathPresetIdx)));
            boxC.setValue(SnbtUtils.toCompactSnbt(list));
            errorMessage = "";
        } catch (Exception e) {
            errorMessage = "無法解析目前的 death_effects SNBT: " + e.getMessage();
        }
    }

    private Float parseFiniteFloat(EditBox box, String msg) {
        try {
            float v = Float.parseFloat(box.getValue().trim());
            if (Float.isNaN(v) || Float.isInfinite(v)) { errorMessage = msg; return null; }
            return v;
        } catch (NumberFormatException e) { errorMessage = msg; return null; }
    }

    private CompoundTag buildResultTagOrNull() {
        CompoundTag tag = new CompoundTag();
        switch (mode) {
            case FOOD -> {
                int nutrition;
                try { nutrition = Integer.parseInt(boxA.getValue().trim()); }
                catch (NumberFormatException e) { errorMessage = "飽食度須為非負整數"; return null; }
                Float saturation = parseFiniteFloat(boxB, "飽和度須為有效浮點數");
                if (nutrition < 0) { errorMessage = "飽食度須為非負整數"; return null; }
                if (saturation == null) return null;
                tag.putInt("nutrition", nutrition);
                tag.putFloat("saturation", saturation);
                tag.putBoolean("can_always_eat", canAlwaysEat);
            }
            case CONSUMABLE -> {
                Float sec = parseFiniteFloat(boxA, "消耗秒數必須為非負浮點數");
                if (sec == null || sec < 0) { errorMessage = "消耗秒數必須為非負浮點數"; return null; }
                tag.putFloat("consume_seconds", sec);
                tag.putString("animation", ANIMATIONS.get(animIdx));
                String rawSound = boxB.getValue().trim();
                if (!rawSound.isEmpty()) {
                    Identifier sid = Identifier.tryParse(rawSound);
                    if (sid == null) { errorMessage = "無效的音效資源 ID: " + rawSound; return null; }
                    tag.putString("sound", sid.toString());
                }
                tag.putBoolean("has_consume_particles", hasConsumeParticles);
                if (preservedOnConsumeEffects != null && !preservedOnConsumeEffects.isEmpty()) {
                    tag.put("on_consume_effects", preservedOnConsumeEffects.copy());
                }
            }
            case USE_EFFECTS -> {
                Float mult = parseFiniteFloat(boxA, "速度倍率須介於 0.0 至 1.0 之間");
                if (mult == null || mult < 0.0f || mult > 1.0f) { errorMessage = "速度倍率須介於 0.0 至 1.0 之間"; return null; }
                tag.putFloat("speed_multiplier", mult);
                tag.putBoolean("can_sprint", canSprint);
                tag.putBoolean("interact_vibrations", interactVibrations);
            }
            case DEATH_PROTECTION -> {
                try {
                    if (!(SnbtUtils.parseTag(boxC.getValue()) instanceof ListTag list)) {
                        errorMessage = "death_effects 必須是 SNBT 清單 [...]";
                        return null;
                    }
                    tag.put("death_effects", list);
                } catch (Exception e) { errorMessage = "death_effects SNBT 語法錯誤: " + e.getMessage(); return null; }
            }
        }
        return tag;
    }

    private void saveAndClose() {
        CompoundTag result = buildResultTagOrNull();
        if (result == null) return;
        DataComponentType<?> type = switch (mode) {
            case FOOD -> DataComponents.FOOD;
            case CONSUMABLE -> DataComponents.CONSUMABLE;
            case USE_EFFECTS -> DataComponents.USE_EFFECTS;
            case DEATH_PROTECTION -> DataComponents.DEATH_PROTECTION;
        };
        DataResult<?> validation = ComponentCodecBridge.decodeValue(type, result, registries);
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
        graphics.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
        int leftX = this.width / 2 - Math.min(340, this.width - 40) / 2;
        switch (mode) {
            case FOOD -> {
                graphics.text(this.font, "飽食度 (nutrition):", leftX, 34, 0xFFCCCCCC);
                graphics.text(this.font, "飽和度 (saturation):", leftX + 132, 34, 0xFFCCCCCC);
            }
            case CONSUMABLE -> {
                graphics.text(this.font, "消耗秒數 / 使用動畫:", leftX, 34, 0xFFCCCCCC);
                graphics.text(this.font, "音效 ID (sound，可留空):", leftX, 72, 0xFFCCCCCC);
            }
            case USE_EFFECTS -> graphics.text(this.font, "使用時移動速度倍率 (speed_multiplier, 0.0~1.0):", leftX, 34, 0xFFCCCCCC);
            case DEATH_PROTECTION -> graphics.text(this.font, "死亡觸發效果清單 (death_effects SNBT):", leftX, 34, 0xFFCCCCCC);
        }
        if (!errorMessage.isEmpty()) {
            graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 46, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }
}
