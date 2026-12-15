package com.avery.anbteditor.paper.nbt;

import com.avery.anbteditor.paper.protocol.AnbtProtocol;
import com.avery.anbteditor.paper.protocol.AnbtProtocol.TargetType;
import com.avery.anbteditor.paper.protocol.ByteBufIO;
import com.avery.anbteditor.paper.protocol.NbtChunker;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.UUID;

/**
 * 負責依 TargetType 定位目標、檢查權限並讀寫標準二進位 NBT（未壓縮之 CompoundTag 位元組）。
 */
public final class NbtTargetHandler {

    private NbtTargetHandler() {
    }

    private static boolean hasNode(Player player, String permissionNode) {
        return player.isOp()
                || player.hasPermission("anbteditor.use")
                || player.hasPermission(permissionNode);
    }

    public static int computeCapabilityMask(Player player) {
        int mask = 0;
        if (hasPermission(player, TargetType.INVENTORY_SLOT)) {
            mask |= AnbtProtocol.CAP_ITEM;
        }
        if (hasPermission(player, TargetType.ENTITY_UUID)) {
            mask |= AnbtProtocol.CAP_ENTITY;
        }
        if (hasPermission(player, TargetType.BLOCK_POS)) {
            mask |= AnbtProtocol.CAP_BLOCK_ENTITY;
        }
        if (hasPermission(player, TargetType.PLAYER_UUID)) {
            mask |= AnbtProtocol.CAP_PLAYER;
        }
        return mask;
    }

    public static boolean hasPermission(Player player, TargetType type) {
        return switch (type) {
            case INVENTORY_SLOT -> hasNode(player, "anbteditor.use.item");
            case ENTITY_UUID -> hasNode(player, "anbteditor.use.entity");
            case BLOCK_POS -> hasNode(player, "anbteditor.use.block");
            case PLAYER_UUID -> hasNode(player, "anbteditor.use.player");
        };
    }

    public static TargetLocator readLocator(DataInputStream in, TargetType type) throws IOException {
        return switch (type) {
            case INVENTORY_SLOT -> new TargetLocator(type, ByteBufIO.readVarInt(in), null, 0, 0, 0);
            case ENTITY_UUID, PLAYER_UUID -> new TargetLocator(type, -1, ByteBufIO.readUuid(in), 0, 0, 0);
            case BLOCK_POS -> {
                int[] pos = ByteBufIO.unpackBlockPos(in.readLong());
                yield new TargetLocator(type, -1, null, pos[0], pos[1], pos[2]);
            }
        };
    }

    public static byte[] readRawNbt(Player requester, TargetLocator locator) throws TargetException {
        if (!hasPermission(requester, locator.type())) {
            throw new TargetException(AnbtProtocol.STATUS_PERMISSION_DENIED, "權限不足，無法讀取此目標");
        }

        return switch (locator.type()) {
            case INVENTORY_SLOT -> readInventorySlot(requester, locator.slotIndex());
            case ENTITY_UUID -> readEntityNbt(requester, locator.uuid());
            case BLOCK_POS -> readBlockEntityNbt(requester, locator.x(), locator.y(), locator.z());
            case PLAYER_UUID -> readPlayerNbt(requester, locator.uuid());
        };
    }

    public static String applyRawNbt(Player requester, TargetLocator locator, byte[] rawNbt) throws TargetException {
        if (!hasPermission(requester, locator.type())) {
            throw new TargetException(AnbtProtocol.STATUS_PERMISSION_DENIED, "權限不足，無法寫入此目標");
        }

        return switch (locator.type()) {
            case INVENTORY_SLOT -> applyInventorySlot(requester, locator.slotIndex(), rawNbt);
            case ENTITY_UUID -> applyEntityNbt(requester, locator.uuid(), rawNbt);
            case BLOCK_POS -> applyBlockEntityNbt(requester, locator.x(), locator.y(), locator.z(), rawNbt);
            case PLAYER_UUID -> applyPlayerNbt(requester, locator.uuid(), rawNbt);
        };
    }

    public static String readSnbt(Player requester, TargetLocator locator) throws TargetException {
        byte[] raw = readRawNbt(requester, locator);
        return NmsNbtBridge.rawNbtToSnbt(raw);
    }

    public static String applySnbt(Player requester, TargetLocator locator, String snbt, boolean merge) throws TargetException {
        if (!hasPermission(requester, locator.type())) {
            throw new TargetException(AnbtProtocol.STATUS_PERMISSION_DENIED, "權限不足，無法寫入此目標");
        }
        byte[] nextRaw;
        if (merge) {
            byte[] currentRaw = readRawNbt(requester, locator);
            nextRaw = NmsNbtBridge.mergeSnbt(currentRaw, snbt);
        } else {
            nextRaw = NmsNbtBridge.snbtToRawNbt(snbt);
        }
        return applyRawNbt(requester, locator, nextRaw);
    }

    private static byte[] readInventorySlot(Player player, int slot) throws TargetException {
        if (slot < 0 || slot > 40) {
            throw new TargetException(AnbtProtocol.STATUS_INVALID_FORMAT, "無效的背包槽位: " + slot);
        }
        ItemStack item = player.getInventory().getItem(slot);
        if (item == null || item.getType() == Material.AIR) {
            throw new TargetException(AnbtProtocol.STATUS_TARGET_NOT_FOUND, "目標槽位為空");
        }
        try {
            byte[] gzipped = item.serializeAsBytes();
            return NbtChunker.gzipDecompress(gzipped);
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INTERNAL_ERROR, "序列化物品失敗: " + e.getMessage());
        }
    }

    private static String applyInventorySlot(Player player, int slot, byte[] rawNbt) throws TargetException {
        if (slot < 0 || slot > 40) {
            throw new TargetException(AnbtProtocol.STATUS_INVALID_FORMAT, "無效的背包槽位: " + slot);
        }
        try {
            byte[] gzipped = NbtChunker.gzipCompress(rawNbt);
            ItemStack item = ItemStack.deserializeBytes(gzipped);
            player.getInventory().setItem(slot, item);
            player.updateInventory();
            return "已套用至背包槽位 " + slot;
        } catch (Exception e) {
            throw new TargetException(AnbtProtocol.STATUS_INVALID_FORMAT, "無效的物品 NBT 格式: " + e.getMessage());
        }
    }

    private static byte[] readEntityNbt(Player requester, UUID entityUuid) throws TargetException {
        Entity entity = Bukkit.getEntity(entityUuid);
        if (entity == null || !entity.getWorld().equals(requester.getWorld())) {
            throw new TargetException(AnbtProtocol.STATUS_TARGET_NOT_FOUND, "找不到指定實體");
        }
        return NmsNbtBridge.readEntityNbt(entity);
    }

    private static String applyEntityNbt(Player requester, UUID entityUuid, byte[] rawNbt) throws TargetException {
        Entity entity = Bukkit.getEntity(entityUuid);
        if (entity == null || !entity.getWorld().equals(requester.getWorld())) {
            throw new TargetException(AnbtProtocol.STATUS_TARGET_NOT_FOUND, "找不到指定實體");
        }
        NmsNbtBridge.applyEntityNbt(entity, rawNbt);
        return "已套用至實體 " + entity.getType().name();
    }

    private static byte[] readBlockEntityNbt(Player requester, int x, int y, int z) throws TargetException {
        Location loc = new Location(requester.getWorld(), x, y, z);
        if (!loc.getWorld().isChunkLoaded(x >> 4, z >> 4)) {
            throw new TargetException(AnbtProtocol.STATUS_TARGET_NOT_FOUND, "目標區塊未載入");
        }
        BlockState state = loc.getBlock().getState();
        return NmsNbtBridge.readBlockEntityNbt(state);
    }

    private static String applyBlockEntityNbt(Player requester, int x, int y, int z, byte[] rawNbt) throws TargetException {
        Location loc = new Location(requester.getWorld(), x, y, z);
        if (!loc.getWorld().isChunkLoaded(x >> 4, z >> 4)) {
            throw new TargetException(AnbtProtocol.STATUS_TARGET_NOT_FOUND, "目標區塊未載入");
        }
        BlockState state = loc.getBlock().getState();
        NmsNbtBridge.applyBlockEntityNbt(state, rawNbt);
        return "已套用至方塊實體 (" + x + ", " + y + ", " + z + ")";
    }

    private static byte[] readPlayerNbt(Player requester, UUID playerUuid) throws TargetException {
        Player target = Bukkit.getPlayer(playerUuid);
        if (target == null) {
            throw new TargetException(AnbtProtocol.STATUS_TARGET_NOT_FOUND, "找不到指定線上玩家");
        }
        if (!target.getUniqueId().equals(requester.getUniqueId()) && !requester.isOp()) {
            throw new TargetException(AnbtProtocol.STATUS_PERMISSION_DENIED, "僅 OP 可讀取其他玩家資料");
        }
        return NmsNbtBridge.readEntityNbt(target);
    }

    private static String applyPlayerNbt(Player requester, UUID playerUuid, byte[] rawNbt) throws TargetException {
        Player target = Bukkit.getPlayer(playerUuid);
        if (target == null) {
            throw new TargetException(AnbtProtocol.STATUS_TARGET_NOT_FOUND, "找不到指定線上玩家");
        }
        if (!target.getUniqueId().equals(requester.getUniqueId()) && !requester.isOp()) {
            throw new TargetException(AnbtProtocol.STATUS_PERMISSION_DENIED, "僅 OP 可修改其他玩家資料");
        }
        NmsNbtBridge.applyEntityNbt(target, rawNbt);
        target.updateInventory();
        return "已套用至玩家 " + target.getName();
    }

    public record TargetLocator(TargetType type, int slotIndex, UUID uuid, int x, int y, int z) {
    }

    public static final class TargetException extends Exception {
        public final int status;

        public TargetException(int status, String message) {
            super(message);
            this.status = status;
        }
    }
}
