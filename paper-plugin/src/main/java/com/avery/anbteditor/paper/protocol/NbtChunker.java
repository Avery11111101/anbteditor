package com.avery.anbteditor.paper.protocol;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * 負責 GZIP 壓縮／解壓縮與 24 KB 分塊切割／重組，並提供 Zip Bomb 上限保護。
 */
public final class NbtChunker {

    public static final int MAX_CHUNK_SIZE = 24_576;
    public static final int MAX_PACKET_CHUNK_BYTES = 25_600;
    public static final int MAX_DECOMPRESSED_BYTES = 16 * 1024 * 1024;

    private NbtChunker() {
    }

    public static byte[] gzipCompress(byte[] raw) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(baos)) {
            gzip.write(raw);
        }
        return baos.toByteArray();
    }

    public static byte[] gzipDecompress(byte[] compressed) throws IOException {
        try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int read;
            while ((read = gzip.read(buffer)) != -1) {
                total += read;
                if (total > MAX_DECOMPRESSED_BYTES) {
                    throw new IOException("解壓後資料超過 16 MB 上限");
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    public static List<byte[]> split(byte[] compressed) {
        if (compressed.length == 0) {
            return List.of(new byte[0]);
        }
        List<byte[]> chunks = new ArrayList<>();
        for (int offset = 0; offset < compressed.length; offset += MAX_CHUNK_SIZE) {
            int end = Math.min(compressed.length, offset + MAX_CHUNK_SIZE);
            chunks.add(Arrays.copyOfRange(compressed, offset, end));
        }
        return chunks;
    }
}
