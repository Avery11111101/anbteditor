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

import java.util.*;
import java.util.function.BiConsumer;

import static com.avery.anbteditor.client.ui.component.ComponentUiHelper.*;

/**
 * 煙火與煙火之星視覺化編輯器：
 * 支援 minecraft:firework_explosion 與 minecraft:fireworks。
 */
public final class FireworksEditScreen extends Screen {

    private static final List<String> SHAPES = List.of("small_ball", "large_ball", "star", "creeper", "burst");
    private static final Map<String, String> SHAPE_LABELS = Map.of(
            "small_ball", "小型球狀", "large_ball", "大型球狀",
            "star", "星形", "creeper", "苦力怕臉", "burst", "爆裂");
    private static final List<String> PRESET_HEX = List.of(
            "#B02E26", "#F9801D", "#FED83D", "#80C71F",
            "#3AB3DA", "#3C44AA", "#8932B8", "#F38BAA", "#F9FFFE", "#1D1D21");

    private static final class ExplosionEntry {
        String shape;
        List<Integer> colors, fadeColors;
        boolean hasTrail, hasTwinkle;

        ExplosionEntry(String shape, List<Integer> colors, List<Integer> fadeColors, boolean hasTrail, boolean hasTwinkle) {
            this.shape = shape;
            this.colors = new ArrayList<>(colors);
            this.fadeColors = new ArrayList<>(fadeColors);
            this.hasTrail = hasTrail;
            this.hasTwinkle = hasTwinkle;
        }

        CompoundTag toTag() {
            CompoundTag ct = new CompoundTag();
            ct.putString("shape", shape);
            if (!colors.isEmpty()) ct.putIntArray("colors", colors.stream().mapToInt(Integer::intValue).toArray());
            if (!fadeColors.isEmpty()) ct.putIntArray("fade_colors", fadeColors.stream().mapToInt(Integer::intValue).toArray());
            ct.putBoolean("has_trail", hasTrail);
            ct.putBoolean("has_twinkle", hasTwinkle);
            return ct;
        }

        static ExplosionEntry fromTag(CompoundTag ct) {
            String s = ct.getStringOr("shape", "small_ball");
            if (!SHAPES.contains(s)) s = "small_ball";
            return new ExplosionEntry(s, readColorList(ct, "colors"), readColorList(ct, "fade_colors"),
                    ct.getBooleanOr("has_trail", false), ct.getBooleanOr("has_twinkle", false));
        }
    }

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final boolean fireworksMode;
    private final List<ExplosionEntry> explosions = new ArrayList<>();

    private int flightDuration = 1, selectedIdx = -1, presetColorIdx = 0;
    private String formShape = "small_ball", colorsText = "#B02E26", fadeColorsText = "", errorMessage = "";
    private boolean hasTrail = false, hasTwinkle = false;
    private EditBox flightBox, colorsBox, fadeBox;
    private Button shapeBtn;
    private ExplosionListWidget listWidget;

    public FireworksEditScreen(
            Screen parent, HolderLookup.Provider registries, Identifier componentId,
            Tag initialTag, BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("煙火編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent; this.registries = registries; this.componentId = componentId;
        this.initialTag = initialTag; this.onSaved = onSaved;
        this.fireworksMode = "fireworks".equals(componentId.getPath());
        loadInitialTag();
    }

    private void loadInitialTag() {
        if (!(initialTag instanceof CompoundTag ct)) return;
        if (fireworksMode) {
            flightDuration = Math.clamp(ct.getIntOr("flight_duration", 1), 1, 3);
            for (Tag elem : ct.getListOrEmpty("explosions")) {
                if (elem instanceof CompoundTag expCt) explosions.add(ExplosionEntry.fromTag(expCt));
            }
            if (!explosions.isEmpty()) loadEntryToForm(explosions.get(0));
        } else {
            loadEntryToForm(ExplosionEntry.fromTag(ct));
        }
    }

    private void loadEntryToForm(ExplosionEntry e) {
        formShape = e.shape; colorsText = formatHexList(e.colors);
        fadeColorsText = formatHexList(e.fadeColors); hasTrail = e.hasTrail; hasTwinkle = e.hasTwinkle;
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2, boxW = Math.min(368, this.width - 32), leftX = centerX - boxW / 2;
        if (fireworksMode) initFireworksWidgets(leftX, boxW);
        else initExplosionWidgets(leftX, boxW);
        addBottomBar(this::addRenderableWidget, centerX, this.height - 26, this::saveAndClose, this::onClose, this::openRawSnbt);
    }

    private void initExplosionWidgets(int leftX, int boxW) {
        shapeBtn = addBtn(this::addRenderableWidget, leftX, 42, boxW, 20, shapeLabel(formShape), b -> cycleShape());
        int half = (boxW - 6) / 2;
        addToggle(this::addRenderableWidget, leftX, 68, half, 20, "拖尾 (trail)", () -> hasTrail, v -> hasTrail = v);
        addToggle(this::addRenderableWidget, leftX + half + 6, 68, half, 20, "閃爍 (twinkle)", () -> hasTwinkle, v -> hasTwinkle = v);
        colorsBox = makeBox(font, this::addRenderableWidget, leftX, 108, boxW - 76, 18,
                "主色清單", colorsText, "Hex 以逗號分隔，如 #FF3333, #FED83D", v -> { colorsText = v; errorMessage = ""; });
        addBtn(this::addRenderableWidget, leftX + boxW - 72, 108, 72, 18, "加入常用色", b -> appendPresetHex(colorsBox));
        fadeBox = makeBox(font, this::addRenderableWidget, leftX, 146, boxW - 76, 18,
                "淡出色清單", fadeColorsText, "選填 Hex 逗號清單", v -> { fadeColorsText = v; errorMessage = ""; });
        addBtn(this::addRenderableWidget, leftX + boxW - 72, 146, 72, 18, "加入常用色", b -> appendPresetHex(fadeBox));
    }

    private void initFireworksWidgets(int leftX, int boxW) {
        addBtn(this::addRenderableWidget, leftX + 102, 28, 22, 18, "-", b -> adjustFlight(-1));
        flightBox = makeBox(font, this::addRenderableWidget, leftX + 128, 28, 36, 18,
                "飛行時間", Integer.toString(flightDuration), "1-3", v -> errorMessage = "");
        addBtn(this::addRenderableWidget, leftX + 168, 28, 22, 18, "+", b -> adjustFlight(1));

        int formY = this.height - 98;
        listWidget = new ExplosionListWidget(this.minecraft, boxW, Math.max(44, formY - 56), 50, 18);
        listWidget.setX(leftX); listWidget.reload(); addRenderableWidget(listWidget);

        int shapeW = boxW - 152;
        shapeBtn = addBtn(this::addRenderableWidget, leftX, formY, shapeW, 18, shapeLabel(formShape), b -> cycleShape());
        addToggle(this::addRenderableWidget, leftX + shapeW + 4, formY, 72, 18, "拖尾", () -> hasTrail, v -> hasTrail = v);
        addToggle(this::addRenderableWidget, leftX + shapeW + 80, formY, 72, 18, "閃爍", () -> hasTwinkle, v -> hasTwinkle = v);

        int half = (boxW - 6) / 2, row2Y = formY + 21, row3Y = formY + 42;
        colorsBox = makeBox(font, this::addRenderableWidget, leftX, row2Y, half, 18,
                "主色 Hex", colorsText, "主色如 #FF3333, #FED83D", v -> { colorsText = v; errorMessage = ""; });
        fadeBox = makeBox(font, this::addRenderableWidget, leftX + half + 6, row2Y, half, 18,
                "淡出色 Hex", fadeColorsText, "淡出色 (選填)", v -> { fadeColorsText = v; errorMessage = ""; });

        addBtn(this::addRenderableWidget, leftX, row3Y, 54, 18, "+ 新增", b -> addOrUpdateExplosion(false));
        addBtn(this::addRenderableWidget, leftX + 58, row3Y, 46, 18, "更新", b -> addOrUpdateExplosion(true));
        addBtn(this::addRenderableWidget, leftX + 108, row3Y, 46, 18, "刪除", b -> removeSelectedExplosion());
        addBtn(this::addRenderableWidget, leftX + 158, row3Y, 46, 18, "清空", b -> { explosions.clear(); selectedIdx = -1; listWidget.reload(); });
        addBtn(this::addRenderableWidget, leftX + 208, row3Y, Math.max(64, boxW - 208), 18, "+常用主色", b -> appendPresetHex(colorsBox));
    }

    private void adjustFlight(int delta) {
        int cur = flightDuration;
        try { cur = Integer.parseInt(flightBox.getValue().trim()); } catch (NumberFormatException ignored) {}
        flightDuration = Math.clamp(cur + delta, 1, 3);
        flightBox.setValue(Integer.toString(flightDuration));
    }

    private void cycleShape() {
        formShape = SHAPES.get((SHAPES.indexOf(formShape) + 1) % SHAPES.size());
        if (shapeBtn != null) shapeBtn.setMessage(Component.literal(shapeLabel(formShape)));
    }

    private static String shapeLabel(String shape) {
        return "形狀: " + SHAPE_LABELS.getOrDefault(shape, shape) + " (" + shape + ")";
    }

    private void appendPresetHex(EditBox target) {
        String hex = PRESET_HEX.get(presetColorIdx);
        presetColorIdx = (presetColorIdx + 1) % PRESET_HEX.size();
        String cur = target.getValue().trim();
        target.setValue(cur.isEmpty() ? hex : cur + ", " + hex);
    }

    private void selectRow(int idx) {
        if (idx < 0 || idx >= explosions.size()) return;
        selectedIdx = idx; loadEntryToForm(explosions.get(idx)); init();
    }

    private ExplosionEntry parseFormEntry() {
        return new ExplosionEntry(formShape, parseHexList(colorsBox.getValue(), "主色 (colors)"),
                parseHexList(fadeBox.getValue(), "淡出色 (fade_colors)"), hasTrail, hasTwinkle);
    }

    private void addOrUpdateExplosion(boolean update) {
        if (update && (selectedIdx < 0 || selectedIdx >= explosions.size())) { errorMessage = "請先在清單中選取一筆爆炸效果"; return; }
        try {
            ExplosionEntry entry = parseFormEntry();
            if (update) explosions.set(selectedIdx, entry);
            else { explosions.add(entry); selectedIdx = explosions.size() - 1; }
            errorMessage = ""; listWidget.reload();
        } catch (IllegalArgumentException e) { errorMessage = e.getMessage(); }
    }

    private void removeSelectedExplosion() {
        if (selectedIdx >= 0 && selectedIdx < explosions.size()) { explosions.remove(selectedIdx); selectedIdx = -1; listWidget.reload(); }
    }

    private Tag buildResultTagOrNull() {
        try {
            if (!fireworksMode) return parseFormEntry().toTag();
            int flight = parseIntStrict(flightBox.getValue(), "飛行時間 (flight_duration)");
            if (flight < 1 || flight > 3) throw new IllegalArgumentException("飛行時間 (flight_duration) 須介於 1 至 3");
            CompoundTag ct = new CompoundTag();
            ct.putInt("flight_duration", flight);
            ListTag expList = new ListTag();
            for (ExplosionEntry entry : explosions) expList.add(entry.toTag());
            ct.put("explosions", expList);
            return ct;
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

    private static List<Integer> readColorList(CompoundTag ct, String key) {
        List<Integer> out = new ArrayList<>();
        Tag t = ct.get(key);
        if (t instanceof IntArrayTag iat) for (int v : iat.getAsIntArray()) out.add(v & 0x00FFFFFF);
        else if (t instanceof ListTag lt) for (Tag elem : lt) if (elem instanceof NumericTag nt) out.add(nt.intValue() & 0x00FFFFFF);
        return out;
    }

    private static String formatHexList(List<Integer> colors) {
        List<String> parts = new ArrayList<>(colors.size());
        for (int c : colors) parts.add(String.format(Locale.ROOT, "#%06X", c & 0x00FFFFFF));
        return String.join(", ", parts);
    }

    private static List<Integer> parseHexList(String raw, String fieldLabel) {
        List<Integer> list = new ArrayList<>();
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) return list;
        for (String part : trimmed.split(",")) {
            String token = part.trim();
            if (token.isEmpty()) continue;
            if (token.startsWith("#")) token = token.substring(1);
            else if (token.startsWith("0x") || token.startsWith("0X")) token = token.substring(2);
            if (token.isEmpty() || token.length() > 6) throw new IllegalArgumentException(fieldLabel + " Hex 格式錯誤: " + part.trim());
            try { list.add(Integer.parseInt(token, 16) & 0x00FFFFFF); }
            catch (NumberFormatException e) { throw new IllegalArgumentException(fieldLabel + " 包含無效色碼: " + part.trim()); }
        }
        return list;
    }

    @Override
    //? if >=26.4 {
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
    //?} else {
    /*public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    *///?}
        graphics.centeredText(this.font, this.title, this.width / 2, 10, 0xFFFFFFFF);
        int boxW = Math.min(368, this.width - 32), leftX = this.width / 2 - boxW / 2;
        if (fireworksMode) graphics.text(this.font, "飛行時間 (1-3):", leftX, 33, 0xFFCCCCCC);
        else {
            graphics.text(this.font, "主色清單 (colors，Hex 逗號分隔):", leftX, 96, 0xFFCCCCCC);
            graphics.text(this.font, "淡出色清單 (fade_colors，選填):", leftX, 134, 0xFFCCCCCC);
        }
        if (!errorMessage.isEmpty()) graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 37, 0xFFFF5555);
    }

    @Override public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }

    private final class ExplosionListWidget extends ObjectSelectionList<ExplosionListWidget.Row> {
        ExplosionListWidget(Minecraft mc, int w, int h, int y, int itemH) { super(mc, w, h, y, itemH); }
        @Override public int getRowWidth() { return Math.max(220, this.width - 20); }
        void reload() { clearEntries(); for (int i = 0; i < explosions.size(); i++) addEntry(new Row(i, explosions.get(i))); }

        final class Row extends ObjectSelectionList.Entry<Row> {
            private final int index;
            private final ExplosionEntry entry;
            Row(int index, ExplosionEntry entry) { this.index = index; this.entry = entry; }

            private String summary() {
                String flags = (entry.hasTrail ? " [拖尾]" : "") + (entry.hasTwinkle ? " [閃爍]" : "");
                return "#" + (index + 1) + " " + SHAPE_LABELS.getOrDefault(entry.shape, entry.shape)
                        + " | 主色:" + entry.colors.size() + " 淡出:" + entry.fadeColors.size() + flags;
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
                int previewColor = entry.colors.isEmpty() ? 0xFF888888 : (0xFF000000 | entry.colors.get(0));
                graphics.fill(x + 4, y + 4, x + 12, y + 12, previewColor);
                graphics.text(f, f.plainSubstrByWidth(summary(), w - 20), x + 16, y + 4, 0xFFEAEAEA);
            }

            @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) { setSelected(this); selectRow(index); return true; }
            @Override public Component getNarration() { return Component.literal(summary()); }
        }
    }
}
