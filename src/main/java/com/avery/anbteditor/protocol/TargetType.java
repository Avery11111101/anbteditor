package com.avery.anbteditor.protocol;

/**
 * 協定支援的編輯目標類型。
 */
public enum TargetType {
    INVENTORY_SLOT(0),
    ENTITY_UUID(1),
    BLOCK_POS(2),
    PLAYER_UUID(3);

    private final int id;

    TargetType(int id) {
        this.id = id;
    }

    public int id() {
        return id;
    }

    public static TargetType fromId(int id) {
        for (TargetType value : values()) {
            if (value.id == id) {
                return value;
            }
        }
        throw new IllegalArgumentException("Unknown TargetType id: " + id);
    }
}
