package com.avery.anbteditor.client.ui;

import com.avery.anbteditor.backend.ApplyOutcome;
import com.avery.anbteditor.backend.EditorBackend;
import com.avery.anbteditor.backend.EditorSessionData;
import com.avery.anbteditor.client.ui.component.ComponentEditScreen;
import com.avery.anbteditor.client.ui.component.ComponentEditorRouter;
import com.avery.anbteditor.client.ui.component.ComponentListWidget;
import com.avery.anbteditor.client.ui.component.EnchantmentEditScreen;
import com.avery.anbteditor.client.ui.component.ItemBasicPropertiesScreen;
import com.avery.anbteditor.client.ui.tree.NbtTreeListWidget;
import com.avery.anbteditor.client.ui.tree.NbtTreeNode;
import com.avery.anbteditor.client.ui.tree.NbtValueEditScreen;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import com.mojang.serialization.DataResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 主編輯視窗：支援 Tree View 與 Item Component View 切換，所有讀寫僅透過 EditorBackend 介面。
 */
public final class NbtEditorScreen extends Screen {

    private static final Identifier CUSTOM_DATA_ID = Identifier.withDefaultNamespace("custom_data");
    private static final Identifier ENCHANTMENTS_ID = Identifier.withDefaultNamespace("enchantments");
    private static final Identifier ATTRIBUTES_ID = Identifier.withDefaultNamespace("attribute_modifiers");
    private static final Identifier CUSTOM_NAME_ID = Identifier.withDefaultNamespace("custom_name");
    private static final Identifier LORE_ID = Identifier.withDefaultNamespace("lore");

    private final EditorBackend backend;
    private final EditorSessionData session;
    private CompoundTag initialRootNbt;
    private final NbtTreeNode rootNode;

    private ItemStack workingStack;
    private boolean componentView;
    private NbtTreeListWidget treeWidget;
    private ComponentListWidget componentWidget;
    private EditBox filterBox;
    private String statusText = "";
    private int statusColor = 0xFFAAAAAA;

    public NbtEditorScreen(EditorBackend backend, EditorSessionData session) {
        super(Component.literal("ANbtEditor - " + session.target().displayTitle()));
        this.backend = backend;
        this.session = session;
        this.initialRootNbt = session.rootNbt().copy();
        this.rootNode = NbtTreeNode.createRoot(session.rootNbt().copy());
        this.workingStack = session.itemStack().map(ItemStack::copy).orElse(ItemStack.EMPTY);
        this.componentView = !this.workingStack.isEmpty();
    }

    @Override
    protected void init() {
        clearWidgets();
        int topY = session.warnings().isEmpty() ? 46 : 62;
        int listBottom = this.height - 34;
        int listHeight = Math.max(60, listBottom - topY - 26);

        int topBtnX = 12;
        if (!workingStack.isEmpty()) {
            addRenderableWidget(Button.builder(
                    Component.literal(componentView ? "切換: 樹狀檢視 (Tree)" : "切換: 組件檢視 (Components)"),
                    btn -> {
                        componentView = !componentView;
                        init();
                    }
            ).bounds(topBtnX, 22, 165, 20).build());
            topBtnX += 169;
        }

        addRenderableWidget(Button.builder(Component.literal("AI 協作"), btn -> openAiBridge())
                .bounds(topBtnX, 22, 68, 20).build());
        topBtnX += 72;

        if (componentView && !workingStack.isEmpty()) {
            addRenderableWidget(Button.builder(Component.literal("基礎/外觀"), btn -> openBasicProperties())
                    .bounds(topBtnX, 22, 66, 20).build());
            topBtnX += 70;
            addRenderableWidget(Button.builder(Component.literal("附魔"), btn -> openQuickEnchantments())
                    .bounds(topBtnX, 22, 36, 20).build());
            topBtnX += 40;
            addRenderableWidget(Button.builder(Component.literal("屬性"), btn -> openQuickVisualComponent(ATTRIBUTES_ID))
                    .bounds(topBtnX, 22, 36, 20).build());
            topBtnX += 40;
            addRenderableWidget(Button.builder(Component.literal("名稱"), btn -> openQuickVisualComponent(CUSTOM_NAME_ID))
                    .bounds(topBtnX, 22, 36, 20).build());
            topBtnX += 40;
            addRenderableWidget(Button.builder(Component.literal("說明"), btn -> openQuickVisualComponent(LORE_ID))
                    .bounds(topBtnX, 22, 36, 20).build());
        } else if (workingStack.isEmpty() && rootNode.tag() instanceof CompoundTag) {
            addRenderableWidget(Button.builder(Component.literal("實體/玩家屬性"), btn -> openEntityProperties())
                    .bounds(topBtnX, 22, 100, 20).build());
        }

        if (componentView && !workingStack.isEmpty()) {
            initComponentToolbar(topY);
            componentWidget = new ComponentListWidget(
                    this.minecraft,
                    this.width - 24,
                    listHeight,
                    topY + 26,
                    18,
                    this::openEditComponent
            );
            componentWidget.setX(12);
            refreshComponentList();
            addRenderableWidget(componentWidget);
        } else {
            initTreeToolbar(topY);
            treeWidget = new NbtTreeListWidget(
                    this.minecraft,
                    this.width - 24,
                    listHeight,
                    topY + 26,
                    18,
                    this::openEditNode
            );
            treeWidget.setX(12);
            treeWidget.loadFromRoot(rootNode);
            addRenderableWidget(treeWidget);
        }

        int bx = 12;
        addRenderableWidget(Button.builder(Component.literal("複製NBT"), btn -> copyFullNbt())
                .bounds(bx, this.height - 26, 56, 20).build());
        bx += 60;
        if (!workingStack.isEmpty()) {
            addRenderableWidget(Button.builder(Component.literal("/give"), btn -> copyGiveCommand())
                    .bounds(bx, this.height - 26, 44, 20).build());
            bx += 48;
        }
        addRenderableWidget(Button.builder(Component.literal("匯出"), btn -> exportNbtFile())
                .bounds(bx, this.height - 26, 38, 20).build());
        bx += 42;
        addRenderableWidget(Button.builder(Component.literal("匯入"), btn -> importNbtFile())
                .bounds(bx, this.height - 26, 38, 20).build());
        bx += 42;
        addRenderableWidget(Button.builder(Component.literal("SNBT"), btn -> openRawSnbtEditor())
                .bounds(bx, this.height - 26, 42, 20).build());
        bx += 46;
        addRenderableWidget(Button.builder(Component.literal("重置"), btn -> resetToInitial())
                .bounds(bx, this.height - 26, 38, 20).build());

        addRenderableWidget(Button.builder(Component.literal(isDirty() ? "儲存並套用*" : "儲存並套用"), btn -> saveToBackend())
                .bounds(this.width - 216, this.height - 26, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal(isDirty() ? "放棄變更" : "關閉"), btn -> onClose())
                .bounds(this.width - 110, this.height - 26, 98, 20).build());
    }

    private void initTreeToolbar(int y) {
        int x = 12;
        addRenderableWidget(Button.builder(Component.literal("編輯"), btn -> {
            NbtTreeNode node = treeWidget.getSelectedNode();
            if (node != null) openEditNode(node);
        }).bounds(x, y, 52, 20).build());
        x += 56;

        addRenderableWidget(Button.builder(Component.literal("新增子項"), btn -> {
            NbtTreeNode node = treeWidget.getSelectedNode();
            if (node == null) node = rootNode;
            if (!node.isContainer()) {
                setStatus("僅 Compound 或 List 節點可新增子項目", 0xFFFF5555);
                return;
            }
            this.minecraft.setScreenAndShow(new NbtValueEditScreen(this, node, true, this::onTreeMutated));
        }).bounds(x, y, 70, 20).build());
        x += 74;

        addRenderableWidget(Button.builder(Component.literal("刪除"), btn -> {
            NbtTreeNode node = treeWidget.getSelectedNode();
            if (node != null && !node.isRoot()) {
                node.removeFromParent();
                onTreeMutated();
                setStatus("已刪除節點", 0xFF55FF55);
            }
        }).bounds(x, y, 52, 20).build());
        x += 56;

        addRenderableWidget(Button.builder(Component.literal("複製 SNBT"), btn -> {
            NbtTreeNode node = treeWidget.getSelectedNode();
            Tag targetTag = node != null ? node.tag() : rootNode.tag();
            this.minecraft.keyboardHandler.setClipboard(SnbtUtils.toPrettySnbt(targetTag));
            setStatus("已複製 SNBT 至剪貼簿", 0xFF55FF55);
        }).bounds(x, y, 82, 20).build());
        x += 86;

        addRenderableWidget(Button.builder(Component.literal("貼上 SNBT"), btn -> {
            String clip = this.minecraft.keyboardHandler.getClipboard();
            NbtTreeNode target = treeWidget.getSelectedNode();
            if (target == null) target = rootNode;
            try {
                target.replaceFromSnbt(clip);
                onTreeMutated();
                setStatus("已從剪貼簿貼上並套用 SNBT", 0xFF55FF55);
            } catch (Exception e) {
                setStatus("剪貼簿 SNBT 解析失敗: " + e.getMessage(), 0xFFFF5555);
            }
        }).bounds(x, y, 82, 20).build());
    }

    private void initComponentToolbar(int y) {
        int x = 12;
        filterBox = new EditBox(this.font, x, y, 130, 20, Component.literal("搜尋組件"));
        filterBox.setHint(Component.literal("搜尋組件..."));
        filterBox.setResponder(q -> refreshComponentList());
        addRenderableWidget(filterBox);
        x += 136;

        addRenderableWidget(Button.builder(Component.literal("編輯"), btn -> {
            ComponentCodecBridge.ComponentEntry entry = componentWidget.getSelectedEntry();
            if (entry != null) openEditComponent(entry);
        }).bounds(x, y, 50, 20).build());
        x += 54;

        addRenderableWidget(Button.builder(Component.literal("新增組件"), btn -> openAddComponent())
                .bounds(x, y, 74, 20).build());
        x += 78;

        addRenderableWidget(Button.builder(Component.literal("移除"), btn -> {
            ComponentCodecBridge.ComponentEntry entry = componentWidget.getSelectedEntry();
            if (entry != null) {
                removeComponent(entry.id());
            }
        }).bounds(x, y, 50, 20).build());
        x += 54;

        addRenderableWidget(Button.builder(Component.literal("快速編輯 custom_data"), btn -> openQuickCustomData())
                .bounds(x, y, 136, 20).build());
    }

    private void openEditNode(NbtTreeNode node) {
        this.minecraft.setScreenAndShow(new NbtValueEditScreen(this, node, false, this::onTreeMutated));
    }

    private void onTreeMutated() {
        rootNode.rebuildChildren();
        if (treeWidget != null) {
            treeWidget.loadFromRoot(rootNode);
        }
        if (!workingStack.isEmpty() && this.minecraft.level != null && rootNode.tag() instanceof CompoundTag c) {
            ComponentCodecBridge.decodeItemStack(c, this.minecraft.level.registryAccess())
                    .result()
                    .ifPresent(stack -> workingStack = stack);
        }
    }

    private void refreshComponentList() {
        if (componentWidget == null || this.minecraft.level == null || workingStack.isEmpty()) {
            return;
        }
        HolderLookup.Provider registries = this.minecraft.level.registryAccess();
        String filter = filterBox != null ? filterBox.getValue() : "";
        componentWidget.setComponents(
                ComponentCodecBridge.readComponents(workingStack, registries),
                registries,
                filter
        );
    }

    private void openEditComponent(ComponentCodecBridge.ComponentEntry entry) {
        HolderLookup.Provider registries = this.minecraft.level.registryAccess();
        ComponentEditorRouter.openEditor(
                this,
                workingStack,
                registries,
                entry.id(),
                entry.serializedValue(),
                this::applyComponentUpdate
        );
    }

    private void openQuickVisualComponent(Identifier id) {
        HolderLookup.Provider registries = this.minecraft.level.registryAccess();
        Tag existing = ComponentEditorRouter.findExistingTag(workingStack, registries, id).orElse(null);
        ComponentEditorRouter.openEditor(
                this,
                workingStack,
                registries,
                id,
                existing,
                this::applyComponentUpdate
        );
    }

    private void openEntityProperties() {
        if (rootNode.tag() instanceof CompoundTag compound) {
            this.minecraft.setScreenAndShow(new EntityPropertiesScreen(this, compound, () -> {
                onTreeMutated();
                setStatus("已更新實體/玩家屬性", 0xFF55FF55);
            }));
        }
    }

    private void openAiBridge() {
        HolderLookup.Provider registries = this.minecraft.level.registryAccess();
        boolean isItem = componentView && !workingStack.isEmpty();
        CompoundTag currentRoot = rootNode.tag() instanceof CompoundTag c ? c : new CompoundTag();
        this.minecraft.setScreenAndShow(new AiBridgeScreen(
                this,
                registries,
                session.target().displayTitle(),
                workingStack,
                currentRoot,
                isItem,
                newStack -> {
                    workingStack = newStack;
                    syncStackToRootTree();
                    refreshComponentList();
                    setStatus("已套用 AI 回覆的物品設定", 0xFF55FF55);
                },
                newNbt -> {
                    rootNode.replaceTag(newNbt);
                    onTreeMutated();
                    setStatus("已套用 AI 回覆的 NBT", 0xFF55FF55);
                }
        ));
    }

    private void openAddComponent() {
        HolderLookup.Provider registries = this.minecraft.level.registryAccess();
        this.minecraft.setScreenAndShow(new ComponentEditScreen(
                this,
                registries,
                true,
                null,
                "",
                this::applyComponentUpdate
        ));
    }

    private void openQuickCustomData() {
        HolderLookup.Provider registries = this.minecraft.level.registryAccess();
        String existing = ComponentCodecBridge.readComponents(workingStack, registries).stream()
                .filter(e -> e.id().equals(CUSTOM_DATA_ID))
                .findFirst()
                .map(e -> SnbtUtils.toCompactSnbt(e.serializedValue()))
                .orElse("{}");
        this.minecraft.setScreenAndShow(new ComponentEditScreen(
                this,
                registries,
                false,
                CUSTOM_DATA_ID,
                existing,
                this::applyComponentUpdate
        ));
    }

    private void applyComponentUpdate(Identifier id, Tag tagValue) {
        HolderLookup.Provider registries = this.minecraft.level.registryAccess();
        Map<Identifier, Optional<Tag>> updates = new LinkedHashMap<>();
        updates.put(id, Optional.of(tagValue));
        DataResult<ItemStack> result = ComponentCodecBridge.applyComponentsToCopy(workingStack, updates, registries);
        if (result.isError()) {
            setStatus(result.error().map(DataResult.Error::message).orElse("組件更新失敗"), 0xFFFF5555);
            return;
        }
        workingStack = result.getOrThrow();
        syncStackToRootTree();
        refreshComponentList();
        setStatus("已更新組件 " + id, 0xFF55FF55);
    }

    private void removeComponent(Identifier id) {
        HolderLookup.Provider registries = this.minecraft.level.registryAccess();
        Map<Identifier, Optional<Tag>> updates = new LinkedHashMap<>();
        updates.put(id, Optional.empty());
        DataResult<ItemStack> result = ComponentCodecBridge.applyComponentsToCopy(workingStack, updates, registries);
        if (result.isError()) {
            setStatus(result.error().map(DataResult.Error::message).orElse("移除失敗"), 0xFFFF5555);
            return;
        }
        workingStack = result.getOrThrow();
        syncStackToRootTree();
        refreshComponentList();
        setStatus("已移除組件 " + id, 0xFF55FF55);
    }

    private void syncStackToRootTree() {
        if (this.minecraft.level == null) {
            return;
        }
        ComponentCodecBridge.encodeItemStack(workingStack, this.minecraft.level.registryAccess())
                .ifPresent(rootNode::replaceTag);
    }

    private boolean isDirty() {
        return !rootNode.tag().equals(initialRootNbt);
    }

    private void openBasicProperties() {
        if (this.minecraft.level == null || workingStack.isEmpty()) return;
        this.minecraft.setScreenAndShow(new ItemBasicPropertiesScreen(
                this,
                this.minecraft.level.registryAccess(),
                workingStack,
                updated -> {
                    workingStack = updated;
                    syncStackToRootTree();
                    refreshComponentList();
                    setStatus("已更新基礎屬性與外觀", 0xFF55FF55);
                }
        ));
    }

    private void openQuickEnchantments() {
        if (this.minecraft.level == null || workingStack.isEmpty()) return;
        HolderLookup.Provider registries = this.minecraft.level.registryAccess();
        ItemEnchantments initial = workingStack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        TooltipDisplay td = workingStack.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT);
        boolean hideEnch = td.hiddenComponents().contains(DataComponents.ENCHANTMENTS);
        this.minecraft.setScreenAndShow(new EnchantmentEditScreen(
                this,
                registries,
                ENCHANTMENTS_ID,
                initial,
                workingStack,
                hideEnch,
                hide -> {
                    TooltipDisplay cur = workingStack.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT);
                    workingStack.set(DataComponents.TOOLTIP_DISPLAY, cur.withHidden(DataComponents.ENCHANTMENTS, hide));
                },
                this::applyComponentUpdate
        ));
    }

    private void copyFullNbt() {
        this.minecraft.keyboardHandler.setClipboard(SnbtUtils.toPrettySnbt(rootNode.tag()));
        setStatus("已複製完整 NBT 至剪貼簿", 0xFF55FF55);
    }

    private void copyGiveCommand() {
        if (this.minecraft.level == null || workingStack.isEmpty()) return;
        String cmd = NbtFileIO.buildGiveCommand(workingStack, this.minecraft.level.registryAccess());
        this.minecraft.keyboardHandler.setClipboard(cmd);
        setStatus("已複製 /give 指令至剪貼簿", 0xFF55FF55);
    }

    private void exportNbtFile() {
        if (!(rootNode.tag() instanceof CompoundTag c)) return;
        try {
            var path = NbtFileIO.exportSnbt(c, session.target().displayTitle());
            setStatus("已匯出至 " + path.getFileName(), 0xFF55FF55);
        } catch (Exception e) {
            setStatus("匯出失敗: " + e.getMessage(), 0xFFFF5555);
        }
    }

    private void importNbtFile() {
        try {
            var latest = NbtFileIO.findLatestExport();
            if (latest.isEmpty()) {
                setStatus("找不到可匯入的 .snbt 檔案 (anbteditor_exports/)", 0xFFFFAA00);
                return;
            }
            CompoundTag imported = NbtFileIO.importSnbt(latest.get());
            rootNode.replaceTag(imported);
            onTreeMutated();
            refreshComponentList();
            setStatus("已匯入 " + latest.get().getFileName(), 0xFF55FF55);
        } catch (Exception e) {
            setStatus("匯入失敗: " + e.getMessage(), 0xFFFF5555);
        }
    }

    private void openRawSnbtEditor() {
        CompoundTag current = rootNode.tag() instanceof CompoundTag c ? c : new CompoundTag();
        this.minecraft.setScreenAndShow(new SnbtRawEditScreen(this, current, parsed -> {
            rootNode.replaceTag(parsed);
            onTreeMutated();
            refreshComponentList();
            setStatus("已套用原始 SNBT", 0xFF55FF55);
        }));
    }

    private void resetToInitial() {
        rootNode.replaceTag(initialRootNbt.copy());
        onTreeMutated();
        refreshComponentList();
        setStatus("已重置為開啟前的原始狀態", 0xFF55FF55);
    }

    private void saveToBackend() {
        setStatus("正在透過 " + backend.id() + " 寫回...", 0xFFFFFF55);
        var future = (componentView && !workingStack.isEmpty())
                ? backend.applyItemStack(session.target(), workingStack)
                : backend.applyNbt(session.target(), (CompoundTag) rootNode.tag());

        future.whenComplete((outcome, err) -> Minecraft.getInstance().execute(() -> {
            if (err != null) {
                setStatus("寫回錯誤: " + err.getMessage(), 0xFFFF5555);
            } else if (outcome.success()) {
                if (rootNode.tag() instanceof CompoundTag c) {
                    this.initialRootNbt = c.copy();
                }
                if (this.minecraft != null && this.minecraft.player != null) {
                    this.minecraft.player.sendOverlayMessage(Component.literal("§a[ANbtEditor] §f" + outcome.message()));
                }
                onClose();
            } else {
                setStatus(outcome.message(), 0xFFFF5555);
            }
        }));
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
        graphics.centeredText(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);
        String backendBadge = "[" + session.backendName() + "]";
        graphics.text(this.font, backendBadge, this.width - this.font.width(backendBadge) - 12, 8, 0xFF55FFFF);

        if (!session.warnings().isEmpty()) {
            graphics.text(this.font, session.warnings().get(0), 12, 46, 0xFFFFAA00);
        }
        if (!statusText.isEmpty()) {
            int maxW = Math.max(100, this.width - 240);
            graphics.text(this.font, this.font.plainSubstrByWidth(statusText, maxW), 12, this.height - 20, statusColor);
        }
    }
}
