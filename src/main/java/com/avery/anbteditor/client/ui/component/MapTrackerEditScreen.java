package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.SnbtUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import static com.avery.anbteditor.client.ui.component.ComponentUiHelper.*;

/**
 * 地圖標記、後處理與磁石追蹤器視覺化編輯器：
 * 支援 minecraft:map_decorations、minecraft:map_post_processing 與 minecraft:lodestone_tracker。
 */
public final class MapTrackerEditScreen extends Screen {

    private enum Mode { MAP_DECORATIONS, MAP_POST_PROCESSING, LODESTONE_TRACKER }

    private record DecorationEntry(String id, String type, double x, double z, float rotation) {
        CompoundTag toTag() {
            CompoundTag ct = new CompoundTag();
            ct.putString("type", type); ct.putDouble("x", x);
            ct.putDouble("z", z); ct.putFloat("rotation", rotation);
            return ct;
        }
    }

    private static final List<String> COMMON_DECORATION_TYPES = List.of(
            "minecraft:target_x", "minecraft:red_x", "minecraft:target_point",
            "minecraft:mansion", "minecraft:monument", "minecraft:banner_red",
            "minecraft:banner_blue", "minecraft:village_plains", "minecraft:player", "minecraft:frame");
    private static final List<String> COMMON_DIMENSIONS = List.of(
            "minecraft:overworld", "minecraft:the_nether", "minecraft:the_end");

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final Mode mode;
    private final List<DecorationEntry> decorations = new ArrayList<>();

    private int selectedIdx = -1, typePresetIdx = 0, dimPresetIdx = 0;
    private String markerIdText = "marker_1", markerTypeText = "minecraft:target_x";
    private String markerXText = "0", markerZText = "0", markerRotText = "0", postProcessing = "lock";
    private boolean hasTarget = true, tracked = true;
    private String dimText = "minecraft:overworld", posXText = "0", posYText = "64", posZText = "0", errorMessage = "";
    private EditBox boxA, boxB, boxC, boxD, boxE;
    private Button postCycleBtn;
    private DecorationListWidget listWidget;

    public MapTrackerEditScreen(
            Screen parent, HolderLookup.Provider registries, Identifier componentId,
            Tag initialTag, BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("地圖/追蹤器編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent; this.registries = registries; this.componentId = componentId;
        this.initialTag = initialTag; this.onSaved = onSaved;
        this.mode = switch (componentId.getPath()) {
            case "map_post_processing" -> Mode.MAP_POST_PROCESSING;
            case "lodestone_tracker" -> Mode.LODESTONE_TRACKER;
            default -> Mode.MAP_DECORATIONS;
        };
        loadInitialTag();
    }

    private void loadInitialTag() {
        if (mode == Mode.MAP_DECORATIONS && initialTag instanceof CompoundTag ct) {
            for (String key : ct.keySet()) {
                if (ct.get(key) instanceof CompoundTag entry) {
                    decorations.add(new DecorationEntry(key, entry.getStringOr("type", "minecraft:target_x"),
                            entry.getDoubleOr("x", 0.0), entry.getDoubleOr("z", 0.0), entry.getFloatOr("rotation", 0.0f)));
                }
            }
        } else if (mode == Mode.MAP_POST_PROCESSING) {
            if (initialTag instanceof StringTag st && ("lock".equals(st.value()) || "scale".equals(st.value()))) postProcessing = st.value();
            else if (initialTag instanceof NumericTag nt) postProcessing = nt.intValue() == 1 ? "scale" : "lock";
        } else if (mode == Mode.LODESTONE_TRACKER && initialTag instanceof CompoundTag ct) {
            tracked = ct.getBooleanOr("tracked", true);
            hasTarget = ct.contains("target");
            if (hasTarget && ct.get("target") instanceof CompoundTag targetCt) {
                dimText = targetCt.getStringOr("dimension", "minecraft:overworld");
                int[] pos = readPosArray(targetCt.get("pos"));
                posXText = Integer.toString(pos[0]); posYText = Integer.toString(pos[1]); posZText = Integer.toString(pos[2]);
            }
        }
    }

    private static int[] readPosArray(Tag posTag) {
        int[] out = new int[]{0, 64, 0};
        if (posTag instanceof IntArrayTag iat) {
            int[] arr = iat.getAsIntArray();
            for (int i = 0; i < Math.min(3, arr.length); i++) out[i] = arr[i];
        } else if (posTag instanceof ListTag lt) {
            for (int i = 0; i < Math.min(3, lt.size()); i++) if (lt.get(i) instanceof NumericTag nt) out[i] = nt.intValue();
        }
        return out;
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2, boxW = Math.min(368, this.width - 32), leftX = centerX - boxW / 2;
        switch (mode) {
            case MAP_DECORATIONS -> initDecorationWidgets(leftX, boxW);
            case MAP_POST_PROCESSING -> initPostProcessingWidgets(leftX, boxW);
            case LODESTONE_TRACKER -> initLodestoneWidgets(leftX, boxW);
        }
        addBottomBar(this::addRenderableWidget, centerX, this.height - 26, this::saveAndClose, this::onClose, this::openRawSnbt);
    }

    private void initDecorationWidgets(int leftX, int boxW) {
        int formY = this.height - 96;
        listWidget = new DecorationListWidget(this.minecraft, boxW, Math.max(48, formY - 36), 30, 18);
        listWidget.setX(leftX); listWidget.reload(); addRenderableWidget(listWidget);

        int idW = 86, btnW = 70;
        boxA = makeBox(font, this::addRenderableWidget, leftX, formY, idW, 18, "標記 ID", markerIdText, "如 marker_1", v -> markerIdText = v);
        boxB = makeBox(font, this::addRenderableWidget, leftX + idW + 4, formY, boxW - idW - btnW - 8, 18,
                "標記類型", markerTypeText, "如 minecraft:target_x", v -> markerTypeText = v);
        addBtn(this::addRenderableWidget, leftX + boxW - btnW, formY, btnW, 18, "常見類型", b -> {
            typePresetIdx = (typePresetIdx + 1) % COMMON_DECORATION_TYPES.size();
            boxB.setValue(COMMON_DECORATION_TYPES.get(typePresetIdx));
        });

        int row2Y = formY + 22, coordW = 54, actX = leftX + coordW * 2 + 58;
        boxC = makeBox(font, this::addRenderableWidget, leftX, row2Y, coordW, 18, "X", markerXText, "X", v -> markerXText = v);
        boxD = makeBox(font, this::addRenderableWidget, leftX + coordW + 4, row2Y, coordW, 18, "Z", markerZText, "Z", v -> markerZText = v);
        boxE = makeBox(font, this::addRenderableWidget, leftX + (coordW + 4) * 2, row2Y, 46, 18, "角度", markerRotText, "0-360", v -> markerRotText = v);
        addBtn(this::addRenderableWidget, actX, row2Y, 48, 18, "+ 新增", b -> addOrUpdateDecoration(false));
        addBtn(this::addRenderableWidget, actX + 52, row2Y, 44, 18, "更新", b -> addOrUpdateDecoration(true));
        addBtn(this::addRenderableWidget, actX + 100, row2Y, 44, 18, "刪除", b -> removeSelectedDecoration());
        if (actX + 194 <= leftX + boxW) {
            addBtn(this::addRenderableWidget, actX + 148, row2Y, 44, 18, "清空", b -> { decorations.clear(); selectedIdx = -1; listWidget.reload(); });
        }
    }

    private void initPostProcessingWidgets(int leftX, int boxW) {
        postCycleBtn = addBtn(this::addRenderableWidget, leftX, 56, boxW, 20, postLabel(postProcessing), b -> {
            setPost("lock".equals(postProcessing) ? "scale" : "lock");
        });
        int half = (boxW - 8) / 2;
        addBtn(this::addRenderableWidget, leftX, 88, half, 20, "鎖定地圖 (lock)", b -> setPost("lock"));
        addBtn(this::addRenderableWidget, leftX + half + 8, 88, half, 20, "放大地圖 (scale)", b -> setPost("scale"));
    }

    private void setPost(String val) {
        postProcessing = val;
        if (postCycleBtn != null) postCycleBtn.setMessage(Component.literal(postLabel(val)));
    }

    private static String postLabel(String val) {
        return "目前後處理: " + ("lock".equals(val) ? "鎖定地圖 (lock)" : "放大地圖 (scale)");
    }

    private void initLodestoneWidgets(int leftX, int boxW) {
        int half = (boxW - 8) / 2, triW = (boxW - 12) / 3;
        addToggle(this::addRenderableWidget, leftX, 42, half, 20, "指定目標 (target)", () -> hasTarget, v -> hasTarget = v);
        addToggle(this::addRenderableWidget, leftX + half + 8, 42, half, 20, "磁石追蹤 (tracked)", () -> tracked, v -> tracked = v);
        boxA = makeBox(font, this::addRenderableWidget, leftX, 82, boxW - 76, 18,
                "維度 ID", dimText, "如 minecraft:overworld", v -> { dimText = v; errorMessage = ""; });
        addBtn(this::addRenderableWidget, leftX + boxW - 72, 82, 72, 18, "常見維度", b -> {
            dimPresetIdx = (dimPresetIdx + 1) % COMMON_DIMENSIONS.size();
            boxA.setValue(COMMON_DIMENSIONS.get(dimPresetIdx));
        });
        boxB = makeBox(font, this::addRenderableWidget, leftX, 120, triW, 18, "X", posXText, "X 整數", v -> { posXText = v; errorMessage = ""; });
        boxC = makeBox(font, this::addRenderableWidget, leftX + triW + 6, 120, triW, 18, "Y", posYText, "Y 整數", v -> { posYText = v; errorMessage = ""; });
        boxD = makeBox(font, this::addRenderableWidget, leftX + (triW + 6) * 2, 120, triW, 18, "Z", posZText, "Z 整數", v -> { posZText = v; errorMessage = ""; });
    }

    private void selectRow(int idx) {
        if (idx < 0 || idx >= decorations.size()) return;
        selectedIdx = idx; DecorationEntry e = decorations.get(idx);
        markerIdText = e.id(); markerTypeText = e.type();
        markerXText = Double.toString(e.x()); markerZText = Double.toString(e.z());
        markerRotText = formatFloat(e.rotation()); init();
    }

    private void addOrUpdateDecoration(boolean update) {
        if (update && (selectedIdx < 0 || selectedIdx >= decorations.size())) { errorMessage = "請先在清單中選取一筆標記"; return; }
        try {
            String id = boxA.getValue().trim();
            if (id.isEmpty()) throw new IllegalArgumentException("請輸入標記 ID");
            for (int i = 0; i < decorations.size(); i++) {
                if (decorations.get(i).id().equals(id) && (!update || i != selectedIdx)) {
                    throw new IllegalArgumentException("標記 ID「" + id + "」已存在");
                }
            }
            Identifier typeId = Identifier.tryParse(boxB.getValue().trim());
            if (typeId == null) throw new IllegalArgumentException("標記類型格式錯誤（如 minecraft:target_x）");
            DecorationEntry entry = new DecorationEntry(id, typeId.toString(),
                    parseFiniteDouble(boxC.getValue(), "X"), parseFiniteDouble(boxD.getValue(), "Z"),
                    parseFiniteFloat(boxE.getValue(), "旋轉角度"));
            if (update) decorations.set(selectedIdx, entry);
            else { decorations.add(entry); selectedIdx = decorations.size() - 1; }
            errorMessage = ""; listWidget.reload();
        } catch (IllegalArgumentException e) { errorMessage = e.getMessage(); }
    }

    private void removeSelectedDecoration() {
        if (selectedIdx >= 0 && selectedIdx < decorations.size()) { decorations.remove(selectedIdx); selectedIdx = -1; listWidget.reload(); }
    }

    private Tag buildResultTagOrNull() {
        try {
            return switch (mode) {
                case MAP_DECORATIONS -> {
                    CompoundTag ct = new CompoundTag();
                    for (DecorationEntry entry : decorations) ct.put(entry.id(), entry.toTag());
                    yield ct;
                }
                case MAP_POST_PROCESSING -> StringTag.valueOf(postProcessing);
                case LODESTONE_TRACKER -> {
                    CompoundTag ct = new CompoundTag();
                    if (hasTarget) {
                        Identifier dimId = Identifier.tryParse(boxA.getValue().trim());
                        if (dimId == null) throw new IllegalArgumentException("維度 ID 格式錯誤（如 minecraft:overworld）");
                        CompoundTag targetCt = new CompoundTag();
                        targetCt.putString("dimension", dimId.toString());
                        targetCt.putIntArray("pos", new int[]{
                                parseIntStrict(boxB.getValue(), "X 座標"),
                                parseIntStrict(boxC.getValue(), "Y 座標"),
                                parseIntStrict(boxD.getValue(), "Z 座標")});
                        ct.put("target", targetCt);
                    }
                    ct.putBoolean("tracked", tracked);
                    yield ct;
                }
            };
        } catch (IllegalArgumentException e) { errorMessage = e.getMessage(); return null; }
    }

    private void saveAndClose() {
        Tag result = buildResultTagOrNull();
        if (result != null && validateAndSave(registries, componentId, result, onSaved, err -> errorMessage = err)) onClose();
    }

    private void openRawSnbt() {
        Tag current = buildResultTagOrNull();
        Tag fallback = current != null ? current : (initialTag != null ? initialTag : new CompoundTag());
        this.minecraft.setScreenAndShow(new ComponentEditScreen(parent, registries, false, componentId, SnbtUtils.toCompactSnbt(fallback), onSaved));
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
        int boxW = Math.min(368, this.width - 32), leftX = this.width / 2 - boxW / 2;
        if (mode == Mode.LODESTONE_TRACKER) {
            int triW = (boxW - 12) / 3;
            graphics.text(this.font, "維度 ID (target.dimension):", leftX, 70, 0xFFCCCCCC);
            graphics.text(this.font, "目標 X:", leftX, 108, 0xFFCCCCCC);
            graphics.text(this.font, "目標 Y:", leftX + triW + 6, 108, 0xFFCCCCCC);
            graphics.text(this.font, "目標 Z:", leftX + (triW + 6) * 2, 108, 0xFFCCCCCC);
        } else if (mode == Mode.MAP_POST_PROCESSING) {
            graphics.centeredText(this.font, "選擇地圖要執行的後處理操作（lock / scale）", this.width / 2, 38, 0xFFAAAAAA);
        }
        if (!errorMessage.isEmpty()) graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 40, 0xFFFF5555);
    }

    @Override public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }

    private final class DecorationListWidget extends ObjectSelectionList<DecorationListWidget.Row> {
        DecorationListWidget(Minecraft mc, int w, int h, int y, int itemH) { super(mc, w, h, y, itemH); }
        @Override public int getRowWidth() { return Math.max(220, this.width - 20); }
        void reload() { clearEntries(); for (int i = 0; i < decorations.size(); i++) addEntry(new Row(i, decorations.get(i))); }

        final class Row extends ObjectSelectionList.Entry<Row> {
            private final int index;
            private final DecorationEntry entry;
            Row(int index, DecorationEntry entry) { this.index = index; this.entry = entry; }

            private String summary() {
                return entry.id() + " | " + entry.type() + " (" + entry.x() + ", " + entry.z() + ") @" + formatFloat(entry.rotation()) + "°";
            }

            @Override
            //? if >=26.4 {
            public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
            //?} else {
            /*public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
            *///?}
                Font f = Minecraft.getInstance().font;
                int x = getContentX(), y = getContentY(), w = getContentWidth();
                if (index == selectedIdx) graphics.fill(x, y, x + w, y + getContentHeight(), 0x553366AA);
                else if (hovered) graphics.fill(x, y, x + w, y + getContentHeight(), 0x33FFFFFF);
                graphics.text(f, f.plainSubstrByWidth(summary(), w - 10), x + 5, y + 4, 0xFFEAEAEA);
            }

            @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) { setSelected(this); selectRow(index); return true; }
            @Override public Component getNarration() { return Component.literal(summary()); }
        }
    }
}
