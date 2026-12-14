package com.avery.anbteditor.core;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/**
 * 產生可複製給外部 AI（如 ChatGPT / Claude / Gemini）的自然語言提示詞模板。
 */
public final class AiPromptBuilder {

    private AiPromptBuilder() {
    }

    /**
     * 產生針對 ItemStack（Data Components 格式）的 AI 提示詞。
     */
    public static String buildItemPrompt(ItemStack stack, HolderLookup.Provider registries, String userRequest) {
        Optional<CompoundTag> encoded = ComponentCodecBridge.encodeItemStack(stack, registries);
        String currentSnbt = encoded.map(SnbtUtils::toPrettySnbt).orElse("{}");
        String requestText = (userRequest == null || userRequest.isBlank())
                ? "（請在這裡輸入你的需求，例如：幫我加上鋒利 10、耐久 5、主手攻擊力 +20、名稱改為「神劍」並加上兩行說明）"
                : userRequest.trim();

        return """
                你是一位精通 Minecraft Java Edition（1.21+ / 26.x Data Components 與 SNBT 格式）的專家。
                請根據我的需求，修改以下物品的 SNBT 資料。

                【重要規則】
                1. 請僅輸出修改後的完整物品 SNBT（包含 id、count、components），並用 ```snbt ... ``` 程式碼區塊包裹。
                2. 保留原本未要求修改的組件，不要憑空捏造不存在的組件 ID。
                3. 附魔格式範例：`minecraft:enchantments: {"minecraft:sharpness": 10, "minecraft:unbreaking": 5}`（或使用 `{levels: {...}}`）。
                4. 屬性修飾符請務必包含 `type`、`id`、`amount`、`operation`（`add_value` / `add_multiplied_base` / `add_multiplied_total`）與 `slot`。
                5. 文字組件（`custom_name`、`lore`）請使用合法的文字組件或 SNBT 字串格式。

                【目前物品 SNBT】
                ```snbt
                """ + currentSnbt + """
                
                ```

                【我的需求】
                """ + requestText;
    }

    /**
     * 產生針對一般 NBT（實體、方塊實體、玩家）的 AI 提示詞。
     */
    public static String buildNbtPrompt(String targetTitle, CompoundTag rootNbt, String userRequest) {
        String currentSnbt = SnbtUtils.toPrettySnbt(rootNbt);
        String requestText = (userRequest == null || userRequest.isBlank())
                ? "（請在這裡輸入你的需求，例如：把血量改為 100、無敵設為 1b、自訂名稱改為「Boss」）"
                : userRequest.trim();

        return """
                你是一位精通 Minecraft Java Edition（SNBT / NBT 資料結構）的專家。
                目標對象：""" + targetTitle + """

                請根據我的需求，修改以下 NBT CompoundTag 資料。

                【重要規則】
                1. 請僅輸出修改後的完整 SNBT CompoundTag（`{...}`），並用 ```snbt ... ``` 程式碼區塊包裹。
                2. 保留原本未要求修改的欄位與數值型別後綴（如 `b`、`s`、`L`、`f`、`d`）。

                【目前 NBT】
                ```snbt
                """ + currentSnbt + """
                
                ```

                【我的需求】
                """ + requestText;
    }
}
