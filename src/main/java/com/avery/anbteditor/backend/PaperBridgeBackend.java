package com.avery.anbteditor.backend;

import com.avery.anbteditor.client.PaperClientNetwork;
import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.protocol.AnbtProtocol;
import com.avery.anbteditor.protocol.TargetLocator;
import com.avery.anbteditor.protocol.TargetType;
import com.avery.anbteditor.protocol.payload.HandshakePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * 多人伺服器 Paper 外掛橋接後端：透過 CustomPacketPayload 向 Paper 外掛請求與寫回資料。
 */
public final class PaperBridgeBackend implements EditorBackend {

    @Override
    public String id() {
        return "PaperBridge";
    }

    @Override
    public boolean supports(EditorTarget target) {
        if (!PaperClientNetwork.isPluginAvailable()) {
            return false;
        }
        HandshakePayload handshake = PaperClientNetwork.getHandshake();
        return switch (target) {
            case EditorTarget.ItemSlotTarget ignored -> handshake.supports(AnbtProtocol.CAP_ITEM);
            case EditorTarget.EntityTarget ignored -> handshake.supports(AnbtProtocol.CAP_ENTITY);
            case EditorTarget.BlockEntityTarget ignored -> handshake.supports(AnbtProtocol.CAP_BLOCK_ENTITY);
            case EditorTarget.PlayerTarget ignored -> handshake.supports(AnbtProtocol.CAP_PLAYER);
        };
    }

    @Override
    public CompletableFuture<EditorSessionData> load(EditorTarget target) {
        if (!PaperClientNetwork.isPluginAvailable()) {
            return CompletableFuture.failedFuture(
                    new IllegalStateException("伺服器未安裝配套 Paper 外掛，僅可使用創造模式物品編輯")
            );
        }
        TargetType type = toTargetType(target);
        TargetLocator locator = toLocator(target);
        return PaperClientNetwork.requestData(type, locator).thenApply(tag -> {
            Optional<ItemStack> stack = Optional.empty();
            if (target instanceof EditorTarget.ItemSlotTarget && Minecraft.getInstance().level != null) {
                stack = ComponentCodecBridge.decodeItemStack(tag, Minecraft.getInstance().level.registryAccess()).result();
            }
            List<String> warnings = target instanceof EditorTarget.PlayerTarget
                    ? List.of("注意：正在透過 Paper 外掛編輯玩家資料，請確認欄位格式。")
                    : List.of();
            return new EditorSessionData(target, tag, stack, id(), warnings);
        });
    }

    @Override
    public CompletableFuture<ApplyOutcome> applyNbt(EditorTarget target, CompoundTag updatedNbt) {
        if (!PaperClientNetwork.isPluginAvailable()) {
            return CompletableFuture.completedFuture(
                    ApplyOutcome.fail("伺服器未安裝配套 Paper 外掛，僅可使用創造模式物品編輯")
            );
        }
        return PaperClientNetwork.applyData(toTargetType(target), toLocator(target), updatedNbt);
    }

    @Override
    public CompletableFuture<ApplyOutcome> applyItemStack(EditorTarget target, ItemStack updatedStack) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return CompletableFuture.completedFuture(ApplyOutcome.fail("世界尚未載入"));
        }
        Optional<CompoundTag> encoded = ComponentCodecBridge.encodeItemStack(updatedStack, mc.level.registryAccess());
        if (encoded.isEmpty()) {
            return CompletableFuture.completedFuture(ApplyOutcome.fail("ItemStack 序列化失敗"));
        }
        return applyNbt(target, encoded.get());
    }

    private static TargetType toTargetType(EditorTarget target) {
        return switch (target) {
            case EditorTarget.ItemSlotTarget ignored -> TargetType.INVENTORY_SLOT;
            case EditorTarget.EntityTarget ignored -> TargetType.ENTITY_UUID;
            case EditorTarget.BlockEntityTarget ignored -> TargetType.BLOCK_POS;
            case EditorTarget.PlayerTarget ignored -> TargetType.PLAYER_UUID;
        };
    }

    private static TargetLocator toLocator(EditorTarget target) {
        return switch (target) {
            case EditorTarget.ItemSlotTarget item -> TargetLocator.forSlot(item.inventorySlot());
            case EditorTarget.EntityTarget entity -> TargetLocator.forEntity(entity.entityUuid());
            case EditorTarget.BlockEntityTarget block -> TargetLocator.forBlock(block.pos());
            case EditorTarget.PlayerTarget player -> TargetLocator.forPlayer(player.playerUuid());
        };
    }
}
