package com.avery.anbteditor.client.ui.component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 1.21.5+ 生物變體與顏色組件常用選項預設對照表。
 */
final class MobVariantPresets {

    private static final List<String> DYE_COLORS = List.of(
            "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black");
    private static final List<String> CLIMATE_VARIANTS = List.of(
            "minecraft:temperate", "minecraft:warm", "minecraft:cold");
    private static final Map<String, List<String>> PRESETS = buildPresets();

    private MobVariantPresets() {
    }

    static boolean contains(String path) {
        return PRESETS.containsKey(path);
    }

    static List<String> get(String path) {
        return PRESETS.getOrDefault(path, List.of());
    }

    private static Map<String, List<String>> buildPresets() {
        Map<String, List<String>> m = new HashMap<>();
        m.put("axolotl/variant", List.of("lucy", "wild", "gold", "cyan", "blue"));
        m.put("cat/variant", List.of("minecraft:tabby", "minecraft:black", "minecraft:red", "minecraft:siamese",
                "minecraft:british_shorthair", "minecraft:calico", "minecraft:persian", "minecraft:ragdoll",
                "minecraft:white", "minecraft:jellie", "minecraft:all_black"));
        m.put("cat/sound_variant", List.of("minecraft:classic", "minecraft:royal"));
        m.put("cat/collar", DYE_COLORS);
        m.put("chicken/variant", CLIMATE_VARIANTS);
        m.put("chicken/sound_variant", List.of("minecraft:classic", "minecraft:picky"));
        m.put("cow/variant", CLIMATE_VARIANTS);
        m.put("cow/sound_variant", List.of("minecraft:classic", "minecraft:moody"));
        m.put("fox/variant", List.of("red", "snow"));
        m.put("frog/variant", CLIMATE_VARIANTS);
        m.put("horse/variant", List.of("white", "creamy", "chestnut", "brown", "black", "gray", "dark_brown"));
        m.put("llama/variant", List.of("creamy", "white", "brown", "gray"));
        m.put("mooshroom/variant", List.of("red", "brown"));
        m.put("painting/variant", List.of("minecraft:kebab", "minecraft:aztec", "minecraft:alban", "minecraft:aztec2",
                "minecraft:bomb", "minecraft:plant", "minecraft:wasteland", "minecraft:wanderer",
                "minecraft:graham", "minecraft:pool", "minecraft:courbet", "minecraft:sunset"));
        m.put("parrot/variant", List.of("red_blue", "blue", "green", "yellow_blue", "gray"));
        m.put("pig/variant", CLIMATE_VARIANTS);
        m.put("pig/sound_variant", List.of("minecraft:classic", "minecraft:mini", "minecraft:big"));
        m.put("rabbit/variant", List.of("brown", "white", "black", "white_splotched", "gold", "salt", "evil"));
        m.put("salmon/size", List.of("small", "medium", "large"));
        m.put("sheep/color", DYE_COLORS);
        m.put("shulker/color", DYE_COLORS);
        m.put("tropical_fish/pattern", List.of("kob", "sunstreak", "snooper", "dasher", "brinely", "spotty",
                "flopper", "stripey", "glitter", "blockfish", "betty", "clayfish"));
        m.put("tropical_fish/base_color", DYE_COLORS);
        m.put("tropical_fish/pattern_color", DYE_COLORS);
        m.put("villager/variant", List.of("minecraft:plains", "minecraft:desert", "minecraft:jungle",
                "minecraft:savanna", "minecraft:snow", "minecraft:swamp", "minecraft:taiga"));
        m.put("wolf/variant", List.of("minecraft:pale", "minecraft:spotted", "minecraft:snowy", "minecraft:black",
                "minecraft:ashen", "minecraft:rusty", "minecraft:woods", "minecraft:chestnut", "minecraft:striped"));
        m.put("wolf/sound_variant", List.of("minecraft:classic", "minecraft:puglin", "minecraft:sad",
                "minecraft:angry", "minecraft:grumpy", "minecraft:big", "minecraft:cute"));
        m.put("wolf/collar", DYE_COLORS);
        return Map.copyOf(m);
    }
}
