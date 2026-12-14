package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import com.mojang.serialization.DataResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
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
 * 方塊互動、冒險限制與鎖定組件視覺化編輯器：
 * 支援 minecraft:can_place_on、minecraft:can_break、minecraft:block_state、
 * minecraft:debug_stick_state 與 minecraft:lock。
 */
public final class BlockPredicateEditScreen extends Screen {

    private enum Mode { CAN_PLACE_ON, CAN_BREAK, BLOCK_STATE, DEBUG_STICK_STATE, LOCK }

    private record PredicateEntry(String blocks, String stateText, CompoundTag extra) {
        CompoundTag toTag() {
            CompoundTag pt = new CompoundTag();
            copyIfPresent(extra, pt, "nbt", "components", "predicates");
            if (!blocks.isBlank()) pt.put("blocks", parseHolderSetTag(blocks, "方塊/標籤 (blocks)"));
            CompoundTag stateTag = parseStatePairs(stateText);
            if (!stateTag.isEmpty()) pt.put("state", stateTag);
            if (pt.isEmpty()) throw new IllegalArgumentException("謂詞不可完全為空，請至少填寫方塊或狀態");
            return pt;
        }
    }

    private record KvEntry(String key, String value) {}

    private static final List<String> BLOCK_PRESETS = List.of(
            "minecraft:stone", "#minecraft:mineable/pickaxe", "#minecraft:logs", "minecraft:oak_planks", "minecraft:obsidian");
    private static final List<String[]> KV_PRESETS_STATE = List.of(
            new String[]{"facing", "north"}, new String[]{"lit", "true"},
            new String[]{"open", "true"}, new String[]{"waterlogged", "false"});
    private static final List<String[]> KV_PRESETS_DEBUG = List.of(
            new String[]{"minecraft:oak_stairs", "facing"}, new String[]{"minecraft:redstone_lamp", "lit"},
            new String[]{"minecraft:oak_door", "open"}, new String[]{"minecraft:chest", "facing"});

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final Mode mode;
    private final List<PredicateEntry> predicates = new ArrayList<>();
    private final List<KvEntry> kvEntries = new ArrayList<>();

    private int selectedIdx = -1, presetIdx = 0;
    private String fieldAText = "", fieldBText = "", errorMessage = "";
    private EditBox boxA, boxB;
    private EntryListWidget listWidget;

    public BlockPredicateEditScreen(Screen parent, HolderLookup.Provider registries, Identifier componentId, Tag initialTag, BiConsumer<Identifier, Tag> onSaved) {
        super(Component.literal("方塊/鎖定編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent; this.registries = registries; this.componentId = componentId;
        this.initialTag = initialTag; this.onSaved = onSaved;
        this.mode = switch (componentId.getPath()) {
            case "can_break" -> Mode.CAN_BREAK;
            case "block_state" -> Mode.BLOCK_STATE;
            case "debug_stick_state" -> Mode.DEBUG_STICK_STATE;
            case "lock" -> Mode.LOCK;
            default -> Mode.CAN_PLACE_ON;
        };
        loadInitialTag();
    }

    private boolean isPredMode() { return mode == Mode.CAN_PLACE_ON || mode == Mode.CAN_BREAK; }

    private void loadInitialTag() {
        if (isPredMode()) {
            if (initialTag instanceof ListTag lt) { for (Tag t : lt) if (t instanceof CompoundTag ct) addPredicateFromTag(ct); }
            else if (initialTag instanceof CompoundTag ct) {
                if (ct.get("predicates") instanceof ListTag lt) { for (Tag t : lt) if (t instanceof CompoundTag p) addPredicateFromTag(p); }
                else if (!ct.isEmpty()) addPredicateFromTag(ct);
            }
            fieldAText = "minecraft:stone";
        } else if (mode == Mode.LOCK) {
            if (initialTag instanceof CompoundTag ct) {
                fieldAText = readHolderSetText(ct, "items", "");
                if (ct.get("components") instanceof CompoundTag comps) {
                    Tag nt = comps.get("minecraft:custom_name");
                    if (nt instanceof StringTag st) fieldBText = st.value();
                    else if (nt != null) ComponentCodecBridge.decodeValue(DataComponents.CUSTOM_NAME, nt, registries).result().ifPresent(c -> fieldBText = c.getString());
                }
            }
        } else {
            if (initialTag instanceof CompoundTag ct) for (String k : ct.keySet()) kvEntries.add(new KvEntry(k, ct.getStringOr(k, "")));
            fieldAText = mode == Mode.DEBUG_STICK_STATE ? "minecraft:oak_stairs" : "facing";
            fieldBText = mode == Mode.DEBUG_STICK_STATE ? "facing" : "north";
        }
    }

    private void addPredicateFromTag(CompoundTag pt) {
        String blk = readHolderSetText(pt, "blocks", "");
        StringBuilder sb = new StringBuilder();
        if (pt.get("state") instanceof CompoundTag st) {
            for (String k : st.keySet()) if (st.get(k) instanceof StringTag val) {
                if (!sb.isEmpty()) sb.append(", ");
                sb.append(k).append("=").append(val.value());
            }
        }
        CompoundTag extra = new CompoundTag();
        copyIfPresent(pt, extra, "nbt", "components", "predicates");
        predicates.add(new PredicateEntry(blk, sb.toString(), extra));
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2, boxW = Math.min(360, this.width - 32), leftX = centerX - boxW / 2;
        if (mode == Mode.LOCK) initLockWidgets(leftX, boxW);
        else initListWidgets(leftX, boxW);
        addBottomBar(this::addRenderableWidget, centerX, this.height - 26, this::saveAndClose, this::onClose, this::openRawSnbt);
    }

    private void initListWidgets(int leftX, int boxW) {
        int formY = this.height - 96;
        listWidget = new EntryListWidget(this.minecraft, boxW, Math.max(52, formY - 36), 30, 18);
        listWidget.setX(leftX); listWidget.reload(); addRenderableWidget(listWidget);
        int half = (boxW - 76) / 2;
        if (isPredMode()) {
            boxA = makeBox(font, this::addRenderableWidget, leftX, formY, boxW - 76, 18, "方塊 ID 或標籤", fieldAText, "方塊 ID / #標籤 / 逗號分隔", v -> fieldAText = v);
            addBtn(this::addRenderableWidget, leftX + boxW - 72, formY, 72, 18, "常見方塊", b -> {
                presetIdx = (presetIdx + 1) % BLOCK_PRESETS.size(); boxA.setValue(BLOCK_PRESETS.get(presetIdx));
            });
            boxB = makeBox(font, this::addRenderableWidget, leftX, formY + 22, boxW, 18, "方塊狀態 (選填)", fieldBText, "選填 state: facing=north, lit=true", v -> fieldBText = v);
        } else {
            String hK = mode == Mode.DEBUG_STICK_STATE ? "方塊 ID (如 minecraft:oak_stairs)" : "屬性鍵 (如 facing)";
            String hV = mode == Mode.DEBUG_STICK_STATE ? "屬性名 (如 facing)" : "屬性值 (如 north)";
            boxA = makeBox(font, this::addRenderableWidget, leftX, formY, half, 18, "鍵", fieldAText, hK, v -> fieldAText = v);
            boxB = makeBox(font, this::addRenderableWidget, leftX + half + 4, formY, half, 18, "值", fieldBText, hV, v -> fieldBText = v);
            addBtn(this::addRenderableWidget, leftX + half * 2 + 8, formY, 68, 18, "常見範例", b -> {
                var list = mode == Mode.DEBUG_STICK_STATE ? KV_PRESETS_DEBUG : KV_PRESETS_STATE;
                presetIdx = (presetIdx + 1) % list.size(); boxA.setValue(list.get(presetIdx)[0]); boxB.setValue(list.get(presetIdx)[1]);
            });
        }
        int actY = formY + (isPredMode() ? 44 : 24);
        addBtn(this::addRenderableWidget, leftX, actY, 64, 18, "+ 新增", b -> addOrUpdateRow(false));
        addBtn(this::addRenderableWidget, leftX + 68, actY, 68, 18, "更新選取", b -> addOrUpdateRow(true));
        addBtn(this::addRenderableWidget, leftX + 140, actY, 68, 18, "刪除選取", b -> removeSelectedRow());
        addBtn(this::addRenderableWidget, leftX + 212, actY, 68, 18, "清空列表", b -> { predicates.clear(); kvEntries.clear(); selectedIdx = -1; listWidget.reload(); });
    }

    private void initLockWidgets(int leftX, int boxW) {
        boxA = makeBox(font, this::addRenderableWidget, leftX, 50, boxW, 20,
                "鎖定物品 ID", fieldAText, "選填，如 minecraft:tripwire_hook 或 #minecraft:keys", v -> { fieldAText = v; errorMessage = ""; });
        int gap = 6, pw = (boxW - gap * 2) / 3;
        addBtn(this::addRenderableWidget, leftX, 74, pw, 18, "絆線鉤", b -> boxA.setValue("minecraft:tripwire_hook"));
        addBtn(this::addRenderableWidget, leftX + pw + gap, 74, pw, 18, "命名牌", b -> boxA.setValue("minecraft:name_tag"));
        addBtn(this::addRenderableWidget, leftX + (pw + gap) * 2, 74, pw, 18, "清空物品", b -> boxA.setValue(""));
        boxB = makeBox(font, this::addRenderableWidget, leftX, 118, boxW - 76, 20,
                "自訂名稱", fieldBText, "選填，解鎖鑰匙需具備的名稱 (custom_name)", v -> { fieldBText = v; errorMessage = ""; });
        addBtn(this::addRenderableWidget, leftX + boxW - 72, 118, 72, 20, "清空名稱", b -> boxB.setValue(""));
    }

    private void selectRow(int idx) {
        selectedIdx = idx;
        if (isPredMode() && idx >= 0 && idx < predicates.size()) {
            fieldAText = predicates.get(idx).blocks();
            fieldBText = predicates.get(idx).stateText();
        } else if (!isPredMode() && idx >= 0 && idx < kvEntries.size()) {
            fieldAText = kvEntries.get(idx).key();
            fieldBText = kvEntries.get(idx).value();
        } else return;
        init();
    }

    private void addOrUpdateRow(boolean update) {
        int size = isPredMode() ? predicates.size() : kvEntries.size();
        if (update && (selectedIdx < 0 || selectedIdx >= size)) { errorMessage = "請先在清單中選取一筆項目"; return; }
        try {
            if (isPredMode()) {
                CompoundTag extra = (update && selectedIdx < predicates.size()) ? predicates.get(selectedIdx).extra() : new CompoundTag();
                PredicateEntry entry = new PredicateEntry(boxA.getValue().trim(), boxB.getValue().trim(), extra);
                entry.toTag();
                if (update) predicates.set(selectedIdx, entry);
                else { predicates.add(entry); selectedIdx = predicates.size() - 1; }
            } else {
                String k = boxA.getValue().trim(), v = boxB.getValue().trim();
                if (k.isEmpty() || v.isEmpty()) throw new IllegalArgumentException("鍵與值皆不可為空");
                if (mode == Mode.DEBUG_STICK_STATE) {
                    Identifier parsed = Identifier.tryParse(k);
                    if (parsed == null) throw new IllegalArgumentException("方塊 ID 格式錯誤: " + k);
                    k = parsed.toString();
                }
                KvEntry entry = new KvEntry(k, v);
                if (update) kvEntries.set(selectedIdx, entry);
                else { kvEntries.add(entry); selectedIdx = kvEntries.size() - 1; }
            }
            errorMessage = "";
            listWidget.reload();
        } catch (IllegalArgumentException e) { errorMessage = e.getMessage(); }
    }

    private void removeSelectedRow() {
        if (isPredMode() && selectedIdx >= 0 && selectedIdx < predicates.size()) predicates.remove(selectedIdx);
        else if (!isPredMode() && selectedIdx >= 0 && selectedIdx < kvEntries.size()) kvEntries.remove(selectedIdx);
        selectedIdx = -1;
        listWidget.reload();
    }

    private static CompoundTag parseStatePairs(String raw) {
        CompoundTag st = new CompoundTag();
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) return st;
        for (String part : trimmed.split(",")) {
            String item = part.trim();
            if (item.isEmpty()) continue;
            int eq = item.indexOf('=');
            if (eq <= 0 || eq == item.length() - 1) throw new IllegalArgumentException("state 格式錯誤，應為 key=value");
            st.putString(item.substring(0, eq).trim(), item.substring(eq + 1).trim());
        }
        return st;
    }

    private Tag buildResultTagOrNull() {
        try {
            return switch (mode) {
                case CAN_PLACE_ON, CAN_BREAK -> {
                    if (predicates.isEmpty()) throw new IllegalArgumentException("請至少新增一筆方塊謂詞");
                    if (predicates.size() == 1) yield predicates.get(0).toTag();
                    ListTag list = new ListTag();
                    for (PredicateEntry p : predicates) list.add(p.toTag());
                    yield list;
                }
                case BLOCK_STATE, DEBUG_STICK_STATE -> {
                    CompoundTag ct = new CompoundTag();
                    for (KvEntry kv : kvEntries) ct.putString(kv.key(), kv.value());
                    yield ct;
                }
                case LOCK -> {
                    CompoundTag ct = new CompoundTag();
                    if (initialTag instanceof CompoundTag src) copyIfPresent(src, ct, "count", "predicates");
                    String itemsRaw = boxA.getValue().trim();
                    if (!itemsRaw.isEmpty()) ct.put("items", parseHolderSetTag(itemsRaw, "鎖定物品 (items)"));
                    CompoundTag comps = new CompoundTag();
                    if (initialTag instanceof CompoundTag src && src.get("components") instanceof CompoundTag old) {
                        for (String k : old.keySet()) if (!"minecraft:custom_name".equals(k) && !"custom_name".equals(k) && old.get(k) != null)
                            comps.put(k, old.get(k).copy());
                    }
                    String nameRaw = boxB.getValue().trim();
                    if (!nameRaw.isEmpty()) comps.putString("minecraft:custom_name", nameRaw);
                    if (!comps.isEmpty()) ct.put("components", comps);
                    yield ct;
                }
            };
        } catch (IllegalArgumentException e) { errorMessage = e.getMessage(); return null; }
    }

    private void saveAndClose() {
        Tag result = buildResultTagOrNull();
        if (result == null) return;
        DataComponentType<?> type = switch (mode) {
            case CAN_PLACE_ON -> DataComponents.CAN_PLACE_ON;
            case CAN_BREAK -> DataComponents.CAN_BREAK;
            case BLOCK_STATE -> DataComponents.BLOCK_STATE;
            case DEBUG_STICK_STATE -> DataComponents.DEBUG_STICK_STATE;
            case LOCK -> DataComponents.LOCK;
        };
        DataResult<?> validation = ComponentCodecBridge.decodeValue(type, result, registries);
        if (validation.isError()) { errorMessage = "Codec 驗證失敗: " + validation.error().map(DataResult.Error::message).orElse("格式不相符"); return; }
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
        int leftX = this.width / 2 - Math.min(360, this.width - 32) / 2;
        if (mode == Mode.LOCK) {
            graphics.text(this.font, "鎖定物品 ID (items，選填，支援 #標籤或逗號分隔):", leftX, 38, 0xFFCCCCCC);
            graphics.text(this.font, "鑰匙自訂名稱 (minecraft:custom_name，選填):", leftX, 106, 0xFFCCCCCC);
        }
        if (!errorMessage.isEmpty()) graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 42, 0xFFFF5555);
    }

    @Override
    public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }

    private final class EntryListWidget extends ObjectSelectionList<EntryListWidget.Row> {
        EntryListWidget(Minecraft mc, int w, int h, int y, int itemH) { super(mc, w, h, y, itemH); }
        @Override public int getRowWidth() { return Math.max(220, this.width - 20); }
        void reload() { clearEntries(); int n = isPredMode() ? predicates.size() : kvEntries.size(); for (int i = 0; i < n; i++) addEntry(new Row(i)); }

        final class Row extends ObjectSelectionList.Entry<Row> {
            private final int index;
            Row(int index) { this.index = index; }

            private String rowText() {
                if (isPredMode()) {
                    PredicateEntry p = predicates.get(index);
                    String b = p.blocks().isBlank() ? "(任意方塊)" : p.blocks();
                    return "#" + (index + 1) + " " + b + (p.stateText().isBlank() ? "" : " [" + p.stateText() + "]");
                }
                KvEntry kv = kvEntries.get(index);
                return kv.key() + " = " + kv.value();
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
                graphics.text(f, f.plainSubstrByWidth(rowText(), w - 10), x + 5, y + 4, 0xFFEAEAEA);
            }
            @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) { setSelected(this); selectRow(index); return true; }
            @Override public Component getNarration() { return Component.literal(rowText()); }
        }
    }
}
