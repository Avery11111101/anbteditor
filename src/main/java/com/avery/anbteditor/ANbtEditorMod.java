package com.avery.anbteditor;

import com.avery.anbteditor.protocol.payload.ApplyHeaderPayload;
import com.avery.anbteditor.protocol.payload.ApplyResultPayload;
import com.avery.anbteditor.protocol.payload.DataChunkPayload;
import com.avery.anbteditor.protocol.payload.HandshakePayload;
import com.avery.anbteditor.protocol.payload.RequestDataPayload;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 模組通用入口，負責註冊與 Paper 外掛溝通的 CustomPacketPayload 型別。
 */
public class ANbtEditorMod implements ModInitializer {

    public static final String MOD_ID = "anbteditor";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(HandshakePayload.TYPE, HandshakePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DataChunkPayload.TYPE, DataChunkPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ApplyResultPayload.TYPE, ApplyResultPayload.CODEC);

        PayloadTypeRegistry.serverboundPlay().register(RequestDataPayload.TYPE, RequestDataPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(ApplyHeaderPayload.TYPE, ApplyHeaderPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(DataChunkPayload.TYPE, DataChunkPayload.CODEC);

        LOGGER.info("ANbtEditor initialized (protocol channels registered).");
    }
}
