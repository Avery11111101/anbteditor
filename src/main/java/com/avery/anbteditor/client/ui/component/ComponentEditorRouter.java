package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * 根據 DataComponentType 識別碼自動分派至對應的視覺化編輯器，若無專屬視窗則退回 SNBT 編輯器。
 */
public final class ComponentEditorRouter {

    private static final Identifier ENCHANTMENTS = Identifier.withDefaultNamespace("enchantments");
    private static final Identifier STORED_ENCHANTMENTS = Identifier.withDefaultNamespace("stored_enchantments");
    private static final Identifier ATTRIBUTE_MODIFIERS = Identifier.withDefaultNamespace("attribute_modifiers");
    private static final Identifier CUSTOM_NAME = Identifier.withDefaultNamespace("custom_name");
    private static final Identifier ITEM_NAME = Identifier.withDefaultNamespace("item_name");
    private static final Identifier LORE = Identifier.withDefaultNamespace("lore");
    private static final Identifier UNBREAKABLE = Identifier.withDefaultNamespace("unbreakable");
    private static final Identifier GLINT_OVERRIDE = Identifier.withDefaultNamespace("enchantment_glint_override");

    private static final Set<Identifier> INT_COMPONENTS = Set.of(
            Identifier.withDefaultNamespace("damage"),
            Identifier.withDefaultNamespace("max_damage"),
            Identifier.withDefaultNamespace("max_stack_size"),
            Identifier.withDefaultNamespace("repair_cost"),
            Identifier.withDefaultNamespace("ominous_bottle_amplifier")
    );

    private ComponentEditorRouter() {
    }

    public static void openEditor(
            Screen parent,
            ItemStack workingStack,
            HolderLookup.Provider registries,
            Identifier id,
            Tag existingValue,
            BiConsumer<Identifier, Tag> onSaved
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (id.equals(ENCHANTMENTS) || id.equals(STORED_ENCHANTMENTS)) {
            ItemEnchantments initial = decodeOrDefault(
                    ComponentCodecBridge.decodeValue(DataComponents.ENCHANTMENTS, existingValue, registries).result(),
                    ItemEnchantments.EMPTY
            );
            mc.setScreenAndShow(new EnchantmentEditScreen(parent, registries, id, initial, onSaved));
            return;
        }

        if (id.equals(ATTRIBUTE_MODIFIERS)) {
            ItemAttributeModifiers initial = decodeOrDefault(
                    ComponentCodecBridge.decodeValue(DataComponents.ATTRIBUTE_MODIFIERS, existingValue, registries).result(),
                    ItemAttributeModifiers.EMPTY
            );
            mc.setScreenAndShow(new AttributeModifiersEditScreen(parent, registries, id, initial, onSaved));
            return;
        }

        if (id.equals(CUSTOM_NAME) || id.equals(ITEM_NAME)) {
            Component initial = decodeOrDefault(
                    ComponentCodecBridge.decodeValue(DataComponents.CUSTOM_NAME, existingValue, registries).result(),
                    Component.empty()
            );
            mc.setScreenAndShow(new TextComponentEditScreen(parent, registries, id, initial, null, onSaved));
            return;
        }

        if (id.equals(LORE)) {
            ItemLore initial = decodeOrDefault(
                    ComponentCodecBridge.decodeValue(DataComponents.LORE, existingValue, registries).result(),
                    ItemLore.EMPTY
            );
            mc.setScreenAndShow(new TextComponentEditScreen(parent, registries, id, null, initial, onSaved));
            return;
        }

        if (id.equals(UNBREAKABLE)) {
            mc.setScreenAndShow(new SimpleValueComponentEditScreen(
                    parent, registries, id, SimpleValueComponentEditScreen.Mode.UNIT,
                    existingValue != null ? existingValue : new CompoundTag(), onSaved
            ));
            return;
        }

        if (id.equals(GLINT_OVERRIDE)) {
            mc.setScreenAndShow(new SimpleValueComponentEditScreen(
                    parent, registries, id, SimpleValueComponentEditScreen.Mode.BOOLEAN,
                    existingValue, onSaved
            ));
            return;
        }

        if (INT_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new SimpleValueComponentEditScreen(
                    parent, registries, id, SimpleValueComponentEditScreen.Mode.INT,
                    existingValue, onSaved
            ));
            return;
        }

        String raw = existingValue != null ? SnbtUtils.toCompactSnbt(existingValue) : "";
        mc.setScreenAndShow(new ComponentEditScreen(parent, registries, false, id, raw, onSaved));
    }

    public static Optional<Tag> findExistingTag(ItemStack stack, HolderLookup.Provider registries, Identifier id) {
        return ComponentCodecBridge.readComponents(stack, registries).stream()
                .filter(e -> e.id().equals(id))
                .map(ComponentCodecBridge.ComponentEntry::serializedValue)
                .findFirst();
    }

    private static <T> T decodeOrDefault(Optional<T> opt, T fallback) {
        return opt.orElse(fallback);
    }
}
