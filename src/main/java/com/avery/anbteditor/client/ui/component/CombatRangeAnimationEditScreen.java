package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import com.mojang.serialization.DataResult;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.function.BiConsumer;

/**
 * 攻擊距離、動能武器、穿刺武器與揮動動畫視覺化編輯器：
 * 支援 minecraft:attack_range、minecraft:kinetic_weapon、minecraft:piercing_weapon、
 * minecraft:attack_animation、minecraft:interact_animation。
 */
public final class CombatRangeAnimationEditScreen extends Screen {

    private enum Mode {
        ATTACK_RANGE, KINETIC_WEAPON, PIERCING_WEAPON, ATTACK_ANIMATION, INTERACT_ANIMATION
    }

    private static final List<String> SWING_TYPES = List.of("whack", "stab", "none");
    private static final List<String> SWING_LABELS = List.of("揮砍 (whack)", "刺擊 (stab)", "無 (none)");

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final Mode mode;

    // ATTACK_RANGE
    private String minReachText = "0", maxReachText = "3", hitboxMarginText = "0.3", mobFactorText = "1";
    // KINETIC_WEAPON
    private String delayTicksText = "0", forwardMovementText = "0", damageMultiplierText = "1";
    // PIERCING_WEAPON
    private boolean dealsKnockback = true, dismounts = false;
    private String soundText = "", hitSoundText = "";
    // SWING ANIMATION
    private int swingTypeIdx = 0;
    private String durationText = "6";

    private EditBox boxA, boxB, boxC, boxD;
    private String errorMessage = "";

    public CombatRangeAnimationEditScreen(
            Screen parent, HolderLookup.Provider registries, Identifier componentId,
            Tag initialTag, BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("戰鬥/距離/動畫編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.initialTag = initialTag;
        this.onSaved = onSaved;
        this.mode = switch (componentId.getPath()) {
            case "kinetic_weapon" -> Mode.KINETIC_WEAPON;
            case "piercing_weapon" -> Mode.PIERCING_WEAPON;
            case "attack_animation" -> Mode.ATTACK_ANIMATION;
            case "interact_animation" -> Mode.INTERACT_ANIMATION;
            default -> Mode.ATTACK_RANGE;
        };
        loadInitialTag();
    }

    private void loadInitialTag() {
        if (!(initialTag instanceof CompoundTag ct)) return;
        switch (mode) {
            case ATTACK_RANGE -> {
                float minVal = ct.getFloat("min_reach").orElseGet(() -> ct.getFloatOr("min_range", 0.0f));
                float maxVal = ct.getFloat("max_reach").orElseGet(() -> ct.getFloatOr("max_range", 3.0f));
                minReachText = ComponentUiHelper.formatFloat(minVal);
                maxReachText = ComponentUiHelper.formatFloat(maxVal);
                hitboxMarginText = ComponentUiHelper.formatFloat(ct.getFloatOr("hitbox_margin", 0.3f));
                mobFactorText = ComponentUiHelper.formatFloat(ct.getFloatOr("mob_factor", 1.0f));
            }
            case KINETIC_WEAPON -> {
                delayTicksText = String.valueOf(ct.getIntOr("delay_ticks", 0));
                forwardMovementText = ComponentUiHelper.formatFloat(ct.getFloatOr("forward_movement", 0.0f));
                damageMultiplierText = ComponentUiHelper.formatFloat(ct.getFloatOr("damage_multiplier", 1.0f));
            }
            case PIERCING_WEAPON -> {
                dealsKnockback = ct.getBooleanOr("deals_knockback", true);
                dismounts = ct.getBooleanOr("dismounts", false);
                soundText = ComponentUiHelper.readSoundText(ct, "sound");
                hitSoundText = ComponentUiHelper.readSoundText(ct, "hit_sound");
            }
            case ATTACK_ANIMATION, INTERACT_ANIMATION -> {
                int idx = SWING_TYPES.indexOf(ct.getStringOr("type", "whack"));
                swingTypeIdx = idx >= 0 ? idx : 0;
                durationText = String.valueOf(ct.getIntOr("duration", 6));
            }
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2;
        int boxW = Math.min(350, this.width - 36);
        int leftX = centerX - boxW / 2;
        int half = (boxW - 8) / 2;

        switch (mode) {
            case ATTACK_RANGE -> {
                boxA = ComponentUiHelper.makeBox(font, this::addRenderableWidget, leftX, 50, half, 20,
                        "最小距離", minReachText, "0.0 ~ 64.0", v -> { minReachText = v; errorMessage = ""; });
                boxB = ComponentUiHelper.makeBox(font, this::addRenderableWidget, leftX + half + 8, 50, half, 20,
                        "最大距離", maxReachText, "0.0 ~ 64.0 (預設 3.0)", v -> { maxReachText = v; errorMessage = ""; });
                boxC = ComponentUiHelper.makeBox(font, this::addRenderableWidget, leftX, 92, half, 20,
                        "碰撞箱容差", hitboxMarginText, "0.0 ~ 1.0 (預設 0.3)", v -> { hitboxMarginText = v; errorMessage = ""; });
                boxD = ComponentUiHelper.makeBox(font, this::addRenderableWidget, leftX + half + 8, 92, half, 20,
                        "生物倍率", mobFactorText, "0.0 ~ 2.0 (預設 1.0)", v -> { mobFactorText = v; errorMessage = ""; });
            }
            case KINETIC_WEAPON -> {
                boxA = ComponentUiHelper.makeBox(font, this::addRenderableWidget, leftX, 50, boxW, 20,
                        "啟動延遲 Ticks", delayTicksText, "非負整數 (預設 0)", v -> { delayTicksText = v; errorMessage = ""; });
                boxB = ComponentUiHelper.makeBox(font, this::addRenderableWidget, leftX, 92, half, 20,
                        "前衝位移", forwardMovementText, "浮點數 (預設 0.0)", v -> { forwardMovementText = v; errorMessage = ""; });
                boxC = ComponentUiHelper.makeBox(font, this::addRenderableWidget, leftX + half + 8, 92, half, 20,
                        "速度傷害倍率", damageMultiplierText, "浮點數 (預設 1.0)", v -> { damageMultiplierText = v; errorMessage = ""; });
            }
            case PIERCING_WEAPON -> {
                ComponentUiHelper.addToggle(this::addRenderableWidget, leftX, 46, half, 20,
                        "造成擊退", () -> dealsKnockback, v -> dealsKnockback = v);
                ComponentUiHelper.addToggle(this::addRenderableWidget, leftX + half + 8, 46, half, 20,
                        "使目標下馬", () -> dismounts, v -> dismounts = v);
                boxA = ComponentUiHelper.makeBox(font, this::addRenderableWidget, leftX, 86, boxW, 20,
                        "揮動音效 ID", soundText, "選填，如 minecraft:item.spear.use", v -> { soundText = v; errorMessage = ""; });
                boxB = ComponentUiHelper.makeBox(font, this::addRenderableWidget, leftX, 126, boxW, 20,
                        "命中音效 ID", hitSoundText, "選填，如 minecraft:item.spear.hit", v -> { hitSoundText = v; errorMessage = ""; });
            }
            case ATTACK_ANIMATION, INTERACT_ANIMATION -> {
                ComponentUiHelper.addBtn(this::addRenderableWidget, leftX, 50, boxW, 20,
                        "動畫類型: " + SWING_LABELS.get(swingTypeIdx), btn -> {
                            swingTypeIdx = (swingTypeIdx + 1) % SWING_TYPES.size();
                            btn.setMessage(Component.literal("動畫類型: " + SWING_LABELS.get(swingTypeIdx)));
                        });
                ComponentUiHelper.addBtn(this::addRenderableWidget, leftX, 92, 34, 20, "-1", b -> adjustDuration(-1));
                boxA = ComponentUiHelper.makeBox(font, this::addRenderableWidget, leftX + 38, 92, 110, 20,
                        "動畫持續 Ticks", durationText, "非負整數 (預設 6)", v -> { durationText = v; errorMessage = ""; });
                ComponentUiHelper.addBtn(this::addRenderableWidget, leftX + 152, 92, 34, 20, "+1", b -> adjustDuration(1));
            }
        }

        ComponentUiHelper.addBottomBar(this::addRenderableWidget, centerX, this.height - 26,
                this::saveAndClose, this::onClose, this::openRawSnbt);
    }

    private void adjustDuration(int delta) {
        int cur = 6;
        try { cur = Integer.parseInt(boxA.getValue().trim()); } catch (NumberFormatException ignored) { }
        boxA.setValue(String.valueOf(Math.max(0, cur + delta)));
    }

    private CompoundTag buildResultTagOrNull() {
        CompoundTag tag = new CompoundTag();
        try {
            switch (mode) {
                case ATTACK_RANGE -> {
                    float minR = parseRange(boxA.getValue(), "最小距離 (min_reach)", 0.0f, 64.0f);
                    float maxR = parseRange(boxB.getValue(), "最大距離 (max_reach)", 0.0f, 64.0f);
                    float margin = parseRange(boxC.getValue(), "碰撞箱容差 (hitbox_margin)", 0.0f, 1.0f);
                    float mob = parseRange(boxD.getValue(), "生物倍率 (mob_factor)", 0.0f, 2.0f);
                    tag.putFloat("min_reach", minR);
                    tag.putFloat("max_reach", maxR);
                    tag.putFloat("hitbox_margin", margin);
                    tag.putFloat("mob_factor", mob);
                    if (initialTag instanceof CompoundTag src) {
                        ComponentUiHelper.copyIfPresent(src, tag, "min_creative_reach", "max_creative_reach");
                    }
                }
                case KINETIC_WEAPON -> {
                    tag.putInt("delay_ticks", ComponentUiHelper.parseNonNegativeInt(boxA.getValue(), "延遲 Ticks"));
                    tag.putFloat("forward_movement", ComponentUiHelper.parseFiniteFloat(boxB.getValue(), "前衝位移"));
                    tag.putFloat("damage_multiplier", ComponentUiHelper.parseFiniteFloat(boxC.getValue(), "傷害倍率"));
                    if (initialTag instanceof CompoundTag src) {
                        ComponentUiHelper.copyIfPresent(src, tag,
                                "contact_cooldown_ticks", "dismount_conditions", "knockback_conditions",
                                "damage_conditions", "sound", "hit_sound");
                    }
                }
                case PIERCING_WEAPON -> {
                    tag.putBoolean("deals_knockback", dealsKnockback);
                    tag.putBoolean("dismounts", dismounts);
                    ComponentUiHelper.writeOptionalIdentifier(tag, "sound", boxA.getValue(), "揮動音效");
                    ComponentUiHelper.writeOptionalIdentifier(tag, "hit_sound", boxB.getValue(), "命中音效");
                }
                case ATTACK_ANIMATION, INTERACT_ANIMATION -> {
                    tag.putString("type", SWING_TYPES.get(swingTypeIdx));
                    tag.putInt("duration", ComponentUiHelper.parseNonNegativeInt(boxA.getValue(), "持續 Ticks"));
                }
            }
            return tag;
        } catch (IllegalArgumentException e) {
            errorMessage = e.getMessage();
            return null;
        }
    }

    private static float parseRange(String raw, String label, float min, float max) {
        float val = ComponentUiHelper.parseFiniteFloat(raw, label);
        if (val < min || val > max) {
            throw new IllegalArgumentException(label + " 須介於 " + ComponentUiHelper.formatFloat(min) + " 至 " + ComponentUiHelper.formatFloat(max));
        }
        return val;
    }

    private void saveAndClose() {
        CompoundTag result = buildResultTagOrNull();
        if (result == null) return;
        DataComponentType<?> type = switch (mode) {
            case ATTACK_RANGE -> DataComponents.ATTACK_RANGE;
            case KINETIC_WEAPON -> DataComponents.KINETIC_WEAPON;
            case PIERCING_WEAPON -> DataComponents.PIERCING_WEAPON;
            case ATTACK_ANIMATION -> DataComponents.ATTACK_ANIMATION;
            case INTERACT_ANIMATION -> DataComponents.INTERACT_ANIMATION;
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

    @Override
    //? if >=26.4 {
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
    //?} else {
    /*public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    *///?}
        graphics.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
        int boxW = Math.min(350, this.width - 36);
        int leftX = this.width / 2 - boxW / 2;
        int half = (boxW - 8) / 2;
        switch (mode) {
            case ATTACK_RANGE -> {
                graphics.text(this.font, "最小攻擊距離 (min_reach):", leftX, 38, 0xFFCCCCCC);
                graphics.text(this.font, "最大攻擊距離 (max_reach):", leftX + half + 8, 38, 0xFFCCCCCC);
                graphics.text(this.font, "碰撞箱容差 (hitbox_margin):", leftX, 80, 0xFFCCCCCC);
                graphics.text(this.font, "生物距離倍率 (mob_factor):", leftX + half + 8, 80, 0xFFCCCCCC);
            }
            case KINETIC_WEAPON -> {
                graphics.text(this.font, "啟動延遲 Ticks (delay_ticks):", leftX, 38, 0xFFCCCCCC);
                graphics.text(this.font, "前衝位移 (forward_movement):", leftX, 80, 0xFFCCCCCC);
                graphics.text(this.font, "傷害倍率 (damage_multiplier):", leftX + half + 8, 80, 0xFFCCCCCC);
            }
            case PIERCING_WEAPON -> {
                graphics.text(this.font, "揮動音效 ID (sound，選填):", leftX, 74, 0xFFCCCCCC);
                graphics.text(this.font, "命中音效 ID (hit_sound，選填):", leftX, 114, 0xFFCCCCCC);
            }
            case ATTACK_ANIMATION, INTERACT_ANIMATION -> {
                graphics.text(this.font, "揮動動畫類型 (type):", leftX, 38, 0xFFCCCCCC);
                graphics.text(this.font, "動畫持續 Ticks (duration):", leftX, 80, 0xFFCCCCCC);
            }
        }
        if (!errorMessage.isEmpty()) {
            graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 44, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }
}
