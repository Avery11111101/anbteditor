package com.avery.anbteditor.backend;

import com.avery.anbteditor.core.ComponentCodecBridge;
import com.mojang.serialization.DataResult;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * 純客戶端創造模式後端：透過創造模式背包槽位同步封包寫回伺服器，不依賴伺服器端模組或外掛。
 */
public final class CreativeInventoryBackend implements EditorBackend {

    @Override
    public String id() {
        return "CreativeInventory";
    }

    @Override
    public boolean supports(EditorTarget target) {
        Minecraft mc = Minecraft.getInstance();
        return target instanceof EditorTarget.ItemSlotTarget
                && mc.player != null
                && mc.player.isCreative()
                && mc.gameMode != null;
    }

    @Override
    public CompletableFuture<EditorSessionData> load(EditorTarget target) {
        if (!(target instanceof EditorTarget.ItemSlotTarget itemTarget)) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("創造模式後端僅支援物品目標"));
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("世界尚未載入"));
        }
        ItemStack stack = itemTarget.snapshot().copy();
        CompoundTag tag = ComponentCodecBridge.encodeItemStack(stack, mc.level.registryAccess())
                .orElseGet(CompoundTag::new);
        return CompletableFuture.completedFuture(
                new EditorSessionData(target, tag, Optional.of(stack), id(), List.of())
        );
    }

    @Override
    public CompletableFuture<ApplyOutcome> applyNbt(EditorTarget target, CompoundTag updatedNbt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return CompletableFuture.completedFuture(ApplyOutcome.fail("世界尚未載入"));
        }
        DataResult<ItemStack> decoded = ComponentCodecBridge.decodeItemStack(updatedNbt, mc.level.registryAccess());
        if (decoded.isError()) {
            String err = decoded.error().map(DataResult.Error::message).orElse("ItemStack Codec 解析失敗");
            return CompletableFuture.completedFuture(ApplyOutcome.fail(err));
        }
        return applyItemStack(target, decoded.getOrThrow());
    }

    @Override
    public CompletableFuture<ApplyOutcome> applyItemStack(EditorTarget target, ItemStack updatedStack) {
        if (!(target instanceof EditorTarget.ItemSlotTarget itemTarget)) {
            return CompletableFuture.completedFuture(ApplyOutcome.fail("創造模式後端僅支援物品目標"));
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null || !mc.player.isCreative()) {
            return CompletableFuture.completedFuture(ApplyOutcome.fail("需要創造模式才能使用純客戶端物品寫回"));
        }
        int containerSlot = toCreativeContainerSlot(itemTarget.inventorySlot());
        if (containerSlot < 0) {
            return CompletableFuture.completedFuture(ApplyOutcome.fail("不支援的背包槽位索引: " + itemTarget.inventorySlot()));
        }
        ItemStack stackToApply = updatedStack.copy();
        mc.execute(() -> {
            mc.player.getInventory().setItem(itemTarget.inventorySlot(), stackToApply);
            mc.gameMode.handleCreativeModeItemAdd(stackToApply, containerSlot);
        });
        return CompletableFuture.completedFuture(ApplyOutcome.ok("已透過創造模式封包寫回物品"));
    }

    /**
     * 將 Player Inventory 索引轉換為 ServerboundSetCreativeModeSlotPacket 使用的 InventoryMenu 槽位索引。
     */
    public static int toCreativeContainerSlot(int invSlot) {
        if (invSlot >= 0 && invSlot <= 8) {
            return 36 + invSlot;
        }
        if (invSlot >= 9 && invSlot <= 35) {
            return invSlot;
        }
        if (invSlot == 36) {
            return 8; // feet
        }
        if (invSlot == 37) {
            return 7; // legs
        }
        if (invSlot == 38) {
            return 6; // chest
        }
        if (invSlot == 39) {
            return 5; // head
        }
        if (invSlot == 40) {
            return 45; // offhand
        }
        return -1;
    }
}
