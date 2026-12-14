package com.avery.anbteditor.client.ui.component;

import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.RegistryExplorer;
import com.mojang.serialization.DataResult;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * 提供第 3 批組件編輯畫面共用的元件建立與 NBT 解析輔助方法，避免重複樣板程式碼。
 */
final class ComponentUiHelper {

    private ComponentUiHelper() {
    }

    /** 建立並註冊單行文字輸入框。 */
    static EditBox makeBox(
            Font font,
            Consumer<AbstractWidget> registrar,
            int x, int y, int w, int h,
            String label, String val, String hint,
            Consumer<String> onChange
    ) {
        EditBox box = new EditBox(font, x, y, w, h, Component.literal(label));
        box.setMaxLength(256);
        box.setValue(val);
        box.setHint(Component.literal(hint));
        box.setResponder(onChange);
        registrar.accept(box);
        return box;
    }

    /** 建立並註冊一般按鈕。 */
    static Button addBtn(
            Consumer<AbstractWidget> registrar,
            int x, int y, int w, int h,
            String label,
            Consumer<Button> onPress
    ) {
        Button btn = Button.builder(Component.literal(label), onPress::accept).bounds(x, y, w, h).build();
        registrar.accept(btn);
        return btn;
    }

    /** 建立底部標準三顆操作按鈕（套用、取消、進階 SNBT）。 */
    static void addBottomBar(
            Consumer<AbstractWidget> registrar,
            int centerX, int bottomY,
            Runnable onApply, Runnable onCancel, Runnable onRawSnbt
    ) {
        addBtn(registrar, centerX - 141, bottomY, 90, 20, "套用", b -> onApply.run());
        addBtn(registrar, centerX - 43, bottomY, 80, 20, "取消", b -> onCancel.run());
        addBtn(registrar, centerX + 45, bottomY, 96, 20, "進階 SNBT", b -> onRawSnbt.run());
    }

    /** 建立並註冊布林開關按鈕（顯示「開啟 / 關閉」）。 */
    static Button addToggle(
            Consumer<AbstractWidget> registrar,
            int x, int y, int w, int h,
            String label,
            BooleanSupplier getter,
            Consumer<Boolean> setter
    ) {
        return addBtn(registrar, x, y, w, h, toggleText(label, getter.getAsBoolean()), btn -> {
            boolean next = !getter.getAsBoolean();
            setter.accept(next);
            btn.setMessage(Component.literal(toggleText(label, next)));
        });
    }

    private static String toggleText(String label, boolean state) {
        return label + ": " + (state ? "§a開啟" : "§7關閉");
    }

    /** 格式化浮點數，去除多餘尾端零。 */
    static String formatFloat(float v) {
        if (v == (long) v) {
            return Long.toString((long) v);
        }
        return String.format(Locale.ROOT, "%.4f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    /** 解析有限浮點數，若無效則擲出 IllegalArgumentException。 */
    static float parseFiniteFloat(String raw, String fieldLabel) {
        try {
            float v = Float.parseFloat(raw.trim());
            if (Float.isNaN(v) || Float.isInfinite(v)) {
                throw new IllegalArgumentException(fieldLabel + " 必須為有限浮點數");
            }
            return v;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(fieldLabel + " 必須為有效浮點數");
        }
    }

    /** 解析非負浮點數，若無效則擲出 IllegalArgumentException。 */
    static float parseNonNegativeFloat(String raw, String fieldLabel) {
        float v = parseFiniteFloat(raw, fieldLabel);
        if (v < 0.0f) {
            throw new IllegalArgumentException(fieldLabel + " 不可小於 0");
        }
        return v;
    }

    /** 解析非負整數，若無效則擲出 IllegalArgumentException。 */
    static int parseNonNegativeInt(String raw, String fieldLabel) {
        try {
            int v = Integer.parseInt(raw.trim());
            if (v < 0) {
                throw new IllegalArgumentException(fieldLabel + " 必須為非負整數");
            }
            return v;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(fieldLabel + " 必須為有效整數");
        }
    }

    /** 從 CompoundTag 讀取 HolderSet 文字（支援 #標籤、單一 ID 與 ID 清單）。 */
    static String readHolderSetText(CompoundTag ct, String key, String fallback) {
        Tag t = ct.get(key);
        if (t instanceof StringTag st) {
            return st.value();
        }
        if (t instanceof ListTag lt) {
            List<String> parts = new ArrayList<>();
            for (Tag elem : lt) {
                if (elem instanceof StringTag st) {
                    parts.add(st.value());
                }
            }
            if (!parts.isEmpty()) {
                return String.join(", ", parts);
            }
        }
        return fallback;
    }

    /** 將輸入字串轉為 HolderSet 相容 NBT（#標籤、單一 ID 或逗號分隔清單）。 */
    static Tag parseHolderSetTag(String raw, String fieldLabel) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("請輸入 " + fieldLabel);
        }
        if (trimmed.contains(",")) {
            ListTag list = new ListTag();
            for (String part : trimmed.split(",")) {
                String item = part.trim();
                if (item.isEmpty()) continue;
                Identifier parsed = Identifier.tryParse(item);
                if (parsed == null) {
                    throw new IllegalArgumentException(fieldLabel + " 清單包含無效的資源 ID: " + item);
                }
                list.add(StringTag.valueOf(parsed.toString()));
            }
            if (list.isEmpty()) {
                throw new IllegalArgumentException("請輸入有效的 " + fieldLabel);
            }
            return list;
        }
        if (trimmed.startsWith("#")) {
            Identifier parsed = trimmed.length() > 1 ? Identifier.tryParse(trimmed.substring(1)) : null;
            if (parsed == null) {
                throw new IllegalArgumentException(fieldLabel + " 標籤格式錯誤，應為 #namespace:path");
            }
            return StringTag.valueOf("#" + parsed);
        }
        Identifier parsed = Identifier.tryParse(trimmed);
        if (parsed == null) {
            throw new IllegalArgumentException(fieldLabel + " 資源 ID 格式錯誤: " + trimmed);
        }
        return StringTag.valueOf(parsed.toString());
    }

    /** 從 CompoundTag 讀取 SoundEvent 資源 ID（支援字串或 inline sound_id 複合標籤）。 */
    static String readSoundText(CompoundTag ct, String key) {
        Tag t = ct.get(key);
        if (t instanceof StringTag st) {
            return st.value();
        }
        if (t instanceof CompoundTag soundCt) {
            return soundCt.getStringOr("sound_id", "");
        }
        return "";
    }

    /** 驗證並寫入選填的資源識別碼欄位（空白則略過）。 */
    static void writeOptionalIdentifier(CompoundTag target, String key, String raw, String fieldLabel) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        Identifier parsed = Identifier.tryParse(trimmed);
        if (parsed == null) {
            throw new IllegalArgumentException(fieldLabel + " 無效的資源 ID: " + trimmed);
        }
        target.putString(key, parsed.toString());
    }

    /** 若來源 CompoundTag 含有指定欄位，則複製至目標 CompoundTag 以保留未編輯欄位。 */
    static void copyIfPresent(CompoundTag src, CompoundTag dst, String... keys) {
        if (src == null) return;
        for (String key : keys) {
            Tag val = src.get(key);
            if (val != null) {
                dst.put(key, val.copy());
            }
        }
    }

    /** 解析整數（可含負數），無效則擲出 IllegalArgumentException。 */
    static int parseIntStrict(String raw, String fieldLabel) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(fieldLabel + " 必須為有效整數");
        }
    }

    /** 解析有限雙精度浮點數，無效則擲出 IllegalArgumentException。 */
    static double parseFiniteDouble(String raw, String fieldLabel) {
        try {
            double v = Double.parseDouble(raw.trim());
            if (Double.isNaN(v) || Double.isInfinite(v)) {
                throw new IllegalArgumentException(fieldLabel + " 必須為有限數值");
            }
            return v;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(fieldLabel + " 必須為有效數字");
        }
    }

    /** 透過註冊表動態取得 Codec 驗證組件標籤，通過後執行保存與關閉；若為瞬態組件則直接保存。 */
    static boolean validateAndSave(
            HolderLookup.Provider registries,
            Identifier componentId,
            Tag result,
            BiConsumer<Identifier, Tag> onSaved,
            Consumer<String> onError
    ) {
        Optional<DataComponentType<?>> typeOpt = RegistryExplorer.findComponentType(componentId)
                .filter(t -> t.codec() != null);
        if (typeOpt.isPresent()) {
            DataResult<?> validation = ComponentCodecBridge.decodeValue(typeOpt.get(), result, registries);
            if (validation.isError()) {
                onError.accept("Codec 驗證失敗: " + validation.error().map(DataResult.Error::message).orElse("格式不相符"));
                return false;
            }
        }
        onSaved.accept(componentId, result);
        return true;
    }
}
