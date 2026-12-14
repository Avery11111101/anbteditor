package com.avery.anbteditor.core;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 利用每個 DataComponentType 的 Codec 進行序列化（轉成 Tag 供前端顯示）與反序列化驗證。
 */
public final class ComponentCodecBridge {

    public record ComponentEntry(
            Identifier id,
            DataComponentType<?> type,
            Tag serializedValue,
            boolean isPrototypeDefault
    ) {
    }

    private ComponentCodecBridge() {
    }

    /**
     * 讀取 ItemStack 目前所有有效且非瞬態的 Data Components，並透過各自 Codec 轉成 NBT Tag。
     */
    public static List<ComponentEntry> readComponents(ItemStack stack, HolderLookup.Provider registries) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        DataComponentMap current = stack.getComponents();
        DataComponentMap defaults = stack.getItem().components();
        List<ComponentEntry> entries = new ArrayList<>();

        for (TypedDataComponent<?> typed : current) {
            DataComponentType<?> type = typed.type();
            if (type.isTransient()) {
                continue;
            }
            Optional<Identifier> idOpt = RegistryExplorer.getComponentId(type);
            if (idOpt.isEmpty()) {
                continue;
            }
            Optional<Tag> encoded = encodeTyped(typed, ops);
            if (encoded.isEmpty()) {
                continue;
            }
            Object defaultVal = defaults.get(type);
            boolean isDefault = defaultVal != null && defaultVal.equals(typed.value());
            entries.add(new ComponentEntry(idOpt.get(), type, encoded.get(), isDefault));
        }

        entries.sort(Comparator.comparing(e -> e.id().toString()));
        return entries;
    }

    /**
     * 驗證並解析單一 DataComponent 的 NBT Tag 值。
     */
    public static <T> DataResult<T> decodeValue(
            DataComponentType<T> type,
            Tag valueTag,
            HolderLookup.Provider registries
    ) {
        Codec<T> codec = type.codec();
        if (codec == null) {
            return DataResult.error(() -> "此組件為瞬態組件，不支援 Codec 序列化");
        }
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        return codec.parse(ops, valueTag);
    }

    /**
     * 將前端編輯後的組件映射（Value 為 null 代表刪除/移除該組件）驗證並套用到新的 ItemStack 複本。
     */
    public static DataResult<ItemStack> applyComponentsToCopy(
            ItemStack original,
            Map<Identifier, Optional<Tag>> updates,
            HolderLookup.Provider registries
    ) {
        ItemStack copy = original.copy();
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        DataComponentPatch.Builder patchBuilder = DataComponentPatch.builder();

        for (Map.Entry<Identifier, Optional<Tag>> entry : updates.entrySet()) {
            Identifier id = entry.getKey();
            Optional<DataComponentType<?>> typeOpt = RegistryExplorer.findComponentType(id);
            if (typeOpt.isEmpty()) {
                return DataResult.error(() -> "未知的 DataComponentType: " + id);
            }
            DataComponentType<?> type = typeOpt.get();
            if (entry.getValue().isEmpty()) {
                patchBuilder.remove(type);
                continue;
            }
            DataResult<?> parsed = parseAndSet(patchBuilder, type, entry.getValue().get(), ops);
            if (parsed.isError()) {
                String err = parsed.error().map(DataResult.Error::message).orElse("未知格式錯誤");
                return DataResult.error(() -> id + " 解析失敗: " + err);
            }
        }

        copy.applyComponentsAndValidate(patchBuilder.build());
        return DataResult.success(copy);
    }

    /**
     * 將整個 ItemStack 序列化為完整 NBT CompoundTag（含 id, count, components）。
     */
    public static Optional<CompoundTag> encodeItemStack(ItemStack stack, HolderLookup.Provider registries) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        return ItemStack.CODEC.encodeStart(ops, stack)
                .result()
                .filter(CompoundTag.class::isInstance)
                .map(CompoundTag.class::cast);
    }

    /**
     * 從完整 NBT CompoundTag 反序列化並驗證 ItemStack。
     */
    public static DataResult<ItemStack> decodeItemStack(CompoundTag tag, HolderLookup.Provider registries) {
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        return ItemStack.CODEC.parse(ops, tag);
    }

    @SuppressWarnings("unchecked")
    private static <T> Optional<Tag> encodeTyped(TypedDataComponent<T> typed, RegistryOps<Tag> ops) {
        Codec<T> codec = typed.type().codec();
        if (codec == null) {
            return Optional.empty();
        }
        return codec.encodeStart(ops, typed.value()).result();
    }

    private static <T> DataResult<T> parseAndSet(
            DataComponentPatch.Builder builder,
            DataComponentType<T> type,
            Tag tag,
            RegistryOps<Tag> ops
    ) {
        Codec<T> codec = type.codec();
        if (codec == null) {
            return DataResult.error(() -> "瞬態組件無法寫入");
        }
        DataResult<T> result = codec.parse(ops, tag);
        result.result().ifPresent(val -> builder.set(type, val));
        return result;
    }
}
