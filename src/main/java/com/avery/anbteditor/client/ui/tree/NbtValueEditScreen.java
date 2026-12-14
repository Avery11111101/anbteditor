package com.avery.anbteditor.client.ui.tree;

import com.avery.anbteditor.core.SnbtUtils;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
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
import net.minecraft.network.chat.Component;

/**
 * 編輯既有 NBT 節點或新增子節點的對話視窗，支援型別切換與 SNBT 語法即時驗證。
 */
public final class NbtValueEditScreen extends Screen {

    public enum ValueKind {
        SNBT("自動/SNBT"),
        STRING("String"),
        BYTE("Byte"),
        SHORT("Short"),
        INT("Int"),
        LONG("Long"),
        FLOAT("Float"),
        DOUBLE("Double"),
        COMPOUND("Compound"),
        LIST("List"),
        BYTE_ARRAY("Byte[]"),
        INT_ARRAY("Int[]"),
        LONG_ARRAY("Long[]");

        private final String label;

        ValueKind(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private final Screen parent;
    private final NbtTreeNode targetNode;
    private final boolean addChildMode;
    private final Runnable onApplied;

    private EditBox keyBox;
    private EditBox valueBox;
    private Button kindButton;
    private int kindIndex = 0;
    private String errorMessage = "";

    public NbtValueEditScreen(Screen parent, NbtTreeNode targetNode, boolean addChildMode, Runnable onApplied) {
        super(Component.literal(addChildMode ? "新增 NBT 子節點" : "編輯 NBT 節點: " + targetNode.displayKey()));
        this.parent = parent;
        this.targetNode = targetNode;
        this.addChildMode = addChildMode;
        this.onApplied = onApplied;
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int boxWidth = Math.min(460, this.width - 40);
        int leftX = centerX - boxWidth / 2;
        int y = 55;

        if (addChildMode && targetNode.tag() instanceof CompoundTag) {
            keyBox = new EditBox(this.font, leftX, y, boxWidth, 20, Component.literal("Key"));
            keyBox.setMaxLength(256);
            keyBox.setHint(Component.literal("輸入鍵名 (Key)"));
            addRenderableWidget(keyBox);
            y += 32;
        }

        ValueKind[] kinds = ValueKind.values();
        kindButton = addRenderableWidget(Button.builder(
                Component.literal("型別: " + kinds[kindIndex].label()),
                btn -> {
                    kindIndex = (kindIndex + 1) % kinds.length;
                    btn.setMessage(Component.literal("型別: " + kinds[kindIndex].label()));
                }
        ).bounds(leftX, y, 160, 20).build());
        y += 28;

        valueBox = new EditBox(this.font, leftX, y, boxWidth, 20, Component.literal("Value"));
        valueBox.setMaxLength(32767);
        if (!addChildMode) {
            valueBox.setValue(SnbtUtils.toCompactSnbt(targetNode.tag()));
        } else {
            valueBox.setHint(Component.literal("輸入數值或 SNBT（如 \"hello\", 42b, {a:1}）"));
        }
        addRenderableWidget(valueBox);
        y += 34;

        addRenderableWidget(Button.builder(Component.literal("套用"), btn -> trySave())
                .bounds(leftX, y, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("取消"), btn -> onClose())
                .bounds(leftX + 110, y, 100, 20).build());
    }

    private void trySave() {
        try {
            Tag parsed = parseInput(ValueKind.values()[kindIndex], valueBox.getValue());
            if (addChildMode) {
                String k = keyBox != null ? keyBox.getValue() : "";
                targetNode.addChild(k, parsed);
            } else {
                targetNode.replaceTag(parsed);
            }
            onApplied.run();
            onClose();
        } catch (Exception e) {
            errorMessage = "格式錯誤: " + e.getMessage();
        }
    }

    private static Tag parseInput(ValueKind kind, String raw) throws CommandSyntaxException {
        String trimmed = raw == null ? "" : raw.trim();
        return switch (kind) {
            case SNBT -> SnbtUtils.parseTag(trimmed);
            case STRING -> StringTag.valueOf(raw == null ? "" : raw);
            case BYTE -> ByteTag.valueOf(Byte.parseByte(trimmed));
            case SHORT -> ShortTag.valueOf(Short.parseShort(trimmed));
            case INT -> IntTag.valueOf(Integer.parseInt(trimmed));
            case LONG -> LongTag.valueOf(Long.parseLong(trimmed));
            case FLOAT -> FloatTag.valueOf(Float.parseFloat(trimmed));
            case DOUBLE -> DoubleTag.valueOf(Double.parseDouble(trimmed));
            case COMPOUND -> trimmed.isEmpty() ? new CompoundTag() : SnbtUtils.parseCompound(trimmed);
            case LIST -> {
                if (trimmed.isEmpty()) {
                    yield new ListTag();
                }
                Tag t = SnbtUtils.parseTag(trimmed);
                if (!(t instanceof ListTag list)) {
                    throw new IllegalArgumentException("必須為 [...] 格式的 ListTag");
                }
                yield list;
            }
            case BYTE_ARRAY -> {
                Tag t = SnbtUtils.parseTag(trimmed.isEmpty() ? "[B;]" : trimmed);
                if (!(t instanceof ByteArrayTag arr)) {
                    throw new IllegalArgumentException("必須為 [B; ...] 格式");
                }
                yield arr;
            }
            case INT_ARRAY -> {
                Tag t = SnbtUtils.parseTag(trimmed.isEmpty() ? "[I;]" : trimmed);
                if (!(t instanceof IntArrayTag arr)) {
                    throw new IllegalArgumentException("必須為 [I; ...] 格式");
                }
                yield arr;
            }
            case LONG_ARRAY -> {
                Tag t = SnbtUtils.parseTag(trimmed.isEmpty() ? "[L;]" : trimmed);
                if (!(t instanceof LongArrayTag arr)) {
                    throw new IllegalArgumentException("必須為 [L; ...] 格式");
                }
                yield arr;
            }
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
        if (!errorMessage.isEmpty()) {
            graphics.centeredText(this.font, errorMessage, this.width / 2, 175, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(parent);
        }
    }
}
