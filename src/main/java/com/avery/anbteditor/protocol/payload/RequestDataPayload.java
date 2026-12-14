package com.avery.anbteditor.protocol.payload;

import com.avery.anbteditor.protocol.AnbtProtocol;
import com.avery.anbteditor.protocol.TargetLocator;
import com.avery.anbteditor.protocol.TargetType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/**
 * C2S：客戶端向伺服器請求目標的完整 NBT 資料。
 */
public record RequestDataPayload(
        UUID requestId,
        TargetType targetType,
        TargetLocator locator
) implements CustomPacketPayload {

    public static final Type<RequestDataPayload> TYPE = new Type<>(AnbtProtocol.CHANNEL_REQUEST_DATA);

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestDataPayload> CODEC = CustomPacketPayload.codec(
            (payload, buf) -> {
                buf.writeUUID(payload.requestId);
                buf.writeVarInt(payload.targetType.id());
                payload.locator.write(buf, payload.targetType);
            },
            buf -> {
                UUID requestId = buf.readUUID();
                TargetType type = TargetType.fromId(buf.readVarInt());
                TargetLocator locator = TargetLocator.read(buf, type);
                return new RequestDataPayload(requestId, type, locator);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
