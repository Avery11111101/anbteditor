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
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * 透過反射橋接 Paper 伺服器的 Mojang-mapped NBT API，相容 1.21.5 以下（CompoundTag）與 1.21.6+ / 26.x（ValueInput / ValueOutput）。
 */
public final class NmsNbtBridge {

    private static Class<?> compoundTagClass;
    private static Method nbtIoReadMethod;
    private static Method nbtIoWriteMethod;
    private static Method tagParserMethod;
    private static Method compoundTagMergeMethod;

    private static boolean supportsValueIo;
    private static Class<?> holderLookupProviderClass;
    private static Class<?> valueInputClass;
    private static Class<?> valueOutputClass;
    private static Object problemReporterDiscarding;
    private static Method tagValueOutputCreateMethod;
    private static Method tagValueOutputBuildMethod;
    private static Method tagValueInputCreateMethod;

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
            holderLookupProviderClass = Class.forName("net.minecraft.core.HolderLookup$Provider");
            compoundTagMergeMethod = compoundTagClass.getMethod("merge", compoundTagClass);
            Class<?> tagParserClass = Class.forName("net.minecraft.nbt.TagParser");
            tagParserMethod = findMethod(tagParserClass, "parseCompoundFully", String.class);
            if (tagParserMethod == null) {
                tagParserMethod = findMethod(tagParserClass, "parseTag", String.class);
            }
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INTERNAL_ERROR, "無法初始化 Paper NMS NBT 橋接: " + unwrapMessage(e));
        }

        try {
            Class<?> problemReporterClass = Class.forName("net.minecraft.util.ProblemReporter");
            Class<?> tagValueOutputClass = Class.forName("net.minecraft.world.level.storage.TagValueOutput");
            Class<?> tagValueInputClass = Class.forName("net.minecraft.world.level.storage.TagValueInput");
            valueOutputClass = Class.forName("net.minecraft.world.level.storage.ValueOutput");
            valueInputClass = Class.forName("net.minecraft.world.level.storage.ValueInput");
            problemReporterDiscarding = problemReporterClass.getField("DISCARDING").get(null);
            tagValueOutputCreateMethod = tagValueOutputClass.getMethod("createWithContext", problemReporterClass, holderLookupProviderClass);
            tagValueOutputBuildMethod = tagValueOutputClass.getMethod("buildResult");
            tagValueInputCreateMethod = tagValueInputClass.getMethod("create", problemReporterClass, holderLookupProviderClass, compoundTagClass);
            supportsValueIo = true;
        } catch (Exception ignored) {
            supportsValueIo = false;
        }
    }

    public static byte[] readEntityNbt(Entity entity) throws TargetException {
        ensureInit();
        try {
            Object nmsEntity = entity.getClass().getMethod("getHandle").invoke(entity);
            if (supportsValueIo) {
                Method saveValueMethod = findMethod(nmsEntity.getClass(), "saveWithoutId", valueOutputClass);
                if (saveValueMethod != null) {
                    Object registryAccess = getEntityRegistryAccess(nmsEntity);
                    Object out = tagValueOutputCreateMethod.invoke(null, problemReporterDiscarding, registryAccess);
                    saveValueMethod.invoke(nmsEntity, out);
                    Object tag = tagValueOutputBuildMethod.invoke(out);
                    return writeTagToBytes(tag);
                }
            }
            Object tag = compoundTagClass.getConstructor().newInstance();
            Method saveMethod = nmsEntity.getClass().getMethod("saveWithoutId", compoundTagClass);
            saveMethod.invoke(nmsEntity, tag);
            return writeTagToBytes(tag);
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INTERNAL_ERROR, "讀取實體 NBT 失敗: " + unwrapMessage(e));
        }
    }

    public static void applyEntityNbt(Entity entity, byte[] rawNbt) throws TargetException {
        ensureInit();
        try {
            Object tag = readTagFromBytes(rawNbt);
            Object nmsEntity = entity.getClass().getMethod("getHandle").invoke(entity);
            if (supportsValueIo) {
                Method loadValueMethod = findMethod(nmsEntity.getClass(), "load", valueInputClass);
                if (loadValueMethod != null) {
                    Object registryAccess = getEntityRegistryAccess(nmsEntity);
                    Object input = tagValueInputCreateMethod.invoke(null, problemReporterDiscarding, registryAccess, tag);
                    loadValueMethod.invoke(nmsEntity, input);
                    return;
                }
            }
            Method loadMethod = nmsEntity.getClass().getMethod("load", compoundTagClass);
            loadMethod.invoke(nmsEntity, tag);
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INVALID_FORMAT, "套用實體 NBT 失敗: " + unwrapMessage(e));
        }
    }

    public static byte[] readBlockEntityNbt(BlockState state) throws TargetException {
        ensureInit();
        try {
            Object blockEntity = getBlockEntity(state);
            Object level = blockEntity.getClass().getMethod("getLevel").invoke(blockEntity);
            Object registryAccess = level.getClass().getMethod("registryAccess").invoke(level);
            Method saveMethod = blockEntity.getClass().getMethod("saveWithFullMetadata", holderLookupProviderClass);
            Object tag = saveMethod.invoke(blockEntity, registryAccess);
            return writeTagToBytes(tag);
        } catch (TargetException te) {
            throw te;
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INTERNAL_ERROR, "讀取方塊實體 NBT 失敗: " + unwrapMessage(e));
        }
    }

    public static void applyBlockEntityNbt(BlockState state, byte[] rawNbt) throws TargetException {
        ensureInit();
        try {
            Object tag = readTagFromBytes(rawNbt);
            Object blockEntity = getBlockEntity(state);
            Object level = blockEntity.getClass().getMethod("getLevel").invoke(blockEntity);
            Object registryAccess = level.getClass().getMethod("registryAccess").invoke(level);

            boolean loaded = false;
            if (supportsValueIo) {
                Method loadValueMethod = findMethod(blockEntity.getClass(), "loadWithComponents", valueInputClass);
                if (loadValueMethod != null) {
                    Object input = tagValueInputCreateMethod.invoke(null, problemReporterDiscarding, registryAccess, tag);
                    loadValueMethod.invoke(blockEntity, input);
                    loaded = true;
                }
            }
            if (!loaded) {
                Method loadMethod = blockEntity.getClass().getMethod("loadWithComponents", compoundTagClass, holderLookupProviderClass);
                loadMethod.invoke(blockEntity, tag, registryAccess);
            }
            blockEntity.getClass().getMethod("setChanged").invoke(blockEntity);
            state.update(true, false);
        } catch (TargetException te) {
            throw te;
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INVALID_FORMAT, "套用方塊實體 NBT 失敗: " + unwrapMessage(e));
        }
    }

    private static Object getEntityRegistryAccess(Object nmsEntity) throws Exception {
        Object level = nmsEntity.getClass().getMethod("level").invoke(nmsEntity);
        return level.getClass().getMethod("registryAccess").invoke(level);
    }

    private static Object getBlockEntity(BlockState state) throws Exception {
        Method getTileMethod = findDeclaredMethod(state.getClass(), "getTileEntity");
        if (getTileMethod != null) {
            getTileMethod.setAccessible(true);
            Object blockEntity = getTileMethod.invoke(state);
            if (blockEntity == null) {
                throw new TargetException(AnbtProtocol.STATUS_TARGET_NOT_FOUND, "此方塊沒有方塊實體");
            }
            return blockEntity;
        }
        throw new TargetException(AnbtProtocol.STATUS_TARGET_NOT_FOUND, "此方塊不支援方塊實體讀取");
    }

    private static Method findMethod(Class<?> type, String name, Class<?>... params) {
        try {
            return type.getMethod(name, params);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    private static Method findDeclaredMethod(Class<?> type, String name, Class<?>... params) {
        Class<?> current = type;
        while (current != null && current != Object.class) {
            try {
                return current.getDeclaredMethod(name, params);
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    private static String unwrapMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current instanceof InvocationTargetException && current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() != null ? current.getMessage() : current.getClass().getSimpleName();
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

    public static String rawNbtToSnbt(byte[] rawNbt) throws TargetException {
        ensureInit();
        try {
            Object tag = readTagFromBytes(rawNbt);
            return tag.toString();
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INTERNAL_ERROR, "轉換 SNBT 失敗: " + unwrapMessage(e));
        }
    }

    public static byte[] snbtToRawNbt(String snbt) throws TargetException {
        ensureInit();
        try {
            Object tag = parseSnbtToTag(snbt);
            return writeTagToBytes(tag);
        } catch (TargetException te) {
            throw te;
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INVALID_FORMAT, "SNBT 語法錯誤: " + unwrapMessage(e));
        }
    }

    public static byte[] mergeSnbt(byte[] baseRawNbt, String patchSnbt) throws TargetException {
        ensureInit();
        try {
            Object baseTag = readTagFromBytes(baseRawNbt);
            Object patchTag = parseSnbtToTag(patchSnbt);
            compoundTagMergeMethod.invoke(baseTag, patchTag);
            return writeTagToBytes(baseTag);
        } catch (TargetException te) {
            throw te;
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INVALID_FORMAT, "合併 SNBT 失敗: " + unwrapMessage(e));
        }
    }

    private static Object parseSnbtToTag(String snbt) throws Exception {
        if (tagParserMethod == null) {
            throw new TargetException(AnbtProtocol.STATUS_INTERNAL_ERROR, "伺服器不支援 TagParser 解析");
        }
        Object parsed = tagParserMethod.invoke(null, snbt);
        if (parsed == null || !compoundTagClass.isInstance(parsed)) {
            throw new TargetException(AnbtProtocol.STATUS_INVALID_FORMAT, "SNBT 必須為複合標籤 {...}");
        }
        return parsed;
    }
}
