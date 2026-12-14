package com.avery.anbteditor.client.ui;

import com.avery.anbteditor.core.ComponentCodecBridge;
import com.avery.anbteditor.core.SnbtUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.Optional;

/**
 * 物品 NBT/SNBT 檔案匯出、匯入與 /give 指令生成工具。
 */
public final class NbtFileIO {

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private NbtFileIO() {
    }

    public static Path getExportDir() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("anbteditor_exports");
    }

    public static String buildGiveCommand(ItemStack stack, HolderLookup.Provider registries) {
        if (stack.isEmpty()) {
            return "";
        }
        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        var entries = ComponentCodecBridge.readComponents(stack, registries);
        StringBuilder sb = new StringBuilder("/give @p ").append(itemId);
        if (!entries.isEmpty()) {
            sb.append('[');
            for (int i = 0; i < entries.size(); i++) {
                if (i > 0) sb.append(',');
                var e = entries.get(i);
                sb.append(e.id()).append('=').append(SnbtUtils.toCompactSnbt(e.serializedValue()));
            }
            sb.append(']');
        }
        if (stack.getCount() > 1) {
            sb.append(' ').append(stack.getCount());
        }
        return sb.toString();
    }

    public static Path exportSnbt(CompoundTag nbt, String prefix) throws IOException {
        Path dir = getExportDir();
        Files.createDirectories(dir);
        String safePrefix = prefix.replaceAll("[^a-zA-Z0-9_\\-]", "_");
        String fileName = safePrefix + "_" + LocalDateTime.now().format(TS_FMT) + ".snbt";
        Path target = dir.resolve(fileName);
        Files.writeString(target, SnbtUtils.toPrettySnbt(nbt), StandardCharsets.UTF_8);
        return target;
    }

    public static Optional<Path> findLatestExport() throws IOException {
        Path dir = getExportDir();
        if (!Files.exists(dir)) {
            return Optional.empty();
        }
        try (var stream = Files.list(dir)) {
            return stream
                    .filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".snbt"))
                    .max(Comparator.comparingLong(p -> p.toFile().lastModified()));
        }
    }

    public static CompoundTag importSnbt(Path file) throws Exception {
        String content = Files.readString(file, StandardCharsets.UTF_8);
        return SnbtUtils.parseCompound(content);
    }
}
