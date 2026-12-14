package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import com.mojang.serialization.DataResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import static com.avery.anbteditor.client.ui.component.ComponentUiHelper.*;

/**
 * 旗幟圖案、染料顏色與飾紋陶罐外觀視覺化編輯器：
 * 支援 minecraft:banner_patterns、minecraft:base_color、minecraft:dye 與 minecraft:pot_decorations。
 */
public final class BannerPotteryEditScreen extends Screen {

    private enum Mode { BANNER_PATTERNS, BASE_COLOR, DYE, POT_DECORATIONS }
    private record DyeInfo(String id, String label, int rgb) {}
    private record LayerEntry(String pattern, int colorIdx) {}

    private static final List<DyeInfo> DYE_COLORS = List.of(
            new DyeInfo("white", "白色", 0xFFF9FFFE), new DyeInfo("orange", "橙色", 0xFFF9801D),
            new DyeInfo("magenta", "洋紅", 0xFFC74EBD), new DyeInfo("light_blue", "淺藍", 0xFF3AB3DA),
            new DyeInfo("yellow", "黃色", 0xFFFED83D), new DyeInfo("lime", "淺綠", 0xFF80C71F),
            new DyeInfo("pink", "粉紅", 0xFFF38BAA), new DyeInfo("gray", "灰色", 0xFF474F52),
            new DyeInfo("light_gray", "淺灰", 0xFF9D9D97), new DyeInfo("cyan", "青色", 0xFF169C9C),
            new DyeInfo("purple", "紫色", 0xFF8932B8), new DyeInfo("blue", "藍色", 0xFF3C44AA),
            new DyeInfo("brown", "棕色", 0xFF835432), new DyeInfo("green", "綠色", 0xFF5E7C16),
            new DyeInfo("red", "紅色", 0xFFB02E26), new DyeInfo("black", "黑色", 0xFF1D1D21));
    private static final List<String> COMMON_PATTERNS = List.of(
            "minecraft:stripe_top", "minecraft:stripe_bottom", "minecraft:stripe_left", "minecraft:stripe_right",
            "minecraft:cross", "minecraft:border", "minecraft:circle", "minecraft:creeper",
            "minecraft:skull", "minecraft:flower", "minecraft:mojang", "minecraft:globe", "minecraft:flow");
    private static final List<String> COMMON_SHERDS = List.of(
            "minecraft:angler_pottery_sherd", "minecraft:archer_pottery_sherd", "minecraft:arms_up_pottery_sherd",
            "minecraft:blade_pottery_sherd", "minecraft:explorer_pottery_sherd", "minecraft:heart_pottery_sherd",
            "minecraft:howl_pottery_sherd", "minecraft:prize_pottery_sherd", "minecraft:skull_pottery_sherd",
            "minecraft:flow_pottery_sherd", "minecraft:guster_pottery_sherd", "minecraft:brick");

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final Mode mode;
    private final List<LayerEntry> layers = new ArrayList<>();

    private int selectedLayerIdx = -1, colorIdx = 0, patternPresetIdx = 0, sherdPresetIdx = 0;
    private String patternText = "minecraft:stripe_top", backText = "", leftText = "", rightText = "", frontText = "", errorMessage = "";
    private Button colorCycleBtn;
    private EditBox boxA, boxB, boxC, boxD;
    private LayerListWidget layerList;

    public BannerPotteryEditScreen(
            Screen parent, HolderLookup.Provider registries, Identifier componentId,
            Tag initialTag, BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("旗幟/染料/陶罐編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.initialTag = initialTag;
        this.onSaved = onSaved;
        this.mode = switch (componentId.getPath()) {
            case "base_color" -> Mode.BASE_COLOR;
            case "dye" -> Mode.DYE;
            case "pot_decorations" -> Mode.POT_DECORATIONS;
            default -> Mode.BANNER_PATTERNS;
        };
        loadInitialTag();
    }

    private void loadInitialTag() {
        if (mode == Mode.BANNER_PATTERNS && initialTag instanceof ListTag lt) {
            for (Tag elem : lt) if (elem instanceof CompoundTag ct) {
                String p = ct.getStringOr("pattern", "");
                if (!p.isEmpty()) layers.add(new LayerEntry(p, findColorIndex(ct.getStringOr("color", "white"))));
            }
        } else if ((mode == Mode.BASE_COLOR || mode == Mode.DYE) && initialTag instanceof StringTag st) {
            colorIdx = findColorIndex(st.value());
        } else if (mode == Mode.POT_DECORATIONS && initialTag instanceof CompoundTag ct) {
            backText = readPotSide(ct, "back"); leftText = readPotSide(ct, "left");
            rightText = readPotSide(ct, "right"); frontText = readPotSide(ct, "front");
        }
    }

    private static int findColorIndex(String id) {
        for (int i = 0; i < DYE_COLORS.size(); i++) if (DYE_COLORS.get(i).id().equals(id)) return i;
        return 0;
    }

    private static String readPotSide(CompoundTag ct, String side) {
        Tag t = ct.get(side);
        if (t instanceof StringTag st) return st.value();
        return t instanceof CompoundTag itemCt ? itemCt.getStringOr("id", "") : "";
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2, boxW = Math.min(360, this.width - 32), leftX = centerX - boxW / 2;
        switch (mode) {
            case BANNER_PATTERNS -> initBannerWidgets(leftX, boxW);
            case BASE_COLOR, DYE -> initDyeWidgets(leftX, boxW);
            case POT_DECORATIONS -> initPotWidgets(leftX, boxW);
        }
        addBottomBar(this::addRenderableWidget, centerX, this.height - 26, this::saveAndClose, this::onClose, this::openRawSnbt);
    }

    private void initBannerWidgets(int leftX, int boxW) {
        int formY = this.height - 96;
        layerList = new LayerListWidget(this.minecraft, boxW, Math.max(52, formY - 36), 30, 18);
        layerList.setX(leftX);
        layerList.reload();
        addRenderableWidget(layerList);

        boxA = makeBox(font, this::addRenderableWidget, leftX, formY, boxW - 76, 18,
                "圖案 ID", patternText, "如 minecraft:stripe_top", v -> patternText = v);
        addBtn(this::addRenderableWidget, leftX + boxW - 72, formY, 72, 18, "常見圖案", b -> {
            patternPresetIdx = (patternPresetIdx + 1) % COMMON_PATTERNS.size();
            boxA.setValue(COMMON_PATTERNS.get(patternPresetIdx));
        });
        int row2Y = formY + 22;
        colorCycleBtn = addBtn(this::addRenderableWidget, leftX + 20, row2Y, 120, 18, colorLabel(colorIdx), b -> {
            colorIdx = (colorIdx + 1) % DYE_COLORS.size();
            b.setMessage(Component.literal(colorLabel(colorIdx)));
        });
        addBtn(this::addRenderableWidget, leftX + 144, row2Y, 50, 18, "+ 新增", b -> addOrUpdateLayer(false));
        addBtn(this::addRenderableWidget, leftX + 198, row2Y, 50, 18, "更新", b -> addOrUpdateLayer(true));
        addBtn(this::addRenderableWidget, leftX + 252, row2Y, 50, 18, "刪除", b -> removeSelectedLayer());
        if (boxW >= 354) addBtn(this::addRenderableWidget, leftX + 306, row2Y, 50, 18, "清空", b -> {
            layers.clear(); selectedLayerIdx = -1; layerList.reload();
        });
    }

    private void initDyeWidgets(int leftX, int boxW) {
        colorCycleBtn = addBtn(this::addRenderableWidget, leftX + 24, 42, boxW - 24, 20,
                "目前顏色: " + colorLabel(colorIdx), b -> {
                    colorIdx = (colorIdx + 1) % DYE_COLORS.size();
                    b.setMessage(Component.literal("目前顏色: " + colorLabel(colorIdx)));
                });
        int gap = 6, colW = (boxW - gap * 3) / 4;
        for (int i = 0; i < DYE_COLORS.size(); i++) {
            final int idx = i;
            int bx = leftX + (i % 4) * (colW + gap), by = 72 + (i / 4) * 24;
            addBtn(this::addRenderableWidget, bx, by, colW, 20, DYE_COLORS.get(i).label(), b -> {
                colorIdx = idx;
                colorCycleBtn.setMessage(Component.literal("目前顏色: " + colorLabel(idx)));
                errorMessage = "";
            });
        }
    }

    private void initPotWidgets(int leftX, int boxW) {
        int half = (boxW - 8) / 2;
        boxA = makeBox(font, this::addRenderableWidget, leftX, 48, half, 20, "背面 (back)", backText, "選填陶片或紅磚 ID", v -> { backText = v; errorMessage = ""; });
        boxB = makeBox(font, this::addRenderableWidget, leftX + half + 8, 48, half, 20, "左側 (left)", leftText, "選填陶片或紅磚 ID", v -> { leftText = v; errorMessage = ""; });
        boxC = makeBox(font, this::addRenderableWidget, leftX, 92, half, 20, "右側 (right)", rightText, "選填陶片或紅磚 ID", v -> { rightText = v; errorMessage = ""; });
        boxD = makeBox(font, this::addRenderableWidget, leftX + half + 8, 92, half, 20, "正面 (front)", frontText, "選填陶片或紅磚 ID", v -> { frontText = v; errorMessage = ""; });
        int pw = (boxW - 12) / 3;
        addBtn(this::addRenderableWidget, leftX, 126, pw, 20, "全部填紅磚", b -> setAllPotSides("minecraft:brick"));
        addBtn(this::addRenderableWidget, leftX + pw + 6, 126, pw, 20, "正面輪替陶片", b -> {
            sherdPresetIdx = (sherdPresetIdx + 1) % COMMON_SHERDS.size();
            boxD.setValue(COMMON_SHERDS.get(sherdPresetIdx));
        });
        addBtn(this::addRenderableWidget, leftX + (pw + 6) * 2, 126, pw, 20, "清空四面", b -> setAllPotSides(""));
    }

    private void setAllPotSides(String val) { boxA.setValue(val); boxB.setValue(val); boxC.setValue(val); boxD.setValue(val); }

    private static String colorLabel(int idx) { DyeInfo info = DYE_COLORS.get(idx); return info.label() + " (" + info.id() + ")"; }

    private void selectLayer(int idx) {
        if (idx < 0 || idx >= layers.size()) return;
        selectedLayerIdx = idx; patternText = layers.get(idx).pattern(); colorIdx = layers.get(idx).colorIdx();
        init();
    }

    private void addOrUpdateLayer(boolean update) {
        if (update && (selectedLayerIdx < 0 || selectedLayerIdx >= layers.size())) { errorMessage = "請先在清單中選取一層圖案"; return; }
        Identifier parsed = Identifier.tryParse(boxA.getValue().trim());
        if (parsed == null) { errorMessage = "圖案 ID 格式錯誤（例如 minecraft:stripe_top）"; return; }
        LayerEntry entry = new LayerEntry(parsed.toString(), colorIdx);
        if (update) layers.set(selectedLayerIdx, entry);
        else { layers.add(entry); selectedLayerIdx = layers.size() - 1; }
        errorMessage = ""; layerList.reload();
    }

    private void removeSelectedLayer() {
        if (selectedLayerIdx >= 0 && selectedLayerIdx < layers.size()) { layers.remove(selectedLayerIdx); selectedLayerIdx = -1; layerList.reload(); }
    }

    private Tag buildResultTagOrNull() {
        try {
            return switch (mode) {
                case BANNER_PATTERNS -> {
                    ListTag list = new ListTag();
                    for (LayerEntry e : layers) {
                        CompoundTag ct = new CompoundTag();
                        ct.putString("pattern", e.pattern());
                        ct.putString("color", DYE_COLORS.get(e.colorIdx()).id());
                        list.add(ct);
                    }
                    yield list;
                }
                case BASE_COLOR, DYE -> StringTag.valueOf(DYE_COLORS.get(colorIdx).id());
                case POT_DECORATIONS -> {
                    CompoundTag ct = new CompoundTag();
                    writePotSide(ct, "back", boxA.getValue()); writePotSide(ct, "left", boxB.getValue());
                    writePotSide(ct, "right", boxC.getValue()); writePotSide(ct, "front", boxD.getValue());
                    yield ct;
                }
            };
        } catch (IllegalArgumentException e) { errorMessage = e.getMessage(); return null; }
    }

    private void writePotSide(CompoundTag target, String side, String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) return;
        Identifier parsed = Identifier.tryParse(trimmed);
        if (parsed == null) throw new IllegalArgumentException(side + " 陶片物品 ID 無效: " + trimmed);
        if (initialTag instanceof CompoundTag src && src.get(side) instanceof CompoundTag origCt
                && parsed.toString().equals(origCt.getStringOr("id", ""))) {
            target.put(side, origCt.copy()); return;
        }
        target.putString(side, parsed.toString());
    }

    private void saveAndClose() {
        Tag result = buildResultTagOrNull();
        if (result == null) return;
        DataComponentType<?> type = switch (mode) {
            case BANNER_PATTERNS -> DataComponents.BANNER_PATTERNS;
            case BASE_COLOR -> DataComponents.BASE_COLOR;
            case DYE -> DataComponents.DYE;
            case POT_DECORATIONS -> DataComponents.POT_DECORATIONS;
        };
        DataResult<?> validation = ComponentCodecBridge.decodeValue(type, result, registries);
        if (validation.isError()) {
            errorMessage = "Codec 驗證失敗: " + validation.error().map(DataResult.Error::message).orElse("格式不相符");
            return;
        }
        onSaved.accept(componentId, result);
        onClose();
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
        int boxW = Math.min(360, this.width - 32), leftX = this.width / 2 - boxW / 2;
        if (mode == Mode.BANNER_PATTERNS) {
            int swY = this.height - 74;
            graphics.fill(leftX, swY, leftX + 16, swY + 18, 0xFFFFFFFF);
            graphics.fill(leftX + 1, swY + 1, leftX + 15, swY + 17, DYE_COLORS.get(colorIdx).rgb());
        } else if (mode == Mode.BASE_COLOR || mode == Mode.DYE) {
            graphics.fill(leftX, 42, leftX + 20, 62, 0xFFFFFFFF);
            graphics.fill(leftX + 1, 43, leftX + 19, 61, DYE_COLORS.get(colorIdx).rgb());
        } else {
            int half = (boxW - 8) / 2;
            graphics.text(this.font, "背面 (back):", leftX, 36, 0xFFCCCCCC);
            graphics.text(this.font, "左側 (left):", leftX + half + 8, 36, 0xFFCCCCCC);
            graphics.text(this.font, "右側 (right):", leftX, 80, 0xFFCCCCCC);
            graphics.text(this.font, "正面 (front):", leftX + half + 8, 80, 0xFFCCCCCC);
        }
        if (!errorMessage.isEmpty()) graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 42, 0xFFFF5555);
    }

    @Override
    public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }

    private final class LayerListWidget extends ObjectSelectionList<LayerListWidget.Row> {
        LayerListWidget(Minecraft mc, int w, int h, int y, int itemH) { super(mc, w, h, y, itemH); }
        @Override public int getRowWidth() { return Math.max(220, this.width - 20); }
        void reload() { clearEntries(); for (int i = 0; i < layers.size(); i++) addEntry(new Row(i, layers.get(i))); }

        final class Row extends ObjectSelectionList.Entry<Row> {
            private final int index;
            private final LayerEntry entry;
            Row(int index, LayerEntry entry) { this.index = index; this.entry = entry; }

            @Override
            //? if >=26.4 {
            public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
            //?} else {
            /*public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
            *///?}
                Font f = Minecraft.getInstance().font;
                int x = getContentX(), y = getContentY(), w = getContentWidth();
                if (index == selectedLayerIdx) graphics.fill(x, y, x + w, y + getContentHeight(), 0x553366AA);
                else if (hovered) graphics.fill(x, y, x + w, y + getContentHeight(), 0x33FFFFFF);
                DyeInfo dye = DYE_COLORS.get(entry.colorIdx());
                graphics.fill(x + 4, y + 3, x + 14, y + 13, 0xFFFFFFFF);
                graphics.fill(x + 5, y + 4, x + 13, y + 12, dye.rgb());
                graphics.text(f, f.plainSubstrByWidth("#" + (index + 1) + " " + entry.pattern() + " | " + dye.label(), w - 24), x + 18, y + 4, 0xFFEAEAEA);
            }

            @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) { setSelected(this); selectLayer(index); return true; }
            @Override public Component getNarration() { return Component.literal(entry.pattern()); }
        }
    }
}
