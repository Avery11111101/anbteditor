package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.SnbtUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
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
 * 配方、燃料/堆肥/村民食物/發射行為與 1.21.5+ 生物變體/顏色視覺化編輯器。
 */
public final class MiscVariantEditScreen extends Screen {

    private enum Mode { RECIPES, FUEL_MISC, MOB_VARIANT }

    private static final List<String> COMMON_RECIPES = List.of(
            "minecraft:oak_planks", "minecraft:stick", "minecraft:crafting_table",
            "minecraft:furnace", "minecraft:torch", "minecraft:bread", "minecraft:diamond_sword");

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final String path;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final Mode mode;
    private final List<String> recipes = new ArrayList<>();

    private boolean rawSnbtMode = false;
    private int selectedRecipeIdx = -1, presetIdx = 0;
    private String fieldAText = "", fieldBText = "", recipeText = "minecraft:oak_planks", errorMessage = "";
    private Tag workingTag = new CompoundTag();
    private EditBox boxA, boxB;
    private MultiLineEditBox snbtBox;
    private RecipeListWidget recipeList;

    public MiscVariantEditScreen(
            Screen parent, HolderLookup.Provider registries, Identifier componentId,
            Tag initialTag, BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("雜項/變體編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent; this.registries = registries; this.componentId = componentId;
        this.path = componentId.getPath(); this.initialTag = initialTag; this.onSaved = onSaved;
        this.mode = "recipes".equals(path) ? Mode.RECIPES
                : (MobVariantPresets.contains(path) ? Mode.MOB_VARIANT : Mode.FUEL_MISC);
        loadInitialTag();
    }

    private void loadInitialTag() {
        if (mode == Mode.RECIPES) {
            if (initialTag instanceof ListTag lt) {
                for (Tag elem : lt) if (elem instanceof StringTag st && !st.value().isEmpty()) recipes.add(st.value());
            }
            return;
        }
        if (mode == Mode.MOB_VARIANT) {
            List<String> presets = MobVariantPresets.get(path);
            fieldAText = initialTag instanceof StringTag st ? st.value() : (presets.isEmpty() ? "" : presets.get(0));
            return;
        }
        workingTag = initialTag != null ? initialTag.copy() : switch (path) {
            case "additional_trade_cost" -> IntTag.valueOf(0);
            case "dispense_behavior" -> StringTag.valueOf("minecraft:default");
            default -> new CompoundTag();
        };
        if ("dispense_behavior".equals(path) && !(workingTag instanceof StringTag)) rawSnbtMode = true;
        syncFuelQuickFromWorkingTag();
    }

    private void syncFuelQuickFromWorkingTag() {
        if ("additional_trade_cost".equals(path)) {
            fieldAText = workingTag instanceof NumericTag nt ? Integer.toString(nt.intValue()) : "0";
            return;
        }
        if ("dispense_behavior".equals(path)) {
            fieldAText = workingTag instanceof StringTag st ? st.value() : "";
            return;
        }
        CompoundTag ct = workingTag instanceof CompoundTag c ? c : new CompoundTag();
        switch (path) {
            case "compostable" -> fieldAText = readResolvableText(ct, "layers", "1");
            case "cooking_fuel" -> { fieldAText = readResolvableText(ct, "burn_time", "1600"); fieldBText = readResolvableText(ct, "speed_multiplier", "1"); }
            case "brewing_fuel" -> { fieldAText = readResolvableText(ct, "uses", "20"); fieldBText = readResolvableText(ct, "speed_multiplier", "1"); }
            case "villager_food" -> fieldAText = Integer.toString(Math.max(1, ct.getIntOr("nutrition", 1)));
            default -> {}
        }
    }

    private static String readResolvableText(CompoundTag ct, String key, String fallback) {
        Tag t = ct.get(key);
        if (t instanceof IntTag || t instanceof ByteTag || t instanceof ShortTag || t instanceof LongTag) return Integer.toString(((NumericTag) t).intValue());
        if (t instanceof NumericTag nt) return formatFloat(nt.floatValue());
        return t instanceof StringTag st ? st.value() : fallback;
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2, boxW = Math.min(368, this.width - 32), leftX = centerX - boxW / 2;
        switch (mode) {
            case RECIPES -> initRecipesWidgets(leftX, boxW);
            case MOB_VARIANT -> initVariantWidgets(leftX, boxW);
            case FUEL_MISC -> initFuelMiscWidgets(leftX, boxW);
        }
        addBottomBar(this::addRenderableWidget, centerX, this.height - 26, this::saveAndClose, this::onClose, this::openRawSnbt);
    }

    private void initRecipesWidgets(int leftX, int boxW) {
        int formY = this.height - 96;
        recipeList = new RecipeListWidget(this.minecraft, boxW, Math.max(48, formY - 36), 30, 18);
        recipeList.setX(leftX); recipeList.reload(); addRenderableWidget(recipeList);
        boxA = makeBox(font, this::addRenderableWidget, leftX, formY, boxW - 76, 18, "配方 ID", recipeText, "如 minecraft:oak_planks", v -> recipeText = v);
        addBtn(this::addRenderableWidget, leftX + boxW - 72, formY, 72, 18, "常見配方", b -> {
            presetIdx = (presetIdx + 1) % COMMON_RECIPES.size(); boxA.setValue(COMMON_RECIPES.get(presetIdx));
        });
        int row2Y = formY + 22;
        addBtn(this::addRenderableWidget, leftX, row2Y, 58, 18, "+ 新增", b -> addOrUpdateRecipe(false));
        addBtn(this::addRenderableWidget, leftX + 62, row2Y, 50, 18, "更新", b -> addOrUpdateRecipe(true));
        addBtn(this::addRenderableWidget, leftX + 116, row2Y, 50, 18, "刪除", b -> removeSelectedRecipe());
        addBtn(this::addRenderableWidget, leftX + 170, row2Y, 50, 18, "清空", b -> { recipes.clear(); selectedRecipeIdx = -1; recipeList.reload(); });
    }

    private void initVariantWidgets(int leftX, int boxW) {
        List<String> presets = MobVariantPresets.get(path);
        boxA = makeBox(font, this::addRenderableWidget, leftX, 46, boxW - 80, 18,
                "變體/顏色值", fieldAText, "輸入識別碼或點擊下方選項", v -> { fieldAText = v; errorMessage = ""; });
        addBtn(this::addRenderableWidget, leftX + boxW - 76, 46, 76, 18, "循環選項", b -> {
            if (presets.isEmpty()) return;
            presetIdx = (presets.indexOf(boxA.getValue().trim()) + 1) % presets.size();
            boxA.setValue(presets.get(presetIdx));
        });
        int cols = presets.stream().anyMatch(s -> s.length() > 14) ? 3 : 4, gap = 4, colW = (boxW - gap * (cols - 1)) / cols;
        for (int i = 0; i < Math.min(presets.size(), cols * 4); i++) {
            String val = presets.get(i), label = val.startsWith("minecraft:") ? val.substring("minecraft:".length()) : val;
            int bx = leftX + (i % cols) * (colW + gap), by = 74 + (i / cols) * 22;
            addBtn(this::addRenderableWidget, bx, by, colW, 18, font.plainSubstrByWidth(label, colW - 8), b -> { boxA.setValue(val); errorMessage = ""; });
        }
    }

    private void initFuelMiscWidgets(int leftX, int boxW) {
        addBtn(this::addRenderableWidget, leftX + boxW - 108, 28, 108, 18, rawSnbtMode ? "返回快捷欄位" : "切換進階 SNBT", b -> toggleSnbtMode());
        if (rawSnbtMode) {
            snbtBox = MultiLineEditBox.builder().setX(leftX).setY(52)
                    .setPlaceholder(Component.literal("輸入 SNBT 資料...")).build(this.font, boxW, Math.max(70, this.height - 96), Component.literal("SNBT"));
            snbtBox.setValue(SnbtUtils.toPrettySnbt(workingTag));
            addRenderableWidget(snbtBox);
            return;
        }
        String hintA = switch (path) {
            case "compostable" -> "堆肥層數整數 (1-8) 或參考 ID";
            case "cooking_fuel" -> "燃燒 Ticks 整數 (如 1600) 或參考 ID";
            case "brewing_fuel" -> "可用次數整數 (如 20) 或參考 ID";
            case "villager_food" -> "正整數營養值 (如 1)";
            case "additional_trade_cost" -> "整數成本 (如 5)";
            default -> "發射行為 ID (或切換進階 SNBT 編輯清單)";
        };
        boxA = makeBox(font, this::addRenderableWidget, leftX, 64, boxW, 18, "欄位 A", fieldAText, hintA, v -> { fieldAText = v; errorMessage = ""; });
        if ("cooking_fuel".equals(path) || "brewing_fuel".equals(path)) {
            boxB = makeBox(font, this::addRenderableWidget, leftX, 104, boxW, 18, "欄位 B", fieldBText, "浮點數倍率或資源 ID（如 1.0）", v -> { fieldBText = v; errorMessage = ""; });
        }
    }

    private void toggleSnbtMode() {
        try {
            if (rawSnbtMode) { workingTag = SnbtUtils.parseTag(snbtBox.getValue()); syncFuelQuickFromWorkingTag(); rawSnbtMode = false; }
            else { applyQuickToWorkingTag(); rawSnbtMode = true; }
            errorMessage = ""; init();
        } catch (Exception e) { errorMessage = e.getMessage(); }
    }

    private void applyQuickToWorkingTag() {
        if ("additional_trade_cost".equals(path)) { workingTag = IntTag.valueOf(parseIntStrict(boxA.getValue(), "額外交易成本")); return; }
        if ("dispense_behavior".equals(path)) {
            Identifier id = Identifier.tryParse(boxA.getValue().trim());
            if (id == null) throw new IllegalArgumentException("請輸入有效的發射行為資源 ID");
            workingTag = StringTag.valueOf(id.toString()); return;
        }
        CompoundTag ct = workingTag instanceof CompoundTag c ? c.copy() : new CompoundTag();
        switch (path) {
            case "compostable" -> writeResolvableInt(ct, "layers", boxA.getValue(), "堆肥層數 (layers)", 1);
            case "cooking_fuel" -> { writeResolvableInt(ct, "burn_time", boxA.getValue(), "燃燒時間 (burn_time)", 0); writeResolvableFloat(ct, "speed_multiplier", boxB.getValue(), "速度倍率 (speed_multiplier)"); }
            case "brewing_fuel" -> { writeResolvableInt(ct, "uses", boxA.getValue(), "可用次數 (uses)", 0); writeResolvableFloat(ct, "speed_multiplier", boxB.getValue(), "速度倍率 (speed_multiplier)"); }
            case "villager_food" -> {
                int val = parseNonNegativeInt(boxA.getValue(), "營養值 (nutrition)");
                if (val < 1) throw new IllegalArgumentException("營養值 (nutrition) 須大於 0");
                ct.putInt("nutrition", val);
            }
            default -> {}
        }
        workingTag = ct;
    }

    private static void writeResolvableInt(CompoundTag ct, String key, String raw, String label, int min) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.matches("-?\\d+")) {
            int v = Integer.parseInt(trimmed);
            if (v < min) throw new IllegalArgumentException(label + " 不可小於 " + min);
            ct.putInt(key, v); return;
        }
        Identifier id = Identifier.tryParse(trimmed);
        if (id == null) throw new IllegalArgumentException(label + " 須為整數或有效資源 ID");
        ct.putString(key, id.toString());
    }

    private static void writeResolvableFloat(CompoundTag ct, String key, String raw, String label) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.matches("-?\\d+(\\.\\d+)?[fFdD]?")) { ct.putFloat(key, parseNonNegativeFloat(trimmed.replaceAll("[fFdD]$", ""), label)); return; }
        Identifier id = Identifier.tryParse(trimmed);
        if (id == null) throw new IllegalArgumentException(label + " 須為非負浮點數或有效資源 ID");
        ct.putString(key, id.toString());
    }

    private void selectRecipe(int idx) { if (idx >= 0 && idx < recipes.size()) { selectedRecipeIdx = idx; recipeText = recipes.get(idx); init(); } }

    private void addOrUpdateRecipe(boolean update) {
        if (update && (selectedRecipeIdx < 0 || selectedRecipeIdx >= recipes.size())) { errorMessage = "請先在清單中選取一筆配方"; return; }
        Identifier parsed = Identifier.tryParse(boxA.getValue().trim());
        if (parsed == null) { errorMessage = "配方 ID 格式錯誤（如 minecraft:oak_planks）"; return; }
        if (update) recipes.set(selectedRecipeIdx, parsed.toString());
        else { recipes.add(parsed.toString()); selectedRecipeIdx = recipes.size() - 1; }
        errorMessage = ""; recipeList.reload();
    }

    private void removeSelectedRecipe() { if (selectedRecipeIdx >= 0 && selectedRecipeIdx < recipes.size()) { recipes.remove(selectedRecipeIdx); selectedRecipeIdx = -1; recipeList.reload(); } }

    private Tag buildResultTagOrNull() {
        try {
            if (mode == Mode.RECIPES) {
                ListTag lt = new ListTag();
                for (String r : recipes) lt.add(StringTag.valueOf(r));
                return lt;
            }
            if (mode == Mode.MOB_VARIANT) {
                String val = boxA.getValue().trim();
                if (val.isEmpty()) throw new IllegalArgumentException("請輸入或選擇變體/顏色值");
                return StringTag.valueOf(val);
            }
            if (rawSnbtMode) workingTag = SnbtUtils.parseTag(snbtBox.getValue());
            else applyQuickToWorkingTag();
            return workingTag.copy();
        } catch (Exception e) { errorMessage = e.getMessage(); return null; }
    }

    private void saveAndClose() {
        Tag result = buildResultTagOrNull();
        if (result != null && validateAndSave(registries, componentId, result, onSaved, err -> errorMessage = err)) onClose();
    }

    private void openRawSnbt() {
        Tag current = buildResultTagOrNull();
        Tag fallback = current != null ? current : (initialTag != null ? initialTag : (mode == Mode.RECIPES ? new ListTag() : new CompoundTag()));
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
        if (mode == Mode.MOB_VARIANT) graphics.text(this.font, "變體 / 顏色值 (StringTag):", leftX, 34, 0xFFCCCCCC);
        else if (mode == Mode.FUEL_MISC && !rawSnbtMode) {
            String labelA = switch (path) {
                case "compostable" -> "堆肥層數 / ID (layers):";
                case "cooking_fuel" -> "燃燒時間 (burn_time):";
                case "brewing_fuel" -> "可用次數 (uses):";
                case "villager_food" -> "村民營養值 (nutrition):";
                case "additional_trade_cost" -> "額外交易成本 (整數):";
                default -> "發射行為 ID (dispense_behavior):";
            };
            graphics.text(this.font, labelA, leftX, 52, 0xFFCCCCCC);
            if ("cooking_fuel".equals(path) || "brewing_fuel".equals(path)) graphics.text(this.font, "速度倍率 (speed_multiplier):", leftX, 92, 0xFFCCCCCC);
        }
        if (!errorMessage.isEmpty()) graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 40, 0xFFFF5555);
    }

    @Override public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }

    private final class RecipeListWidget extends ObjectSelectionList<RecipeListWidget.Row> {
        RecipeListWidget(Minecraft mc, int w, int h, int y, int itemH) { super(mc, w, h, y, itemH); }
        @Override public int getRowWidth() { return Math.max(220, this.width - 20); }
        void reload() { clearEntries(); for (int i = 0; i < recipes.size(); i++) addEntry(new Row(i, recipes.get(i))); }

        final class Row extends ObjectSelectionList.Entry<Row> {
            private final int index;
            private final String recipeId;
            Row(int index, String recipeId) { this.index = index; this.recipeId = recipeId; }

            @Override
            //? if >=26.4 {
            public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
            //?} else {
            /*public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
            *///?}
                Font f = Minecraft.getInstance().font;
                int x = getContentX(), y = getContentY(), w = getContentWidth();
                if (index == selectedRecipeIdx) graphics.fill(x, y, x + w, y + getContentHeight(), 0x553366AA);
                else if (hovered) graphics.fill(x, y, x + w, y + getContentHeight(), 0x33FFFFFF);
                graphics.text(f, f.plainSubstrByWidth("#" + (index + 1) + " " + recipeId, w - 10), x + 5, y + 4, 0xFFEAEAEA);
            }

            @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) { setSelected(this); selectRecipe(index); return true; }
            @Override public Component getNarration() { return Component.literal(recipeId); }
        }
    }
}
