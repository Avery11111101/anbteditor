package com.avery.anbteditor.core;

import com.mojang.brigadier.StringReader;
import com.mojang.serialization.DataResult;
import net.minecraft.commands.arguments.item.ItemInput;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 智慧解析外部 AI 回覆的文字（支援 Markdown 程式碼區塊、/give 指令、ItemStack SNBT、Components 補丁與純 CompoundTag）。
 */
public final class AiOutputParser {

    private static final Pattern CODE_FENCE_PATTERN = Pattern.compile("```(?:[a-zA-Z0-9_-]+)?\\s*([\\s\\S]*?)```");

    public record ItemParseResult(boolean success, ItemStack stack, String message) {
    }

    public record NbtParseResult(boolean success, CompoundTag tag, String message) {
    }

    private AiOutputParser() {
    }

    /**
     * 從 AI 回覆中解析並驗證出目標 ItemStack。
     */
    public static ItemParseResult parseForItem(
            String rawInput,
            ItemStack currentStack,
            HolderLookup.Provider registries
    ) {
        String cleaned = extractPayload(rawInput);
        if (cleaned.isEmpty()) {
            return new ItemParseResult(false, ItemStack.EMPTY, "輸入內容為空，請貼上 AI 回覆的 SNBT 或 /give 指令");
        }

        // 1. 嘗試解析 /give 指令或 item[components] 語法
        if (cleaned.startsWith("/give ") || cleaned.startsWith("give ") || (!cleaned.startsWith("{") && !cleaned.startsWith("["))) {
            Optional<ItemParseResult> giveRes = tryParseGiveOrItemSyntax(cleaned, registries);
            if (giveRes.isPresent()) {
                return giveRes.get();
            }
        }

        // 2. 若 AI 僅回傳 [components] 括號語法，補上目前物品 ID 並用 ItemParser 解析
        if (cleaned.startsWith("[") && !currentStack.isEmpty()) {
            Optional<Identifier> itemIdOpt = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(currentStack.getItem()) != null
                    ? Optional.of(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(currentStack.getItem()))
                    : Optional.empty();
            if (itemIdOpt.isPresent()) {
                String synthetic = itemIdOpt.get() + cleaned;
                Optional<ItemParseResult> bracketRes = tryParseGiveOrItemSyntax(synthetic, registries);
                if (bracketRes.isPresent() && bracketRes.get().success()) {
                    ItemStack parsed = bracketRes.get().stack();
                    parsed.setCount(currentStack.getCount());
                    return new ItemParseResult(true, parsed, "已解析組件語法並套用至目前物品");
                }
            }
        }

        // 3. 嘗試解析為 CompoundTag（完整 ItemStack SNBT 或單純 components 映射）
        CompoundTag compound;
        try {
            String snbt = extractFirstBraceBlock(cleaned);
            compound = SnbtUtils.parseCompound(snbt);
        } catch (Exception e) {
            return new ItemParseResult(false, ItemStack.EMPTY, "SNBT 解析失敗: " + e.getMessage());
        }

        // 3a. 完整 ItemStack SNBT（含 id）
        if (compound.contains("id")) {
            DataResult<ItemStack> decoded = ComponentCodecBridge.decodeItemStack(compound, registries);
            if (decoded.isError()) {
                String err = decoded.error().map(DataResult.Error::message).orElse("格式不相符");
                return new ItemParseResult(false, ItemStack.EMPTY, "物品 SNBT 驗證失敗: " + err);
            }
            return new ItemParseResult(true, decoded.getOrThrow(), "已解析完整物品 SNBT");
        }

        // 3b. 若包含 components 鍵但未含 id，取其 components 作為補丁
        CompoundTag patchTag = compound.contains("components") && compound.get("components") instanceof CompoundTag inner
                ? inner
                : compound;

        if (currentStack.isEmpty()) {
            return new ItemParseResult(false, ItemStack.EMPTY, "缺少物品 id，且目前沒有基準物品可套用組件");
        }

        Map<Identifier, Optional<Tag>> updates = new LinkedHashMap<>();
        for (String key : patchTag.keySet()) {
            Identifier compId = Identifier.tryParse(key.contains(":") ? key : "minecraft:" + key);
            if (compId == null) {
                return new ItemParseResult(false, ItemStack.EMPTY, "無效的組件 ID: " + key);
            }
            updates.put(compId, Optional.ofNullable(patchTag.get(key)));
        }

        DataResult<ItemStack> patched = ComponentCodecBridge.applyComponentsToCopy(currentStack, updates, registries);
        if (patched.isError()) {
            String err = patched.error().map(DataResult.Error::message).orElse("組件驗證失敗");
            return new ItemParseResult(false, ItemStack.EMPTY, err);
        }
        return new ItemParseResult(true, patched.getOrThrow(), "已解析並合併 " + updates.size() + " 個組件");
    }

    /**
     * 從 AI 回覆中解析並驗證出目標 CompoundTag（用於實體、方塊實體、玩家）。
     */
    public static NbtParseResult parseForNbt(String rawInput) {
        String cleaned = extractPayload(rawInput);
        if (cleaned.isEmpty()) {
            return new NbtParseResult(false, new CompoundTag(), "輸入內容為空，請貼上 AI 回覆的 SNBT");
        }
        try {
            String snbt = extractFirstBraceBlock(cleaned);
            CompoundTag parsed = SnbtUtils.parseCompound(snbt);
            return new NbtParseResult(true, parsed, "已成功解析 SNBT（" + parsed.size() + " 個頂層欄位）");
        } catch (Exception e) {
            return new NbtParseResult(false, new CompoundTag(), "SNBT 解析失敗: " + e.getMessage());
        }
    }

    private static Optional<ItemParseResult> tryParseGiveOrItemSyntax(String input, HolderLookup.Provider registries) {
        String work = input.trim();
        if (work.startsWith("/")) {
            work = work.substring(1).trim();
        }
        if (work.startsWith("give ")) {
            // 跳過 "give" 與目標選擇器（如 @p / @s / 玩家名）
            String[] parts = work.split("\\s+", 3);
            if (parts.length < 3) {
                return Optional.of(new ItemParseResult(false, ItemStack.EMPTY, "/give 指令格式不完整"));
            }
            work = parts[2].trim();
        }
        try {
            StringReader reader = new StringReader(work);
            ItemInput itemInput = new ItemParser(registries).parse(reader);
            int count = 1;
            reader.skipWhitespace();
            if (reader.canRead()) {
                try {
                    count = Math.max(1, reader.readInt());
                } catch (Exception ignored) {
                    // 忽略尾端非數字文字
                }
            }
            ItemStack stack = itemInput.createItemStack(count);
            return Optional.of(new ItemParseResult(true, stack, "已從物品指令語法解析成功"));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private static String extractPayload(String rawInput) {
        if (rawInput == null) {
            return "";
        }
        String trimmed = rawInput.trim();
        Matcher m = CODE_FENCE_PATTERN.matcher(trimmed);
        if (m.find()) {
            return m.group(1).trim();
        }
        return trimmed;
    }

    private static String extractFirstBraceBlock(String text) {
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return text;
    }
}
