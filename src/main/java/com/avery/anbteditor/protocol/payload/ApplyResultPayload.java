package com.avery.anbteditor.protocol.payload;

import com.avery.anbteditor.protocol.AnbtProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/**
 * S2C：伺服器回應 ApplyData 的驗證與寫回結果。
 */
public record ApplyResultPayload(
        UUID transferId,
        Status status,
        String message
) implements CustomPacketPayload {

    public enum Status {
        OK(0),
        PERMISSION_DENIED(1),
        INVALID_FORMAT(2),
        TARGET_NOT_FOUND(3),
        INTERNAL_ERROR(4);

        private final int id;

        Status(int id) {
            this.id = id;
        }

        public int id() {
            return id;
        }

        public static Status fromId(int id) {
            for (Status s : values()) {
                if (s.id == id) {
                    return s;
                }
            }
            return INTERNAL_ERROR;
        }
    }

    public static final Type<ApplyResultPayload> TYPE = new Type<>(AnbtProtocol.CHANNEL_APPLY_RESULT);

    public static final StreamCodec<RegistryFriendlyByteBuf, ApplyResultPayload> CODEC = CustomPacketPayload.codec(
            (payload, buf) -> {
                buf.writeUUID(payload.transferId);
                buf.writeVarInt(payload.status.id());
                buf.writeUtf(payload.message, 512);
            },
            buf -> new ApplyResultPayload(
                    buf.readUUID(),
                    Status.fromId(buf.readVarInt()),
                    buf.readUtf(512)
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
