package com.avery.anbteditor.backend;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.concurrent.CompletableFuture;

/**
 * 統一的後端資料讀寫介面，前端 UI 僅透過此介面操作資料，不直接接觸封包或伺服器實例。
 */
public interface EditorBackend {

    String id();

    boolean supports(EditorTarget target);

    CompletableFuture<EditorSessionData> load(EditorTarget target);

    CompletableFuture<ApplyOutcome> applyNbt(EditorTarget target, CompoundTag updatedNbt);

    default CompletableFuture<ApplyOutcome> applyItemStack(EditorTarget target, ItemStack updatedStack) {
        return CompletableFuture.completedFuture(ApplyOutcome.fail("此後端不支援直接寫入 ItemStack"));
    }
}
