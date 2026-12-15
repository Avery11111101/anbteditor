package com.avery.anbteditor.client;

import com.avery.anbteditor.backend.ApplyOutcome;
import com.avery.anbteditor.protocol.AnbtProtocol;
import com.avery.anbteditor.protocol.NbtChunker;
import com.avery.anbteditor.protocol.TargetLocator;
import com.avery.anbteditor.protocol.TargetType;
import com.avery.anbteditor.protocol.payload.ApplyHeaderPayload;
import com.avery.anbteditor.protocol.payload.ApplyResultPayload;
import com.avery.anbteditor.protocol.payload.DataChunkPayload;
import com.avery.anbteditor.protocol.payload.HandshakePayload;
import com.avery.anbteditor.protocol.payload.RequestDataPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.nbt.CompoundTag;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * 客戶端網路收發層：管理 Paper 外掛 Handshake 狀態、請求/回應 Future 以及分塊傳輸。
 */
public final class PaperClientNetwork {

    private static volatile HandshakePayload activeHandshake;
    private static final NbtChunker CHUNKER = new NbtChunker();
    private static final Map<UUID, CompletableFuture<CompoundTag>> PENDING_READS = new ConcurrentHashMap<>();
    private static final Map<UUID, CompletableFuture<ApplyOutcome>> PENDING_APPLIES = new ConcurrentHashMap<>();

    private PaperClientNetwork() {
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(HandshakePayload.TYPE, (payload, context) ->
                activeHandshake = payload
        );

        ClientPlayNetworking.registerGlobalReceiver(DataChunkPayload.TYPE, (payload, context) -> {
            UUID transferId = payload.transferId();
            CompletableFuture<CompoundTag> future = PENDING_READS.get(transferId);
            if (future == null) {
                return;
            }
            try {
                CompoundTag completed = CHUNKER.acceptChunk(
                        transferId,
                        payload.chunkIndex(),
                        payload.totalChunks(),
                        payload.data()
                );
                if (completed != null) {
                    PENDING_READS.remove(transferId);
                    future.complete(completed);
                }
            } catch (IOException e) {
                PENDING_READS.remove(transferId);
                CHUNKER.clear(transferId);
                future.completeExceptionally(e);
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(ApplyResultPayload.TYPE, (payload, context) -> {
            UUID transferId = payload.transferId();
            CompletableFuture<ApplyOutcome> applyFuture = PENDING_APPLIES.remove(transferId);
            if (applyFuture != null) {
                boolean ok = payload.status() == ApplyResultPayload.Status.OK;
                applyFuture.complete(new ApplyOutcome(ok, payload.message()));
                return;
            }
            CompletableFuture<CompoundTag> readFuture = PENDING_READS.remove(transferId);
            if (readFuture != null) {
                CHUNKER.clear(transferId);
                String msg = (payload.message() == null || payload.message().isBlank())
                        ? payload.status().name()
                        : payload.message();
                readFuture.completeExceptionally(new IllegalStateException(msg));
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
    }

    public static void reset() {
        activeHandshake = null;
        PENDING_READS.values().forEach(f -> f.cancel(true));
        PENDING_READS.clear();
        PENDING_APPLIES.values().forEach(f -> f.cancel(true));
        PENDING_APPLIES.clear();
    }

    public static HandshakePayload getHandshake() {
        return activeHandshake;
    }

    public static boolean isPluginAvailable() {
        return activeHandshake != null && activeHandshake.protocolVersion() == AnbtProtocol.PROTOCOL_VERSION;
    }

    public static CompletableFuture<CompoundTag> requestData(TargetType type, TargetLocator locator) {
        UUID requestId = UUID.randomUUID();
        CompletableFuture<CompoundTag> future = new CompletableFuture<CompoundTag>()
                .orTimeout(10, TimeUnit.SECONDS);
        PENDING_READS.put(requestId, future);
        future.whenComplete((res, err) -> {
            if (err != null) {
                PENDING_READS.remove(requestId);
                CHUNKER.clear(requestId);
            }
        });
        ClientPlayNetworking.send(new RequestDataPayload(requestId, type, locator));
        return future;
    }

    public static CompletableFuture<ApplyOutcome> applyData(TargetType type, TargetLocator locator, CompoundTag nbt) {
        UUID transferId = UUID.randomUUID();
        byte[] compressed;
        try {
            compressed = NbtChunker.compress(nbt);
        } catch (IOException e) {
            return CompletableFuture.completedFuture(ApplyOutcome.fail("NBT 壓縮失敗: " + e.getMessage()));
        }
        List<byte[]> chunks = NbtChunker.split(compressed, AnbtProtocol.MAX_CHUNK_SIZE);
        CompletableFuture<ApplyOutcome> future = new CompletableFuture<ApplyOutcome>()
                .orTimeout(10, TimeUnit.SECONDS);
        PENDING_APPLIES.put(transferId, future);
        future.whenComplete((res, err) -> {
            if (err != null) {
                PENDING_APPLIES.remove(transferId);
            }
        });

        ClientPlayNetworking.send(new ApplyHeaderPayload(transferId, type, locator, chunks.size(), compressed.length));
        for (int i = 0; i < chunks.size(); i++) {
            ClientPlayNetworking.send(new DataChunkPayload(transferId, i, chunks.size(), chunks.get(i)));
        }
        return future;
    }
}
