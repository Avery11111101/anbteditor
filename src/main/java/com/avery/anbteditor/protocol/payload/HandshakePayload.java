package com.avery.anbteditor.protocol.payload;

import com.avery.anbteditor.protocol.AnbtProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * S2C：Paper 外掛向客戶端宣告協定版本與允許的編輯權限遮罩。
 */
public record HandshakePayload(
        int protocolVersion,
        String pluginVersion,
        int capabilityMask
) implements CustomPacketPayload {

    public static final Type<HandshakePayload> TYPE = new Type<>(AnbtProtocol.CHANNEL_HANDSHAKE);

    public static final StreamCodec<RegistryFriendlyByteBuf, HandshakePayload> CODEC = CustomPacketPayload.codec(
            (payload, buf) -> {
                buf.writeVarInt(payload.protocolVersion);
                buf.writeUtf(payload.pluginVersion, 64);
                buf.writeVarInt(payload.capabilityMask);
            },
            buf -> new HandshakePayload(
                    buf.readVarInt(),
                    buf.readUtf(64),
                    buf.readVarInt()
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public boolean supports(int capBit) {
        return (capabilityMask & capBit) != 0;
    }
}
