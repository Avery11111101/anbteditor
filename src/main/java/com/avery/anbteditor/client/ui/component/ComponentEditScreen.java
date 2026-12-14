package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.RegistryExplorer;
import com.avery.anbteditor.core.SnbtUtils;
import com.mojang.serialization.DataResult;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;

/**
 * 新增或編輯單一 DataComponent 的視窗，提供動態註冊表自動補全與 Codec 反序列化驗證。
 */
public final class ComponentEditScreen extends Screen {

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final boolean addMode;
    private final Identifier initialId;
    private final String initialValue;
    private final BiConsumer<Identifier, Tag> onValidatedSave;

    private EditBox idBox;
    private EditBox valueBox;
    private List<Identifier> suggestions = List.of();
    private String lastAutoDefault = "";
    private String errorMessage = "";

    public ComponentEditScreen(
            Screen parent,
            HolderLookup.Provider registries,
            boolean addMode,
            Identifier initialId,
            String initialValue,
            BiConsumer<Identifier, Tag> onValidatedSave
    ) {
        super(Component.literal(addMode ? "新增物品組件 (Data Component)" : "編輯組件: " + initialId));
        this.parent = parent;
        this.registries = registries;
        this.addMode = addMode;
        this.initialId = initialId;
        this.initialValue = initialValue;
        this.onValidatedSave = onValidatedSave;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int boxW = Math.min(480, this.width - 40);
        int leftX = centerX - boxW / 2;
        int y = 52;

        if (addMode) {
            idBox = new EditBox(this.font, leftX, y, boxW, 20, Component.literal("Component ID"));
            idBox.setMaxLength(256);
            idBox.setValue(initialId != null ? initialId.toString() : "");
            idBox.setHint(Component.literal("輸入組件 ID，如 minecraft:custom_data 或 custom_name"));
            idBox.setResponder(text -> {
                suggestions = RegistryExplorer.suggestComponentIds(text, 6);
                autoFillDefaultIfApplicable(text);
            });
            suggestions = RegistryExplorer.suggestComponentIds(idBox.getValue(), 6);
            addRenderableWidget(idBox);
            y += 28;
        }

        valueBox = new EditBox(this.font, leftX, y, boxW, 20, Component.literal("Component SNBT"));
        valueBox.setMaxLength(32767);
        String startVal = initialValue != null ? initialValue : "";
        if (startVal.isEmpty() && initialId != null) {
            startVal = defaultSnbtForComponent(initialId);
            lastAutoDefault = startVal;
        }
        valueBox.setValue(startVal);
        valueBox.setHint(Component.literal("輸入符合該組件 Codec 的 SNBT 值"));
        addRenderableWidget(valueBox);
        y += 32;

        addRenderableWidget(Button.builder(Component.literal("驗證並套用"), btn -> tryApply())
                .bounds(leftX, y, 120, 20).build());
        if (addMode) {
            addRenderableWidget(Button.builder(Component.literal("視覺化編輯"), btn -> openVisualEditor())
                    .bounds(leftX + 126, y, 110, 20).build());
            addRenderableWidget(Button.builder(Component.literal("取消"), btn -> onClose())
                    .bounds(leftX + 242, y, 80, 20).build());
        } else {
            addRenderableWidget(Button.builder(Component.literal("取消"), btn -> onClose())
                    .bounds(leftX + 130, y, 100, 20).build());
        }
    }

    private void openVisualEditor() {
        String idText = idBox.getValue().trim();
        Identifier id = Identifier.tryParse(idText.contains(":") ? idText : "minecraft:" + idText);
        if (id == null || RegistryExplorer.findComponentType(id).isEmpty()) {
            errorMessage = "找不到組件: " + idText;
            return;
        }
        ComponentEditorRouter.openEditor(parent, ItemStack.EMPTY, registries, id, null, onValidatedSave);
    }

    private void tryApply() {
        String idText = addMode ? idBox.getValue().trim() : initialId.toString();
        Identifier id = Identifier.tryParse(idText.contains(":") ? idText : "minecraft:" + idText);
        if (id == null) {
            errorMessage = "無效的 Identifier: " + idText;
            return;
        }
        Optional<DataComponentType<?>> typeOpt = RegistryExplorer.findComponentType(id);
        if (typeOpt.isEmpty()) {
            errorMessage = "註冊表中找不到組件: " + id;
            return;
        }
        Tag parsedTag;
        try {
            parsedTag = SnbtUtils.parseTag(valueBox.getValue());
        } catch (Exception e) {
            errorMessage = "SNBT 語法錯誤: " + e.getMessage();
            return;
        }
        DataResult<?> validation = ComponentCodecBridge.decodeValue(typeOpt.get(), parsedTag, registries);
        if (validation.isError()) {
            errorMessage = "Codec 驗證失敗: " + validation.error().map(DataResult.Error::message).orElse("格式不相符");
            return;
        }
        onValidatedSave.accept(id, parsedTag);
        onClose();
    }

    private void autoFillDefaultIfApplicable(String idText) {
        if (valueBox == null) return;
        String trimmed = idText.trim();
        if (trimmed.isEmpty()) return;
        Identifier id = Identifier.tryParse(trimmed.contains(":") ? trimmed : "minecraft:" + trimmed);
        if (id == null || RegistryExplorer.findComponentType(id).isEmpty()) return;

        String currentVal = valueBox.getValue();
        if (currentVal.isEmpty() || currentVal.equals(lastAutoDefault)) {
            String def = defaultSnbtForComponent(id);
            if (!def.isEmpty()) {
                valueBox.setValue(def);
                lastAutoDefault = def;
            }
        }
    }

    private static String defaultSnbtForComponent(Identifier id) {
        if (!"minecraft".equals(id.getNamespace())) {
            return "{}";
        }
        return switch (id.getPath()) {
            case "repair_cost", "damage", "ominous_bottle_amplifier" -> "0";
            case "max_stack_size" -> "64";
            case "max_damage" -> "100";
            case "enchantment_glint_override", "intangible_projectile" -> "true";
            case "unbreakable", "creative_slot_lock", "hide_additional_tooltip", "hide_tooltip", "custom_data" -> "{}";
            case "rarity" -> "\"rare\"";
            case "custom_name", "item_name" -> "\"自訂名稱\"";
            case "lore" -> "[\"說明文字\"]";
            case "enchantments", "stored_enchantments" -> "{}";
            case "attribute_modifiers", "dyed_color" -> "{}";
            case "custom_model_data" -> "{floats:[1.0f]}";
            case "food" -> "{nutrition:4,saturation:2.4f}";
            case "damage_resistant" -> "{types:\"#minecraft:is_fire\"}";
            case "consumable" -> "{consume_seconds:1.6f}";
            case "equippable" -> "{slot:\"head\"}";
            case "tool" -> "{rules:[]}";
            default -> "{}";
        };
    }

    @Override
    //? if >=26.4 {
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
    //?} else {
    /*public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    *///?}
        graphics.centeredText(this.font, this.title, this.width / 2, 20, 0xFFFFFFFF);
        if (addMode && !suggestions.isEmpty()) {
            int y = 148;
            graphics.text(this.font, "動態註冊表建議 (DATA_COMPONENT_TYPE):", 24, y, 0xFFAAAAAA);
            for (int i = 0; i < suggestions.size(); i++) {
                graphics.text(this.font, " • " + TranslationHelper.componentDisplayName(suggestions.get(i)), 28, y + 12 + i * 11, 0xFF55FFFF);
            }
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
