package com.avery.anbteditor.paper.gui;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * 攔截編輯器選單點擊保護與玩家離線時清理聊天輸入狀態。
 */
public final class GuiListener implements Listener {

    private final ChatInputManager chatInput;

    public GuiListener(ChatInputManager chatInput) {
        this.chatInput = chatInput;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof EditorMenuHolder holder)) {
            return;
        }
        event.setCancelled(true);
        if (event.getRawSlot() < event.getInventory().getSize() && event.getWhoClicked() instanceof Player) {
            holder.handleClick(event);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof EditorMenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        chatInput.clear(event.getPlayer().getUniqueId());
    }
}
