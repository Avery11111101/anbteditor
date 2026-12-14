package com.avery.anbteditor.client.ui.tree;

import com.avery.anbteditor.core.SnbtUtils;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * NBT 樹狀檢視的節點模型，支援所有 12 種標準 NBT 型別與展平顯示。
 */
public final class NbtTreeNode {

    private final NbtTreeNode parent;
    private String key;
    private int listIndex;
    private Tag tag;
    private final int depth;
    private boolean expanded;
    private final List<NbtTreeNode> children = new ArrayList<>();

    private NbtTreeNode(NbtTreeNode parent, String key, int listIndex, Tag tag, int depth, boolean expanded) {
        this.parent = parent;
        this.key = key;
        this.listIndex = listIndex;
        this.tag = tag;
        this.depth = depth;
        this.expanded = expanded;
        rebuildChildren();
    }

    public static NbtTreeNode createRoot(CompoundTag root) {
        return new NbtTreeNode(null, "root", -1, root, 0, true);
    }

    public void rebuildChildren() {
        children.clear();
        if (tag instanceof CompoundTag compound) {
            List<String> keys = compound.keySet().stream().sorted().toList();
            for (String k : keys) {
                Tag childTag = compound.get(k);
                if (childTag != null) {
                    children.add(new NbtTreeNode(this, k, -1, childTag, depth + 1, false));
                }
            }
        } else if (tag instanceof ListTag list) {
            for (int i = 0; i < list.size(); i++) {
                children.add(new NbtTreeNode(this, null, i, list.get(i), depth + 1, false));
            }
        }
    }

    public List<NbtTreeNode> flattenVisible() {
        List<NbtTreeNode> result = new ArrayList<>();
        collectVisible(result);
        return result;
    }

    private void collectVisible(List<NbtTreeNode> out) {
        out.add(this);
        if (expanded && isContainer()) {
            for (NbtTreeNode child : children) {
                child.collectVisible(out);
            }
        }
    }

    public boolean isRoot() {
        return parent == null;
    }

    public boolean isContainer() {
        return tag instanceof CompoundTag || tag instanceof ListTag;
    }

    public boolean isExpanded() {
        return expanded;
    }

    public void toggleExpanded() {
        if (isContainer()) {
            expanded = !expanded;
        }
    }

    public NbtTreeNode parent() {
        return parent;
    }

    public String displayKey() {
        if (isRoot()) {
            return "root";
        }
        return key != null ? key : "[" + listIndex + "]";
    }

    public String rawKey() {
        return key;
    }

    public int listIndex() {
        return listIndex;
    }

    public Tag tag() {
        return tag;
    }

    public int depth() {
        return depth;
    }

    public List<NbtTreeNode> children() {
        return children;
    }

    public String typeBadge() {
        return switch (tag) {
            case CompoundTag ignored -> "C";
            case ListTag ignored -> "L";
            case ByteTag ignored -> "B";
            case ShortTag ignored -> "S";
            case IntTag ignored -> "I";
            case LongTag ignored -> "L64";
            case FloatTag ignored -> "F";
            case DoubleTag ignored -> "D";
            case StringTag ignored -> "STR";
            case ByteArrayTag ignored -> "B[]";
            case IntArrayTag ignored -> "I[]";
            case LongArrayTag ignored -> "L[]";
            default -> "?";
        };
    }

    public String valuePreview() {
        return switch (tag) {
            case CompoundTag c -> "{ " + c.size() + " keys }";
            case ListTag l -> "[ " + l.size() + " items ]";
            default -> SnbtUtils.toCompactSnbt(tag);
        };
    }

    public void replaceTag(Tag newTag) {
        if (isRoot()) {
            if (!(newTag instanceof CompoundTag compound)) {
                throw new IllegalArgumentException("根節點必須為 CompoundTag");
            }
            this.tag = compound;
            rebuildChildren();
            return;
        }
        this.tag = newTag;
        if (parent.tag instanceof CompoundTag parentCompound && key != null) {
            parentCompound.put(key, newTag);
        } else if (parent.tag instanceof ListTag parentList && listIndex >= 0 && listIndex < parentList.size()) {
            parentList.set(listIndex, newTag);
        }
        rebuildChildren();
    }

    public void addChild(String childKey, Tag childTag) {
        if (tag instanceof CompoundTag compound) {
            if (childKey == null || childKey.isBlank()) {
                throw new IllegalArgumentException("Compound 鍵名不可為空");
            }
            compound.put(childKey, childTag);
            expanded = true;
            rebuildChildren();
        } else if (tag instanceof ListTag list) {
            list.add(childTag);
            expanded = true;
            rebuildChildren();
        } else {
            throw new IllegalStateException("僅 Compound 或 List 節點可新增子項目");
        }
    }

    public void removeFromParent() {
        if (isRoot()) {
            return;
        }
        if (parent.tag instanceof CompoundTag parentCompound && key != null) {
            parentCompound.remove(key);
        } else if (parent.tag instanceof ListTag parentList && listIndex >= 0 && listIndex < parentList.size()) {
            parentList.remove(listIndex);
        }
        parent.rebuildChildren();
    }

    public void replaceFromSnbt(String snbt) throws CommandSyntaxException {
        Tag parsed = isRoot() ? SnbtUtils.parseCompound(snbt) : SnbtUtils.parseTag(snbt);
        replaceTag(parsed);
    }
}
