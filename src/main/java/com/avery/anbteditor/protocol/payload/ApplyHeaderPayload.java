package com.avery.anbteditor.protocol.payload;

import com.avery.anbteditor.protocol.AnbtProtocol;
import com.avery.anbteditor.protocol.TargetLocator;
import com.avery.anbteditor.protocol.TargetType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/**
 * C2S：客戶端宣告準備寫回目標資料，隨後將以相同 transferId 傳送 DataChunkPayload。
 */
public record ApplyHeaderPayload(
        UUID transferId,
        TargetType targetType,
        TargetLocator locator,
        int totalChunks,
        int totalCompressedBytes
) implements CustomPacketPayload {

    public static final Type<ApplyHeaderPayload> TYPE = new Type<>(AnbtProtocol.CHANNEL_APPLY_HEADER);

    public static final StreamCodec<RegistryFriendlyByteBuf, ApplyHeaderPayload> CODEC = CustomPacketPayload.codec(
            (payload, buf) -> {
                buf.writeUUID(payload.transferId);
                buf.writeVarInt(payload.targetType.id());
                payload.locator.write(buf, payload.targetType);
                buf.writeVarInt(payload.totalChunks);
                buf.writeVarInt(payload.totalCompressedBytes);
            },
            buf -> {
                UUID transferId = buf.readUUID();
                TargetType type = TargetType.fromId(buf.readVarInt());
                TargetLocator locator = TargetLocator.read(buf, type);
                int totalChunks = buf.readVarInt();
                int totalBytes = buf.readVarInt();
                return new ApplyHeaderPayload(transferId, type, locator, totalChunks, totalBytes);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
