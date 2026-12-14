package com.avery.anbteditor.paper.protocol;

/**
 * ANbtEditor Paper 橋接協定常數與列舉定義（協定版本 1）。
 */
public final class AnbtProtocol {

    public static final int PROTOCOL_VERSION = 1;

    public static final String CHANNEL_HANDSHAKE = "anbteditor:handshake";
    public static final String CHANNEL_REQUEST_DATA = "anbteditor:request_data";
    public static final String CHANNEL_APPLY_HEADER = "anbteditor:apply_header";
    public static final String CHANNEL_DATA_CHUNK = "anbteditor:data_chunk";
    public static final String CHANNEL_APPLY_RESULT = "anbteditor:apply_result";

    public static final int CAP_ITEM = 1 << 0;
    public static final int CAP_ENTITY = 1 << 1;
    public static final int CAP_BLOCK_ENTITY = 1 << 2;
    public static final int CAP_PLAYER = 1 << 3;

    public static final int STATUS_OK = 0;
    public static final int STATUS_PERMISSION_DENIED = 1;
    public static final int STATUS_INVALID_FORMAT = 2;
    public static final int STATUS_TARGET_NOT_FOUND = 3;
    public static final int STATUS_INTERNAL_ERROR = 4;

    private AnbtProtocol() {
    }

    public enum TargetType {
        INVENTORY_SLOT(0),
        ENTITY_UUID(1),
        BLOCK_POS(2),
        PLAYER_UUID(3);

        public final int id;

        TargetType(int id) {
            this.id = id;
        }

        public static TargetType fromId(int id) {
            for (TargetType type : values()) {
                if (type.id == id) {
                    return type;
                }
            }
            throw new IllegalArgumentException("未知的 TargetType: " + id);
        }
    }
}
