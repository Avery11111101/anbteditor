package com.avery.anbteditor.protocol;

import net.minecraft.resources.Identifier;

/**
 * ANbtEditor 與 Paper 外掛之間的通訊協定常數定義。
 */
public final class AnbtProtocol {

    public static final String MOD_ID = "anbteditor";
    public static final int PROTOCOL_VERSION = 1;
    public static final int MAX_CHUNK_SIZE = 24 * 1024;

    public static final int CAP_ITEM = 1;
    public static final int CAP_ENTITY = 1 << 1;
    public static final int CAP_BLOCK_ENTITY = 1 << 2;
    public static final int CAP_PLAYER = 1 << 3;

    public static final Identifier CHANNEL_HANDSHAKE = Identifier.fromNamespaceAndPath(MOD_ID, "handshake");
    public static final Identifier CHANNEL_REQUEST_DATA = Identifier.fromNamespaceAndPath(MOD_ID, "request_data");
    public static final Identifier CHANNEL_APPLY_HEADER = Identifier.fromNamespaceAndPath(MOD_ID, "apply_header");
    public static final Identifier CHANNEL_DATA_CHUNK = Identifier.fromNamespaceAndPath(MOD_ID, "data_chunk");
    public static final Identifier CHANNEL_APPLY_RESULT = Identifier.fromNamespaceAndPath(MOD_ID, "apply_result");

    private AnbtProtocol() {
    }
}
