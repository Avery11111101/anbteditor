package com.avery.anbteditor.core;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;

/**
 * SNBT 解析與格式化工具。
 */
public final class SnbtUtils {

    private static final TagParser<Tag> TAG_PARSER = TagParser.create(NbtOps.INSTANCE);

    private SnbtUtils() {
    }

    public static CompoundTag parseCompound(String snbt) throws CommandSyntaxException {
        return TagParser.parseCompoundFully(snbt);
    }

    public static Tag parseTag(String snbt) throws CommandSyntaxException {
        return TAG_PARSER.parseFully(snbt);
    }

    /**
     * 將 Tag 轉為精簡單行 SNBT（適合單行編輯器與複製）。
     */
    public static String toCompactSnbt(Tag tag) {
        return tag == null ? "" : tag.toString();
    }

    /**
     * 將 Tag 轉為多行縮排 SNBT（適合檢視與匯出）。
     */
    public static String toPrettySnbt(Tag tag) {
        if (tag == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        appendPretty(tag, sb, 0);
        return sb.toString();
    }

    private static void appendPretty(Tag tag, StringBuilder sb, int indent) {
        if (tag instanceof CompoundTag compound) {
            if (compound.isEmpty()) {
                sb.append("{}");
                return;
            }
            sb.append("{\n");
            var keys = compound.keySet().stream().sorted().toList();
            for (int i = 0; i < keys.size(); i++) {
                String key = keys.get(i);
                sb.append("  ".repeat(indent + 1)).append(escapeKey(key)).append(": ");
                appendPretty(compound.get(key), sb, indent + 1);
                if (i < keys.size() - 1) {
                    sb.append(',');
                }
                sb.append('\n');
            }
            sb.append("  ".repeat(indent)).append('}');
        } else if (tag instanceof ListTag list) {
            if (list.isEmpty()) {
                sb.append("[]");
                return;
            }
            sb.append("[\n");
            for (int i = 0; i < list.size(); i++) {
                sb.append("  ".repeat(indent + 1));
                appendPretty(list.get(i), sb, indent + 1);
                if (i < list.size() - 1) {
                    sb.append(',');
                }
                sb.append('\n');
            }
            sb.append("  ".repeat(indent)).append(']');
        } else {
            sb.append(tag.toString());
        }
    }

    private static String escapeKey(String key) {
        if (key.matches("[A-Za-z0-9_+.-]+")) {
            return key;
        }
        return '"' + key.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }
}
