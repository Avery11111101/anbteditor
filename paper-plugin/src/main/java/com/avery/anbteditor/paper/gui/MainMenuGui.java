package com.avery.anbteditor.paper.gui;

import com.avery.anbteditor.paper.nbt.NbtTargetHandler;
import com.avery.anbteditor.paper.protocol.AnbtProtocol.TargetType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;

import java.util.List;

/**
 * `/anbteditor` 主選單 GUI，供沒有安裝客戶端模組的玩家選擇編輯目標。
 */
public final class MainMenuGui {

    private final ChatInputManager chatInput;

    public MainMenuGui(ChatInputManager chatInput) {
        this.chatInput = chatInput;
    }

    public void open(Player player) {
        EditorMenuHolder menu = new EditorMenuHolder(3, "&6&lANbtEditor &8- &f主選單");
        GuiItems.fillBorder(menu.getInventory());

        menu.setButton(10, GuiItems.button(
                Material.DIAMOND_SWORD,
                "&b編輯主手物品",
                List.of("&7編輯目前主手所持物品的名稱、", "&7Lore、附魔、耐久與 SNBT。", "", "&e▶ 點擊開啟")
        ), event -> {
            if (!NbtTargetHandler.hasPermission(player, TargetType.INVENTORY_SLOT)) {
                player.sendMessage(Component.text("[ANbtEditor] 權限不足 (需要 anbteditor.use.item)", NamedTextColor.RED));
                return;
            }
            new ItemEditorGui(this, chatInput).open(player);
        });

        menu.setButton(12, GuiItems.button(
                Material.CREEPER_HEAD,
                "&a編輯準心實體",
                List.of("&7編輯你準心所指向的實體", "&7（名稱、無敵、AI、血量與 SNBT）。", "", "&e▶ 點擊開啟")
        ), event -> {
            if (!NbtTargetHandler.hasPermission(player, TargetType.ENTITY_UUID)) {
                player.sendMessage(Component.text("[ANbtEditor] 權限不足 (需要 anbteditor.use.entity)", NamedTextColor.RED));
                return;
            }
            Entity target = rayTraceEntity(player);
            if (target == null) {
                player.closeInventory();
                player.sendMessage(Component.text("[ANbtEditor] 準心 12 格內找不到任何實體。", NamedTextColor.RED));
                return;
            }
            if (target instanceof Player targetPlayer) {
                if (!targetPlayer.getUniqueId().equals(player.getUniqueId()) && !player.isOp()) {
                    player.sendMessage(Component.text("[ANbtEditor] 僅 OP 可編輯其他玩家資料。", NamedTextColor.RED));
                    return;
                }
            }
            new EntityPlayerGui(this, chatInput, target).open(player);
        });

        menu.setButton(14, GuiItems.button(
                Material.CHEST,
                "&e編輯準心方塊實體",
                List.of("&7檢視與編輯準心指向方塊的", "&7方塊實體 SNBT（箱子、告示牌等）。", "", "&e▶ 點擊開啟")
        ), event -> {
            if (!NbtTargetHandler.hasPermission(player, TargetType.BLOCK_POS)) {
                player.sendMessage(Component.text("[ANbtEditor] 權限不足 (需要 anbteditor.use.block)", NamedTextColor.RED));
                return;
            }
            Block target = rayTraceBlock(player);
            if (target == null) {
                player.closeInventory();
                player.sendMessage(Component.text("[ANbtEditor] 準心 12 格內找不到方塊。", NamedTextColor.RED));
                return;
            }
            new BlockEditorGui(this, chatInput, target).open(player);
        });

        menu.setButton(16, GuiItems.button(
                Material.PLAYER_HEAD,
                "&d編輯自身資料",
                List.of("&7編輯自己的血量、等級、飽食度", "&7以及完整玩家 SNBT。", "", "&e▶ 點擊開啟")
        ), event -> {
            if (!NbtTargetHandler.hasPermission(player, TargetType.PLAYER_UUID)) {
                player.sendMessage(Component.text("[ANbtEditor] 權限不足 (需要 anbteditor.use.player)", NamedTextColor.RED));
                return;
            }
            new EntityPlayerGui(this, chatInput, player).open(player);
        });

        menu.setButton(22, GuiItems.button(
                Material.BARRIER,
                "&c關閉選單",
                List.of("&7提示：也可使用 &f/anbteditor help &7查看指令")
        ), event -> player.closeInventory());

        player.openInventory(menu.getInventory());
    }

    public static Entity rayTraceEntity(Player player) {
        RayTraceResult result = player.getWorld().rayTraceEntities(
                player.getEyeLocation(),
                player.getEyeLocation().getDirection(),
                12.0,
                entity -> !entity.getUniqueId().equals(player.getUniqueId())
        );
        return result != null ? result.getHitEntity() : null;
    }

    public static Block rayTraceBlock(Player player) {
        return player.getTargetBlockExact(12, FluidCollisionMode.NEVER);
    }
}
