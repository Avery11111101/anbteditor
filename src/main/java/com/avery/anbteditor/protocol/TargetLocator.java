package com.avery.anbteditor.protocol;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/**
 * 封包內目標定位資訊的統一序列化結構。
 */
public record TargetLocator(
        UUID entityOrPlayerUuid,
        BlockPos blockPos,
        int slotIndex
) {
    public static TargetLocator forSlot(int slotIndex) {
        return new TargetLocator(new UUID(0L, 0L), BlockPos.ZERO, slotIndex);
    }

    public static TargetLocator forEntity(UUID uuid) {
        return new TargetLocator(uuid, BlockPos.ZERO, -1);
    }

    public static TargetLocator forBlock(BlockPos pos) {
        return new TargetLocator(new UUID(0L, 0L), pos.immutable(), -1);
    }

    public static TargetLocator forPlayer(UUID uuid) {
        return new TargetLocator(uuid, BlockPos.ZERO, -1);
    }

    public void write(FriendlyByteBuf buf, TargetType type) {
        switch (type) {
            case INVENTORY_SLOT -> buf.writeVarInt(slotIndex);
            case ENTITY_UUID, PLAYER_UUID -> buf.writeUUID(entityOrPlayerUuid);
            case BLOCK_POS -> buf.writeBlockPos(blockPos);
        }
    }

    public static TargetLocator read(FriendlyByteBuf buf, TargetType type) {
        return switch (type) {
            case INVENTORY_SLOT -> forSlot(buf.readVarInt());
            case ENTITY_UUID -> forEntity(buf.readUUID());
            case PLAYER_UUID -> forPlayer(buf.readUUID());
            case BLOCK_POS -> forBlock(buf.readBlockPos());
        };
    }
}
