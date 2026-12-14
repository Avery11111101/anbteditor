package com.avery.anbteditor.core;

import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 執行期動態探勘遊戲註冊表，嚴禁硬編碼原版物品、實體或資料組件清單。
 */
public final class RegistryExplorer {

    private RegistryExplorer() {
    }

    /**
     * 取得目前所有已註冊且可序列化的 DataComponentType 識別碼（含原版與其他模組）。
     */
    public static List<Identifier> getAllComponentIds() {
        return BuiltInRegistries.DATA_COMPONENT_TYPE.keySet().stream()
                .filter(id -> {
                    DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(id);
                    return type != null && !type.isTransient();
                })
                .sorted(Comparator.comparing(Identifier::toString))
                .toList();
    }

    /**
     * 依前綴或關鍵字搜尋 DataComponentType 識別碼，用於自動補全。
     */
    public static List<Identifier> suggestComponentIds(String query, int limit) {
        return suggestFromRegistry(BuiltInRegistries.DATA_COMPONENT_TYPE, query, limit);
    }

    /**
     * 依前綴或關鍵字搜尋物品識別碼。
     */
    public static List<Identifier> suggestItemIds(String query, int limit) {
        return suggestFromRegistry(BuiltInRegistries.ITEM, query, limit);
    }

    /**
     * 依前綴或關鍵字搜尋實體類型識別碼。
     */
    public static List<Identifier> suggestEntityTypeIds(String query, int limit) {
        return suggestFromRegistry(BuiltInRegistries.ENTITY_TYPE, query, limit);
    }

    /**
     * 依前綴或關鍵字搜尋方塊實體類型識別碼。
     */
    public static List<Identifier> suggestBlockEntityTypeIds(String query, int limit) {
        return suggestFromRegistry(BuiltInRegistries.BLOCK_ENTITY_TYPE, query, limit);
    }

    public static Optional<DataComponentType<?>> findComponentType(Identifier id) {
        return Optional.ofNullable(BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(id));
    }

    public static Optional<Identifier> getComponentId(DataComponentType<?> type) {
        return Optional.ofNullable(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type));
    }

    private static <T> List<Identifier> suggestFromRegistry(Registry<T> registry, String query, int limit) {
        String normalized = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return registry.keySet().stream()
                .filter(id -> normalized.isEmpty() || id.toString().toLowerCase(Locale.ROOT).contains(normalized))
                .sorted(Comparator.comparing(Identifier::toString))
                .limit(Math.max(1, limit))
                .toList();
    }
}
