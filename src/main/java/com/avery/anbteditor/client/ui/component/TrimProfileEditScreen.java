package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.client.ui.TranslationHelper;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import com.mojang.serialization.DataResult;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

import static com.avery.anbteditor.client.ui.component.ComponentUiHelper.*;

/**
 * 盔甲紋飾與玩家頭顱檔案視覺化編輯器：
 * 支援 minecraft:trim 與 minecraft:profile。
 */
public final class TrimProfileEditScreen extends Screen {

    private record Preset(String label, String id) {}

    private static final List<Preset> MATERIAL_PRESETS = List.of(
            new Preset("鑽石", "minecraft:diamond"), new Preset("黃金", "minecraft:gold"),
            new Preset("獄髓", "minecraft:netherite"), new Preset("綠寶石", "minecraft:emerald"),
            new Preset("紫水晶", "minecraft:amethyst"), new Preset("石英", "minecraft:quartz")
    );
    private static final List<Preset> PATTERN_PRESETS = List.of(
            new Preset("寂靜", "minecraft:silence"), new Preset("監視", "minecraft:ward"),
            new Preset("尖塔", "minecraft:spire"), new Preset("肋骨", "minecraft:rib"),
            new Preset("潮流", "minecraft:tide"), new Preset("旋風", "minecraft:flow")
    );

    private final Screen parent;
    private final HolderLookup.Provider registries;
    private final Identifier componentId;
    private final Tag initialTag;
    private final BiConsumer<Identifier, Tag> onSaved;
    private final boolean isProfile;

    // TRIM 狀態
    private String materialText = "minecraft:diamond", patternText = "minecraft:ward";
    // PROFILE 狀態
    private String nameText = "", uuidText = "", texturesText = "";
    private String originalTexturesValue = "", originalTexturesSig = "";
    private String errorMessage = "";
    private EditBox boxA, boxB, boxC;

    public TrimProfileEditScreen(
            Screen parent, HolderLookup.Provider registries, Identifier componentId,
            Tag initialTag, BiConsumer<Identifier, Tag> onSaved
    ) {
        super(Component.literal("紋飾/頭顱編輯 (" + TranslationHelper.componentDisplayName(componentId) + ")"));
        this.parent = parent;
        this.registries = registries;
        this.componentId = componentId;
        this.initialTag = initialTag;
        this.onSaved = onSaved;
        this.isProfile = "profile".equals(componentId.getPath());
        loadInitialTag();
    }

    private void loadInitialTag() {
        if (!isProfile) {
            if (initialTag instanceof CompoundTag ct) {
                materialText = ct.getStringOr("material", "minecraft:diamond");
                patternText = ct.getStringOr("pattern", "minecraft:ward");
            }
            return;
        }
        if (initialTag instanceof StringTag st) {
            nameText = st.value();
        } else if (initialTag instanceof CompoundTag ct) {
            nameText = ct.getStringOr("name", "");
            Tag idTag = ct.get("id");
            if (idTag instanceof IntArrayTag iat && iat.getAsIntArray().length == 4) {
                uuidText = UUIDUtil.uuidFromIntArray(iat.getAsIntArray()).toString();
            } else if (idTag instanceof StringTag st) {
                uuidText = st.value();
            }
            readTexturesFromProperties(ct.get("properties"));
        }
    }

    private void readTexturesFromProperties(Tag propsTag) {
        if (propsTag instanceof ListTag lt) {
            for (Tag elem : lt) {
                if (elem instanceof CompoundTag pt && "textures".equals(pt.getStringOr("name", ""))) {
                    texturesText = pt.getStringOr("value", "");
                    originalTexturesValue = texturesText;
                    originalTexturesSig = pt.getStringOr("signature", "");
                    return;
                }
            }
        } else if (propsTag instanceof CompoundTag mapTag && mapTag.get("textures") instanceof ListTag lt) {
            for (Tag elem : lt) {
                if (elem instanceof StringTag st && !st.value().isEmpty()) {
                    texturesText = st.value();
                    originalTexturesValue = texturesText;
                    return;
                }
            }
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        int centerX = this.width / 2;
        int boxW = Math.min(350, this.width - 36);
        int leftX = centerX - boxW / 2;

        if (!isProfile) initTrimWidgets(leftX, boxW);
        else initProfileWidgets(leftX, boxW);

        addBottomBar(this::addRenderableWidget, centerX, this.height - 26,
                this::saveAndClose, this::onClose, this::openRawSnbt);
    }

    private void initTrimWidgets(int leftX, int boxW) {
        boxA = makeBox(font, this::addRenderableWidget, leftX, 46, boxW, 20,
                "紋飾材質 ID", materialText, "如 minecraft:diamond", v -> { materialText = v; errorMessage = ""; });
        addPresetGrid(leftX, 70, boxW, MATERIAL_PRESETS, id -> { materialText = id; boxA.setValue(id); });

        boxB = makeBox(font, this::addRenderableWidget, leftX, 134, boxW, 20,
                "紋飾樣式 ID", patternText, "如 minecraft:ward", v -> { patternText = v; errorMessage = ""; });
        addPresetGrid(leftX, 158, boxW, PATTERN_PRESETS, id -> { patternText = id; boxB.setValue(id); });
    }

    private void addPresetGrid(int leftX, int startY, int boxW, List<Preset> presets, java.util.function.Consumer<String> onPick) {
        int gap = 6, colW = (boxW - gap * 2) / 3;
        for (int i = 0; i < presets.size(); i++) {
            Preset p = presets.get(i);
            int bx = leftX + (i % 3) * (colW + gap);
            int by = startY + (i / 3) * 22;
            addBtn(this::addRenderableWidget, bx, by, colW, 18, p.label(), b -> {
                onPick.accept(p.id());
                errorMessage = "";
            });
        }
    }

    private void initProfileWidgets(int leftX, int boxW) {
        boxA = makeBox(font, this::addRenderableWidget, leftX, 46, boxW - 76, 20,
                "玩家名稱", nameText, "選填，最多 16 字元（如 Steve）", v -> { nameText = v; errorMessage = ""; });
        boxA.setMaxLength(16);
        addBtn(this::addRenderableWidget, leftX + boxW - 72, 46, 72, 20, "清空名稱", b -> boxA.setValue(""));

        boxB = makeBox(font, this::addRenderableWidget, leftX, 88, boxW - 76, 20,
                "UUID", uuidText, "選填，xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx", v -> { uuidText = v; errorMessage = ""; });
        addBtn(this::addRenderableWidget, leftX + boxW - 72, 88, 72, 20, "離線UUID", b -> {
            String n = boxA.getValue().trim();
            UUID u = n.isEmpty() ? UUID.randomUUID() : UUID.nameUUIDFromBytes(("OfflinePlayer:" + n).getBytes(StandardCharsets.UTF_8));
            boxB.setValue(u.toString());
        });

        boxC = makeBox(font, this::addRenderableWidget, leftX, 130, boxW - 76, 20,
                "Base64 材質值", texturesText, "選填，Base64 textures 字串", v -> { texturesText = v; errorMessage = ""; });
        boxC.setMaxLength(32767); // Base64 材質字串可能超過 256 字元
        boxC.setValue(texturesText);
        addBtn(this::addRenderableWidget, leftX + boxW - 72, 130, 72, 20, "清空材質", b -> boxC.setValue(""));
    }

    private static UUID parseUuidFlexible(String raw) {
        String s = raw.trim();
        if (s.length() == 32 && !s.contains("-")) {
            s = s.replaceFirst("(\\p{XDigit}{8})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}{12})", "$1-$2-$3-$4-$5");
        }
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("UUID 格式錯誤，應為標準 36 字元或 32 位十六進位字串");
        }
    }

    private CompoundTag buildResultTagOrNull() {
        CompoundTag tag = new CompoundTag();
        try {
            if (!isProfile) {
                Identifier mat = Identifier.tryParse(boxA.getValue().trim());
                if (mat == null) throw new IllegalArgumentException("紋飾材質 ID 格式錯誤");
                Identifier pat = Identifier.tryParse(boxB.getValue().trim());
                if (pat == null) throw new IllegalArgumentException("紋飾樣式 ID 格式錯誤");
                tag.putString("material", mat.toString());
                tag.putString("pattern", pat.toString());
            } else {
                String name = boxA.getValue().trim();
                String idRaw = boxB.getValue().trim();
                String tex = boxC.getValue().trim();
                if (name.isEmpty() && idRaw.isEmpty() && tex.isEmpty()) {
                    throw new IllegalArgumentException("請至少填寫玩家名稱、UUID 或 textures 之一");
                }
                if (!name.isEmpty()) tag.putString("name", name);
                if (!idRaw.isEmpty()) tag.put("id", new IntArrayTag(UUIDUtil.uuidToIntArray(parseUuidFlexible(idRaw))));
                ListTag props = buildPropertiesList(tex);
                if (!props.isEmpty()) tag.put("properties", props);
                if (initialTag instanceof CompoundTag src) copyIfPresent(src, tag, "texture", "cape", "elytra", "model");
            }
            return tag;
        } catch (IllegalArgumentException e) {
            errorMessage = e.getMessage();
            return null;
        }
    }

    private ListTag buildPropertiesList(String tex) {
        ListTag list = new ListTag();
        if (initialTag instanceof CompoundTag src && src.get("properties") instanceof ListTag oldList) {
            for (Tag elem : oldList) {
                if (elem instanceof CompoundTag pt && !"textures".equals(pt.getStringOr("name", ""))) {
                    list.add(pt.copy());
                }
            }
        }
        if (!tex.isEmpty()) {
            CompoundTag texEntry = new CompoundTag();
            texEntry.putString("name", "textures");
            texEntry.putString("value", tex);
            if (tex.equals(originalTexturesValue) && !originalTexturesSig.isEmpty()) {
                texEntry.putString("signature", originalTexturesSig);
            }
            list.add(texEntry);
        }
        return list;
    }

    private void saveAndClose() {
        CompoundTag result = buildResultTagOrNull();
        if (result == null) return;
        DataResult<?> validation = isProfile
                ? ComponentCodecBridge.decodeValue(DataComponents.PROFILE, result, registries)
                : ComponentCodecBridge.decodeValue(DataComponents.TRIM, result, registries);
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
        int leftX = this.width / 2 - Math.min(350, this.width - 36) / 2;
        if (!isProfile) {
            graphics.text(this.font, "紋飾材質 (material):", leftX, 34, 0xFFCCCCCC);
            graphics.text(this.font, "紋飾樣式 (pattern):", leftX, 122, 0xFFCCCCCC);
        } else {
            graphics.text(this.font, "玩家名稱 (name):", leftX, 34, 0xFFCCCCCC);
            graphics.text(this.font, "玩家 UUID (id):", leftX, 76, 0xFFCCCCCC);
            graphics.text(this.font, "材質屬性 (properties.textures Base64):", leftX, 118, 0xFFCCCCCC);
        }
        if (!errorMessage.isEmpty()) graphics.centeredText(this.font, errorMessage, this.width / 2, this.height - 42, 0xFFFF5555);
    }

    @Override
    public void onClose() { if (this.minecraft != null) this.minecraft.setScreenAndShow(parent); }
}
