package com.avery.anbteditor.backend;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.UUID;

/**
 * 代表可被編輯的目標類型（物品槽位、實體、方塊實體、玩家）。
 */
public sealed interface EditorTarget permits
        EditorTarget.ItemSlotTarget,
        EditorTarget.EntityTarget,
        EditorTarget.BlockEntityTarget,
        EditorTarget.PlayerTarget {

    String displayTitle();

    record ItemSlotTarget(int inventorySlot, ItemStack snapshot) implements EditorTarget {
        @Override
        public String displayTitle() {
            return snapshot.getHoverName().getString() + " (Slot " + inventorySlot + ")";
        }
    }

    record EntityTarget(UUID entityUuid, int networkId, String entityName) implements EditorTarget {
        @Override
        public String displayTitle() {
            return entityName;
        }
    }

    record BlockEntityTarget(BlockPos pos, ResourceKey<Level> dimension, String blockName) implements EditorTarget {
        @Override
        public String displayTitle() {
            return blockName + " [" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "]";
        }
    }

    record PlayerTarget(UUID playerUuid, String playerName) implements EditorTarget {
        @Override
        public String displayTitle() {
            return "Player: " + playerName;
        }
    }
}
