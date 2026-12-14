package com.avery.anbteditor.paper.protocol;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * 提供與 Minecraft 標準一致的 VarInt、UTF-8 字串、UUID 與 BlockPos 二進位讀寫工具。
 */
public final class ByteBufIO {

    private ByteBufIO() {
    }

    public static int readVarInt(DataInputStream in) throws IOException {
        int value = 0;
        int position = 0;
        byte currentByte;
        while (true) {
            currentByte = in.readByte();
            value |= (currentByte & 0x7F) << position;
            if ((currentByte & 0x80) == 0) {
                break;
            }
            position += 7;
            if (position >= 32) {
                throw new IOException("VarInt 過長");
            }
        }
        return value;
    }

    public static void writeVarInt(DataOutputStream out, int value) throws IOException {
        int v = value;
        while ((v & ~0x7F) != 0) {
            out.writeByte((v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.writeByte(v);
    }

    public static String readString(DataInputStream in, int maxLength) throws IOException {
        int len = readVarInt(in);
        if (len < 0 || len > maxLength * 4) {
            throw new IOException("字串位元組長度異常: " + len);
        }
        byte[] bytes = in.readNBytes(len);
        if (bytes.length != len) {
            throw new IOException("字串資料不完整");
        }
        String result = new String(bytes, StandardCharsets.UTF_8);
        if (result.length() > maxLength) {
            throw new IOException("字串超過最大長度限制: " + maxLength);
        }
        return result;
    }

    public static void writeString(DataOutputStream out, String value, int maxLength) throws IOException {
        if (value.length() > maxLength) {
            value = value.substring(0, maxLength);
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        writeVarInt(out, bytes.length);
        out.write(bytes);
    }

    public static UUID readUuid(DataInputStream in) throws IOException {
        long msb = in.readLong();
        long lsb = in.readLong();
        return new UUID(msb, lsb);
    }

    public static void writeUuid(DataOutputStream out, UUID uuid) throws IOException {
        out.writeLong(uuid.getMostSignificantBits());
        out.writeLong(uuid.getLeastSignificantBits());
    }

    public static byte[] readByteArray(DataInputStream in, int maxLength) throws IOException {
        int len = readVarInt(in);
        if (len < 0 || len > maxLength) {
            throw new IOException("ByteArray 長度異常: " + len);
        }
        byte[] bytes = in.readNBytes(len);
        if (bytes.length != len) {
            throw new IOException("ByteArray 資料不完整");
        }
        return bytes;
    }

    public static void writeByteArray(DataOutputStream out, byte[] data) throws IOException {
        writeVarInt(out, data.length);
        out.write(data);
    }

    public static int[] unpackBlockPos(long packed) {
        int x = (int) (packed >> 38);
        int y = (int) (packed << 52 >> 52);
        int z = (int) (packed << 26 >> 38);
        return new int[]{x, y, z};
    }

    public static DataInputStream newInput(byte[] data) {
        return new DataInputStream(new ByteArrayInputStream(data));
    }

    public static byte[] buildPacket(PacketWriter writer) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(baos)) {
            writer.write(out);
        }
        return baos.toByteArray();
    }

    @FunctionalInterface
    public interface PacketWriter {
        void write(DataOutputStream out) throws IOException;
    }
}
