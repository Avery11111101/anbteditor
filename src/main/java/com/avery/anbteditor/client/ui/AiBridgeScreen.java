package com.avery.anbteditor.client.ui;

import com.avery.anbteditor.core.AiOutputParser;
import com.avery.anbteditor.core.AiPromptBuilder;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;

/**
 * AI 自然語言協作視窗：
 * 1. 產生包含目前物品/NBT 與格式規範的提示詞複製給 AI。
 * 2. 貼上 AI 回覆（支援 Markdown 程式碼區塊、/give 指令、SNBT 與組件補丁）並驗證套用。
 */
public final class AiBridgeScreen extends Screen {

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final String targetTitle;
    private final ItemStack workingStack;
    private final CompoundTag rootNbt;
    private final boolean itemMode;
    private final Consumer<ItemStack> onItemApplied;
    private final Consumer<CompoundTag> onNbtApplied;

    private EditBox requestBox;
    private MultiLineEditBox pasteBox;
    private String statusText = "";
    private int statusColor = 0xFFAAAAAA;

    public AiBridgeScreen(
            Screen parent,
            HolderLookup.Provider registries,
            String targetTitle,
            ItemStack workingStack,
            CompoundTag rootNbt,
            boolean itemMode,
            Consumer<ItemStack> onItemApplied,
            Consumer<CompoundTag> onNbtApplied
    ) {
        super(Component.literal("AI 自然語言協作"));
        this.parent = parent;
        this.registries = registries;
        this.targetTitle = targetTitle;
        this.workingStack = workingStack;
        this.rootNbt = rootNbt;
        this.itemMode = itemMode;
        this.onItemApplied = onItemApplied;
        this.onNbtApplied = onNbtApplied;
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = 20;
        int boxW = this.width - 40;
        int y = 42;

        requestBox = new EditBox(this.font, left, y, boxW, 20, Component.literal("自然語言需求"));
        requestBox.setMaxLength(1024);
        requestBox.setHint(Component.literal("（選填）輸入想讓 AI 做的修改，例如：加上鋒利10、耐久5、攻擊力+20"));
        addRenderableWidget(requestBox);
        y += 26;

        addRenderableWidget(Button.builder(Component.literal("1. 複製 AI 提示詞到剪貼簿"), btn -> copyPrompt())
                .bounds(left, y, Math.min(200, boxW / 2), 20).build());

        addRenderableWidget(Button.builder(Component.literal("僅複製目前 SNBT"), btn -> copyRawSnbt())
                .bounds(left + Math.min(206, boxW / 2 + 6), y, 130, 20).build());
        y += 34;

        int pasteH = Math.max(70, this.height - y - 62);
        pasteBox = MultiLineEditBox.builder()
                .setX(left)
                .setY(y)
                .setPlaceholder(Component.literal("2. 在此貼上 AI 回覆的結果（支援 ```snbt ... ```、/give 指令或純 SNBT）..."))
                .build(this.font, boxW, pasteH, Component.literal("AI 回覆內容"));
        addRenderableWidget(pasteBox);

        int btnY = this.height - 28;
        addRenderableWidget(Button.builder(Component.literal("從剪貼簿貼上"), btn -> pasteFromClipboard())
                .bounds(left, btnY, 110, 20).build());

        addRenderableWidget(Button.builder(Component.literal("解析並套用"), btn -> parseAndApply())
                .bounds(this.width - 216, btnY, 100, 20).build());

        addRenderableWidget(Button.builder(Component.literal("返回"), btn -> onClose())
                .bounds(this.width - 110, btnY, 90, 20).build());
    }

    private void copyPrompt() {
        String req = requestBox != null ? requestBox.getValue() : "";
        String prompt = itemMode
                ? AiPromptBuilder.buildItemPrompt(workingStack, registries, req)
                : AiPromptBuilder.buildNbtPrompt(targetTitle, rootNbt, req);
        this.minecraft.keyboardHandler.setClipboard(prompt);
        setStatus("已複製 AI 提示詞！請貼給 AI 後將回覆貼回下方欄位。", 0xFF55FF55);
    }

    private void copyRawSnbt() {
        String snbt = itemMode
                ? ComponentCodecBridge.encodeItemStack(workingStack, registries)
                        .map(SnbtUtils::toPrettySnbt)
                        .orElse("{}")
                : SnbtUtils.toPrettySnbt(rootNbt);
        this.minecraft.keyboardHandler.setClipboard(snbt);
        setStatus("已複製目前 SNBT 至剪貼簿", 0xFF55FF55);
    }

    private void pasteFromClipboard() {
        String clip = this.minecraft.keyboardHandler.getClipboard();
        if (clip == null || clip.isBlank()) {
            setStatus("剪貼簿目前是空的", 0xFFFFAA00);
            return;
        }
        pasteBox.setValue(clip);
        setStatus("已從剪貼簿貼上，請點擊「解析並套用」", 0xFF55FFFF);
    }

    private void parseAndApply() {
        String raw = pasteBox != null ? pasteBox.getValue() : "";
        if (itemMode) {
            AiOutputParser.ItemParseResult res = AiOutputParser.parseForItem(raw, workingStack, registries);
            if (!res.success()) {
                setStatus(res.message(), 0xFFFF5555);
                return;
            }
            onItemApplied.accept(res.stack());
            onClose();
        } else {
            AiOutputParser.NbtParseResult res = AiOutputParser.parseForNbt(raw);
            if (!res.success()) {
                setStatus(res.message(), 0xFFFF5555);
                return;
            }
            onNbtApplied.accept(res.tag());
            onClose();
        }
    }

    private void setStatus(String msg, int color) {
        this.statusText = msg;
        this.statusColor = color;
    }

    @Override
    //? if >=26.4 {
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
    //?} else {
    /*public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    *///?}
        graphics.centeredText(this.font, this.title, this.width / 2, 12, 0xFFFFFFFF);
        graphics.text(this.font, "步驟 1：輸入需求並複製提示詞給 AI", 20, 30, 0xFFAAAAAA);
        graphics.text(this.font, "步驟 2：貼上 AI 回覆並套用", 20, 92, 0xFFAAAAAA);

        if (!statusText.isEmpty()) {
            int maxW = this.width - 40;
            graphics.text(this.font, this.font.plainSubstrByWidth(statusText, maxW), 20, this.height - 46, statusColor);
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(parent);
        }
    }
}
