package com.avery.anbteditor.protocol;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 將 CompoundTag 以 GZIP 壓縮為二進位 NBT，並進行分塊切割與接收重組。
 */
public final class NbtChunker {

    private static final long MAX_UNCOMPRESSED_BYTES = 16L * 1024L * 1024L;
    private final Map<UUID, PendingTransfer> pending = new ConcurrentHashMap<>();

    private static final class PendingTransfer {
        final byte[][] chunks;
        int receivedCount;

        PendingTransfer(int totalChunks) {
            this.chunks = new byte[totalChunks][];
        }
    }

    public static byte[] compress(CompoundTag tag) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, out);
        return out.toByteArray();
    }

    public static CompoundTag decompress(byte[] compressed) throws IOException {
        try (ByteArrayInputStream in = new ByteArrayInputStream(compressed)) {
            return NbtIo.readCompressed(in, NbtAccounter.create(MAX_UNCOMPRESSED_BYTES));
        }
    }

    public static List<byte[]> split(byte[] data, int maxChunkSize) {
        if (data.length == 0) {
            return List.of(new byte[0]);
        }
        List<byte[]> chunks = new ArrayList<>();
        int offset = 0;
        while (offset < data.length) {
            int len = Math.min(maxChunkSize, data.length - offset);
            byte[] slice = new byte[len];
            System.arraycopy(data, offset, slice, 0, len);
            chunks.add(slice);
            offset += len;
        }
        return chunks;
    }

    /**
     * 接收一個分塊，若所有分塊皆已抵達則重組並解壓回傳 CompoundTag。
     */
    public CompoundTag acceptChunk(UUID transferId, int index, int totalChunks, byte[] data) throws IOException {
        if (totalChunks <= 0 || index < 0 || index >= totalChunks) {
            throw new IOException("無效的分塊索引: " + index + "/" + totalChunks);
        }
        PendingTransfer transfer = pending.computeIfAbsent(transferId, id -> new PendingTransfer(totalChunks));
        if (transfer.chunks.length != totalChunks) {
            pending.remove(transferId);
            throw new IOException("分塊總數不一致: " + totalChunks);
        }
        if (transfer.chunks[index] == null) {
            transfer.chunks[index] = data;
            transfer.receivedCount++;
        }
        if (transfer.receivedCount < totalChunks) {
            return null;
        }
        pending.remove(transferId);
        int totalLen = 0;
        for (byte[] part : transfer.chunks) {
            totalLen += part.length;
        }
        byte[] merged = new byte[totalLen];
        int pos = 0;
        for (byte[] part : transfer.chunks) {
            System.arraycopy(part, 0, merged, pos, part.length);
            pos += part.length;
        }
        return decompress(merged);
    }

    public void clear(UUID transferId) {
        pending.remove(transferId);
    }
}
