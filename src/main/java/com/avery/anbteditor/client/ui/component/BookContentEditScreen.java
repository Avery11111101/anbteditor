package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import com.mojang.serialization.DataResult;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import static com.avery.anbteditor.client.ui.component.ComponentUiHelper.*;

/**
 * 書與羽毛筆及成書內容視覺化編輯器：
 * 支援 minecraft:writable_book_content 與 minecraft:written_book_content。
 */
public final class BookContentEditScreen extends Screen {

    private static final String[] GENERATION_LABELS = {
            "0 - 原版", "1 - 原版副本", "2 - 複寫本", "3 - 破舊"
    };

    private static final class PageEntry {
        String text;
        final String originalPlain;
        final Tag originalTag;

        PageEntry(String text, String originalPlain, Tag originalTag) {
            this.text = text;
            this.originalPlain = originalPlain;
            this.originalTag = originalTag;
        }

        Tag toTag() {
            if (originalTag != null && text.equals(originalPlain)) {
                return originalTag.copy();
            }
            return StringTag.valueOf(text);
        }
    }

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final boolean isWritten;
    private final List<PageEntry> pages = new ArrayList<>();

    private String titleText = "未命名書籍", originalTitleRaw = "未命名書籍";
    private Tag originalTitleTag = null;
    private String authorText = "Steve";
    private int generation = 0;
    private boolean resolved = false;
    private int currentPage = 0;
    private boolean syncingPageBox = false;
    private String errorMessage = "";

    private EditBox titleBox, authorBox;
    private MultiLineEditBox pageBox;
    private Button genBtn;

    public BookContentEditScreen(
            Screen parent, HolderLookup.Provider registries, Identifier componentId,
            Tag initialTag, BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("書籍內容編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.initialTag = initialTag;
        this.onSaved = onSaved;
        this.isWritten = "written_book_content".equals(componentId.getPath());
        loadInitialTag();
    }

    private void loadInitialTag() {
        if (initialTag instanceof CompoundTag ct) {
            if (isWritten) {
                originalTitleTag = ct.get("title") != null ? ct.get("title").copy() : null;
                titleText = readFilterableString(ct.get("title"), "");
                originalTitleRaw = titleText;
                authorText = ct.getStringOr("author", "");
                generation = Math.clamp(ct.getIntOr("generation", 0), 0, 3);
                resolved = ct.getBooleanOr("resolved", false);
            }
            if (ct.get("pages") instanceof ListTag lt) {
                RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
                for (Tag elem : lt) {
                    String plain = isWritten ? readWrittenPageText(elem, ops) : readFilterableString(elem, "");
                    pages.add(new PageEntry(plain, plain, elem.copy()));
                }
            }
        }
        if (pages.isEmpty() && initialTag == null) {
            pages.add(new PageEntry("", "", null));
        }
        currentPage = pages.isEmpty() ? -1 : 0;
    }

    private static String readFilterableString(Tag tag, String fallback) {
        if (tag instanceof StringTag st) return st.value();
        if (tag instanceof CompoundTag ct) return ct.getStringOr("raw", fallback);
        return fallback;
    }

    private static String readWrittenPageText(Tag tag, RegistryOps<Tag> ops) {
        Tag rawTag = tag instanceof CompoundTag ct && ct.contains("raw") ? ct.get("raw") : tag;
        if (rawTag instanceof StringTag st) return st.value();
        if (rawTag != null) {
            var decoded = ComponentSerialization.CODEC.parse(ops, rawTag).result();
            if (decoded.isPresent()) return decoded.get().getString();
        }
        return "";
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2, boxW = Math.min(380, this.width - 32), leftX = centerX - boxW / 2;
        int navY = 34;

        if (isWritten) {
            int half = (boxW - 8) / 2;
            titleBox = makeBox(font, this::addRenderableWidget, leftX, 40, half, 18,
                    "書名 (title)", titleText, "書名 (最多 32 字元)", v -> { titleText = v; errorMessage = ""; });
            titleBox.setMaxLength(32);
            authorBox = makeBox(font, this::addRenderableWidget, leftX + half + 8, 40, half, 18,
                    "作者 (author)", authorText, "作者名稱", v -> { authorText = v; errorMessage = ""; });

            genBtn = addBtn(this::addRenderableWidget, leftX, 62, half, 18,
                    "世代: " + GENERATION_LABELS[generation], b -> {
                        generation = (generation + 1) % 4;
                        b.setMessage(Component.literal("世代: " + GENERATION_LABELS[generation]));
                    });
            addToggle(this::addRenderableWidget, leftX + half + 8, 62, half, 18,
                    "已解析 (resolved)", () -> resolved, v -> resolved = v);
            navY = 86;
        }

        int btnW = (boxW - 18) / 4;
        addBtn(this::addRenderableWidget, leftX, navY, btnW, 18, "< 上一頁", b -> switchPage(-1));
        addBtn(this::addRenderableWidget, leftX + btnW + 6, navY, btnW, 18, "下一頁 >", b -> switchPage(1));
        addBtn(this::addRenderableWidget, leftX + (btnW + 6) * 2, navY, btnW, 18, "+ 新增頁", b -> addNewPage());
        addBtn(this::addRenderableWidget, leftX + (btnW + 6) * 3, navY, btnW, 18, "刪除本頁", b -> deleteCurrentPage());

        int editorY = navY + 34;
        int editorH = Math.max(64, this.height - editorY - 46);
        pageBox = MultiLineEditBox.builder()
                .setX(leftX)
                .setY(editorY)
                .setPlaceholder(Component.literal(pages.isEmpty() ? "目前無頁面，請點「+ 新增頁」或直接輸入..." : "輸入頁面內容..."))
                .build(this.font, boxW, editorH, Component.literal("頁面內容"));
        if (!isWritten) {
            pageBox.setCharacterLimit(1024);
        }
        syncPageBoxFromModel();
        pageBox.setValueListener(val -> {
            if (syncingPageBox) return;
            if (pages.isEmpty()) {
                pages.add(new PageEntry(val, "", null));
                currentPage = 0;
            } else if (currentPage >= 0 && currentPage < pages.size()) {
                pages.get(currentPage).text = val;
            }
            errorMessage = "";
        });
        addRenderableWidget(pageBox);

        addBottomBar(this::addRenderableWidget, centerX, this.height - 26, this::saveAndClose, this::onClose, this::openRawSnbt);
    }

    private void syncPageBoxFromModel() {
        if (pageBox == null) return;
        syncingPageBox = true;
        try {
            String val = (currentPage >= 0 && currentPage < pages.size()) ? pages.get(currentPage).text : "";
            pageBox.setValue(val);
        } finally {
            syncingPageBox = false;
        }
    }

    private void switchPage(int delta) {
        if (pages.isEmpty()) return;
        int next = Math.clamp(currentPage + delta, 0, pages.size() - 1);
        if (next != currentPage) {
            currentPage = next;
            syncPageBoxFromModel();
        }
    }

    private void addNewPage() {
        if (pages.size() >= 100) {
            errorMessage = "書籍頁數上限為 100 頁";
            return;
        }
        int insertAt = pages.isEmpty() ? 0 : currentPage + 1;
        pages.add(insertAt, new PageEntry("", "", null));
        currentPage = insertAt;
        errorMessage = "";
        syncPageBoxFromModel();
    }

    private void deleteCurrentPage() {
        if (currentPage < 0 || currentPage >= pages.size()) return;
        pages.remove(currentPage);
        if (pages.isEmpty()) {
            currentPage = -1;
        } else {
            currentPage = Math.min(currentPage, pages.size() - 1);
        }
        errorMessage = "";
        syncPageBoxFromModel();
    }

    private CompoundTag buildResultTagOrNull() {
        CompoundTag ct = new CompoundTag();
        if (isWritten) {
            String title = titleBox.getValue();
            if (title.length() > 32) {
                errorMessage = "書名不可超過 32 字元";
                return null;
            }
            if (originalTitleTag != null && title.equals(originalTitleRaw)) {
                ct.put("title", originalTitleTag.copy());
            } else {
                ct.putString("title", title);
            }
            ct.putString("author", authorBox.getValue());
            ct.putInt("generation", generation);
            ct.putBoolean("resolved", resolved);
        }
        ListTag list = new ListTag();
        for (PageEntry page : pages) {
            if (!isWritten && page.text.length() > 1024) {
                errorMessage = "書與羽毛筆每頁不可超過 1024 字元";
                return null;
            }
            list.add(page.toTag());
        }
        ct.put("pages", list);
        return ct;
    }

    private void saveAndClose() {
        CompoundTag result = buildResultTagOrNull();
        if (result == null) return;
        DataComponentType<?> type = isWritten ? DataComponents.WRITTEN_BOOK_CONTENT : DataComponents.WRITABLE_BOOK_CONTENT;
        DataResult<?> validation = ComponentCodecBridge.decodeValue(type, result, registries);
        if (validation.isError()) {
            errorMessage = "Codec 驗證失敗: " + validation.error().map(DataResult.Error::message).orElse("格式不相符");
            return;
        }
        onSaved.accept(componentId, result);
        onClose();
    }

    private void openRawSnbt() {
        CompoundTag current = buildResultTagOrNull();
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
        int boxW = Math.min(380, this.width - 32), leftX = this.width / 2 - boxW / 2;
        if (isWritten) {
            int half = (boxW - 8) / 2;
            graphics.text(this.font, "書名 (title):", leftX, 29, 0xFFCCCCCC);
            graphics.text(this.font, "作者 (author):", leftX + half + 8, 29, 0xFFCCCCCC);
        }
        int statusY = (isWritten ? 86 : 34) + 22;
        String pageLabel = pages.isEmpty() ? "目前頁數: 0 / 0" : "目前頁數: 第 " + (currentPage + 1) + " / " + pages.size() + " 頁";
        graphics.text(this.font, pageLabel, leftX, statusY, 0xFFAAAAAA);
        if (!errorMessage.isEmpty()) {
            graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 42, 0xFFFF5555);
        }
    }

    @Override
    public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }
}
