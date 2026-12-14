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
    private static final Identifier GLINT_OVERRIDE = Identifier.withDefaultNamespace("enchantment_glint_override");
    private static final Identifier TOOLTIP_DISPLAY = Identifier.withDefaultNamespace("tooltip_display");
    private static final Identifier DAMAGE_RESISTANT = Identifier.withDefaultNamespace("damage_resistant");

    private static Set<Identifier> mcSet(String... paths) {
        return java.util.Arrays.stream(paths)
                .map(Identifier::withDefaultNamespace)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private static final Set<Identifier> UNIT_COMPONENTS = mcSet(
            "unbreakable", "glider", "intangible_projectile", "creative_slot_lock"
    );

    private static final Set<Identifier> INT_COMPONENTS = mcSet(
            "damage", "max_damage", "max_stack_size", "repair_cost",
            "ominous_bottle_amplifier", "enchantable", "map_id"
    );

    private static final Set<Identifier> IDENTIFIER_COMPONENTS = mcSet(
            "item_model", "tooltip_style", "break_sound", "note_block_sound",
            "damage_type", "block_transformer", "provides_trim_material",
            "provides_banner_patterns", "provides_pottery_pattern",
            "instrument", "jukebox_playable"
    );

    private static final Set<Identifier> COLOR_COMPONENTS = mcSet("dyed_color", "map_color");
    private static final Set<Identifier> FLOAT_COMPONENTS = mcSet("potion_duration_scale", "minimum_attack_charge");
    private static final Set<Identifier> POTION_EFFECT_COMPONENTS = mcSet("potion_contents", "suspicious_stew_effects");
    private static final Set<Identifier> FOOD_CONSUMABLE_COMPONENTS = mcSet("food", "consumable", "use_effects", "death_protection");
    private static final Set<Identifier> COOLDOWN_REMAINDER_COMPONENTS = mcSet("use_cooldown", "use_remainder");
    private static final Set<Identifier> TOOL_WEAPON_COMPONENTS = mcSet("tool", "weapon", "blocks_attacks");
    private static final Set<Identifier> EQUIPPABLE_REPAIR_COMPONENTS = mcSet("equippable", "repairable");
    private static final Set<Identifier> COMBAT_RANGE_ANIMATION_COMPONENTS = mcSet(
            "attack_range", "kinetic_weapon", "piercing_weapon", "attack_animation", "interact_animation"
    );
    private static final Set<Identifier> BLOCK_PREDICATE_COMPONENTS = mcSet(
            "can_place_on", "can_break", "block_state", "debug_stick_state", "lock"
    );
    private static final Set<Identifier> TRIM_PROFILE_COMPONENTS = mcSet("trim", "profile");
    private static final Set<Identifier> BANNER_POTTERY_COMPONENTS = mcSet("banner_patterns", "base_color", "dye", "pot_decorations");
    private static final Set<Identifier> CONTAINER_LOOT_COMPONENTS = mcSet("container", "bundle_contents", "charged_projectiles", "container_loot");
    private static final Set<Identifier> BOOK_CONTENT_COMPONENTS = mcSet("writable_book_content", "written_book_content");
    private static final Set<Identifier> EMBEDDED_NBT_COMPONENTS = mcSet(
            "entity_data", "bucket_entity_data", "block_entity_data", "bees", "sulfur_cube_content"
    );
    private static final Set<Identifier> FIREWORK_COMPONENTS = mcSet("firework_explosion", "fireworks");
    private static final Set<Identifier> MAP_TRACKER_COMPONENTS = mcSet("map_decorations", "map_post_processing", "lodestone_tracker");
    private static final Set<Identifier> MISC_VARIANT_COMPONENTS = mcSet(
            "recipes", "compostable", "cooking_fuel", "brewing_fuel",
            "additional_trade_cost", "villager_food", "dispense_behavior",
            "axolotl/variant", "cat/variant", "cat/sound_variant", "cat/collar",
            "chicken/variant", "chicken/sound_variant", "cow/variant", "cow/sound_variant",
            "fox/variant", "frog/variant", "horse/variant", "llama/variant",
            "mooshroom/variant", "painting/variant", "parrot/variant",
            "pig/variant", "pig/sound_variant", "rabbit/variant", "salmon/size",
            "sheep/color", "shulker/color",
            "tropical_fish/pattern", "tropical_fish/base_color", "tropical_fish/pattern_color",
            "villager/variant", "wolf/variant", "wolf/sound_variant", "wolf/collar"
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

        if (UNIT_COMPONENTS.contains(id)) {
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

        if (IDENTIFIER_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new SimpleValueComponentEditScreen(
                    parent, registries, id, SimpleValueComponentEditScreen.Mode.IDENTIFIER,
                    existingValue, onSaved
            ));
            return;
        }

        if (COLOR_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new ColorComponentEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (id.equals(TOOLTIP_DISPLAY)) {
            mc.setScreenAndShow(new TooltipDisplayEditScreen(
                    parent, workingStack, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (id.equals(DAMAGE_RESISTANT)) {
            mc.setScreenAndShow(new DamageResistantEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (FLOAT_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new SimpleValueComponentEditScreen(
                    parent, registries, id, SimpleValueComponentEditScreen.Mode.FLOAT,
                    existingValue, onSaved
            ));
            return;
        }

        if (POTION_EFFECT_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new PotionContentsEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (FOOD_CONSUMABLE_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new FoodConsumableEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (COOLDOWN_REMAINDER_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new UseCooldownRemainderEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (TOOL_WEAPON_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new ToolWeaponEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (EQUIPPABLE_REPAIR_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new EquippableRepairEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (COMBAT_RANGE_ANIMATION_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new CombatRangeAnimationEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (BLOCK_PREDICATE_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new BlockPredicateEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (TRIM_PROFILE_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new TrimProfileEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (BANNER_POTTERY_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new BannerPotteryEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (CONTAINER_LOOT_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new ContainerLootEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (BOOK_CONTENT_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new BookContentEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (EMBEDDED_NBT_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new EmbeddedNbtDataEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (FIREWORK_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new FireworksEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (MAP_TRACKER_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new MapTrackerEditScreen(
                    parent, registries, id, existingValue, onSaved
            ));
            return;
        }

        if (MISC_VARIANT_COMPONENTS.contains(id)) {
            mc.setScreenAndShow(new MiscVariantEditScreen(
                    parent, registries, id, existingValue, onSaved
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
