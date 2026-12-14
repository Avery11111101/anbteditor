package com.avery.anbteditor.client.ui;

import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.List;

/**
 * 提供附魔、屬性、裝備欄位、運算方式與資料組件的在地化中文顯示名稱與摘要。
 */
public final class TranslationHelper {

    private TranslationHelper() {
    }

    public static String enchantmentName(Holder<Enchantment> holder) {
        if (holder == null) {
            return "未知附魔";
        }
        String translated = holder.value().description().getString();
        if (translated != null && !translated.isBlank()) {
            return translated;
        }
        return holder.unwrapKey().map(k -> k.identifier().toString()).orElse("未知附魔");
    }

    public static String attributeName(Holder<Attribute> holder) {
        if (holder == null) {
            return "未知屬性";
        }
        String key = holder.value().getDescriptionId();
        String translated = Component.translatable(key).getString();
        if (translated != null && !translated.equals(key)) {
            return translated;
        }
        return holder.unwrapKey().map(k -> k.identifier().toString()).orElse(key);
    }

    public static String slotName(EquipmentSlotGroup slot) {
        if (slot == null) {
            return "任何";
        }
        String key = "anbteditor.slot." + slot.getSerializedName();
        String val = I18n.get(key);
        return !val.equals(key) ? val : slot.getSerializedName();
    }

    public static String operationName(AttributeModifier.Operation op) {
        if (op == null) {
            return "固定增減";
        }
        String key = "anbteditor.operation." + op.getSerializedName();
        String val = I18n.get(key);
        return !val.equals(key) ? val : op.getSerializedName();
    }

    public static String componentDisplayName(Identifier id) {
        if (id == null) {
            return "";
        }
        String key = "anbteditor.component." + id.getNamespace() + "." + id.getPath();
        String val = I18n.get(key);
        if (!val.equals(key)) {
            return val + " (" + id.getPath() + ")";
        }
        return id.toString();
    }

    /**
     * 產生組件清單的友善中文預覽摘要，讓附魔、屬性、名稱等不再只顯示生硬 SNBT。
     */
    public static String summarizeComponent(
            ComponentCodecBridge.ComponentEntry entry,
            HolderLookup.Provider registries
    ) {
        Identifier id = entry.id();
        if (id.equals(Identifier.withDefaultNamespace("enchantments"))
                || id.equals(Identifier.withDefaultNamespace("stored_enchantments"))) {
            var res = ComponentCodecBridge.decodeValue(DataComponents.ENCHANTMENTS, entry.serializedValue(), registries);
            if (res.result().isPresent()) {
                ItemEnchantments enchants = res.result().get();
                if (enchants.isEmpty()) {
                    return "(無附魔)";
                }
                List<String> parts = new ArrayList<>();
                for (var e : enchants.entrySet()) {
                    parts.add(enchantmentName(e.getKey()) + " " + e.getIntValue());
                }
                return String.join(", ", parts);
            }
        }
        if (id.equals(Identifier.withDefaultNamespace("attribute_modifiers"))) {
            var res = ComponentCodecBridge.decodeValue(DataComponents.ATTRIBUTE_MODIFIERS, entry.serializedValue(), registries);
            if (res.result().isPresent()) {
                ItemAttributeModifiers mods = res.result().get();
                if (mods.modifiers().isEmpty()) {
                    return "(無屬性加成)";
                }
                List<String> parts = new ArrayList<>();
                for (var m : mods.modifiers()) {
                    String valStr = formatModifierAmount(m.modifier().amount(), m.modifier().operation());
                    parts.add("[" + slotName(m.slot()) + "] " + attributeName(m.attribute()) + " " + valStr);
                }
                return String.join(", ", parts);
            }
        }
        if (id.equals(Identifier.withDefaultNamespace("custom_name"))
                || id.equals(Identifier.withDefaultNamespace("item_name"))) {
            var res = ComponentCodecBridge.decodeValue(DataComponents.CUSTOM_NAME, entry.serializedValue(), registries);
            if (res.result().isPresent()) {
                return "\"" + res.result().get().getString() + "\"";
            }
        }
        if (id.equals(Identifier.withDefaultNamespace("lore"))) {
            var res = ComponentCodecBridge.decodeValue(DataComponents.LORE, entry.serializedValue(), registries);
            if (res.result().isPresent()) {
                ItemLore lore = res.result().get();
                return lore.lines().size() + " 行說明文字";
            }
        }
        if (id.equals(Identifier.withDefaultNamespace("unbreakable"))) {
            return "無法破壞 (已啟用)";
        }
        return SnbtUtils.toCompactSnbt(entry.serializedValue());
    }

    public static String formatModifierAmount(double amount, AttributeModifier.Operation op) {
        String sign = amount >= 0 ? "+" : "";
        if (op == AttributeModifier.Operation.ADD_VALUE) {
            return sign + trimDouble(amount);
        }
        return sign + trimDouble(amount * 100.0) + "%";
    }

    public static String trimDouble(double v) {
        if (v == (long) v) {
            return Long.toString((long) v);
        }
        return String.format(java.util.Locale.ROOT, "%.4f", v)
                .replaceAll("0+$", "")
                .replaceAll("\\.$", "");
    }
}
