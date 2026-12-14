package com.avery.anbteditor.paper.nbt;

import com.avery.anbteditor.paper.nbt.NbtTargetHandler.TargetException;
import com.avery.anbteditor.paper.protocol.AnbtProtocol;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Entity;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.lang.reflect.Method;

/**
 * 透過反射橋接 Paper 伺服器的 Mojang-mapped NBT API，避免編譯期綁定單一 NMS 版本。
 */
public final class NmsNbtBridge {

    private static Class<?> compoundTagClass;
    private static Method nbtIoReadMethod;
    private static Method nbtIoWriteMethod;

    private NmsNbtBridge() {
    }

    private static void ensureInit() throws TargetException {
        if (compoundTagClass != null) {
            return;
        }
        try {
            compoundTagClass = Class.forName("net.minecraft.nbt.CompoundTag");
            Class<?> nbtIoClass = Class.forName("net.minecraft.nbt.NbtIo");
            nbtIoReadMethod = nbtIoClass.getMethod("read", DataInput.class);
            nbtIoWriteMethod = nbtIoClass.getMethod("write", compoundTagClass, DataOutput.class);
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INTERNAL_ERROR, "無法初始化 Paper NMS NBT 橋接: " + e.getMessage());
        }
    }

    public static byte[] readEntityNbt(Entity entity) throws TargetException {
        ensureInit();
        try {
            Object nmsEntity = entity.getClass().getMethod("getHandle").invoke(entity);
            Object tag = compoundTagClass.getConstructor().newInstance();
            Method saveMethod = nmsEntity.getClass().getMethod("saveWithoutId", compoundTagClass);
            saveMethod.invoke(nmsEntity, tag);
            return writeTagToBytes(tag);
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INTERNAL_ERROR, "讀取實體 NBT 失敗: " + e.getMessage());
        }
    }

    public static void applyEntityNbt(Entity entity, byte[] rawNbt) throws TargetException {
        ensureInit();
        try {
            Object tag = readTagFromBytes(rawNbt);
            Object nmsEntity = entity.getClass().getMethod("getHandle").invoke(entity);
            Method loadMethod = nmsEntity.getClass().getMethod("load", compoundTagClass);
            loadMethod.invoke(nmsEntity, tag);
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INVALID_FORMAT, "套用實體 NBT 失敗: " + e.getMessage());
        }
    }

    public static byte[] readBlockEntityNbt(BlockState state) throws TargetException {
        ensureInit();
        try {
            Method getTileMethod = state.getClass().getMethod("getTileEntity");
            Object blockEntity = getTileMethod.invoke(state);
            if (blockEntity == null) {
                throw new TargetException(AnbtProtocol.STATUS_TARGET_NOT_FOUND, "此方塊沒有方塊實體");
            }
            Object level = blockEntity.getClass().getMethod("getLevel").invoke(blockEntity);
            Object registryAccess = level.getClass().getMethod("registryAccess").invoke(level);
            Class<?> providerClass = Class.forName("net.minecraft.core.HolderLookup$Provider");
            Method saveMethod = blockEntity.getClass().getMethod("saveWithFullMetadata", providerClass);
            Object tag = saveMethod.invoke(blockEntity, registryAccess);
            return writeTagToBytes(tag);
        } catch (TargetException te) {
            throw te;
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INTERNAL_ERROR, "讀取方塊實體 NBT 失敗: " + e.getMessage());
        }
    }

    public static void applyBlockEntityNbt(BlockState state, byte[] rawNbt) throws TargetException {
        ensureInit();
        try {
            Object tag = readTagFromBytes(rawNbt);
            Method getTileMethod = state.getClass().getMethod("getTileEntity");
            Object blockEntity = getTileMethod.invoke(state);
            if (blockEntity == null) {
                throw new TargetException(AnbtProtocol.STATUS_TARGET_NOT_FOUND, "此方塊沒有方塊實體");
            }
            Object level = blockEntity.getClass().getMethod("getLevel").invoke(blockEntity);
            Object registryAccess = level.getClass().getMethod("registryAccess").invoke(level);
            Class<?> providerClass = Class.forName("net.minecraft.core.HolderLookup$Provider");
            Method loadMethod = blockEntity.getClass().getMethod("loadWithComponents", compoundTagClass, providerClass);
            loadMethod.invoke(blockEntity, tag, registryAccess);
            blockEntity.getClass().getMethod("setChanged").invoke(blockEntity);
            state.update(true, false);
        } catch (TargetException te) {
            throw te;
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INVALID_FORMAT, "套用方塊實體 NBT 失敗: " + e.getMessage());
        }
    }

    private static byte[] writeTagToBytes(Object tag) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(baos)) {
            nbtIoWriteMethod.invoke(null, tag, out);
        }
        return baos.toByteArray();
    }

    private static Object readTagFromBytes(byte[] rawNbt) throws Exception {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(rawNbt))) {
            return nbtIoReadMethod.invoke(null, in);
        }
    }
}
