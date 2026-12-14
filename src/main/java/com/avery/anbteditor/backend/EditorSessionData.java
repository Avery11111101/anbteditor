package com.avery.anbteditor.backend;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/**
 * 後端載入後交給前端 UI 的標準資料快照。
 */
public record EditorSessionData(
        EditorTarget target,
        CompoundTag rootNbt,
        Optional<ItemStack> itemStack,
        String backendName,
        List<String> warnings
) {
}
