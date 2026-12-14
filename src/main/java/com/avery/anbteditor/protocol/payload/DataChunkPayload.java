package com.avery.anbteditor.protocol.payload;

import com.avery.anbteditor.protocol.AnbtProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/**
 * 雙向（C2S / S2C）：傳輸 GZIP 壓縮二進位 NBT 的分塊資料。
 */
public record DataChunkPayload(
        UUID transferId,
        int chunkIndex,
        int totalChunks,
        byte[] data
) implements CustomPacketPayload {

    public static final Type<DataChunkPayload> TYPE = new Type<>(AnbtProtocol.CHANNEL_DATA_CHUNK);

    public static final StreamCodec<RegistryFriendlyByteBuf, DataChunkPayload> CODEC = CustomPacketPayload.codec(
            (payload, buf) -> {
                buf.writeUUID(payload.transferId);
                buf.writeVarInt(payload.chunkIndex);
                buf.writeVarInt(payload.totalChunks);
                buf.writeByteArray(payload.data);
            },
            buf -> new DataChunkPayload(
                    buf.readUUID(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readByteArray(AnbtProtocol.MAX_CHUNK_SIZE + 1024)
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
