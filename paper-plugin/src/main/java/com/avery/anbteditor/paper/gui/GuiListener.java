package com.avery.anbteditor.paper.gui;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * 攔截編輯器選單點擊保護與聊天欄輸入回呼。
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

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAsyncChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!chatInput.hasPending(player.getUniqueId())) {
            return;
        }
        event.setCancelled(true);
        String plain = PlainTextComponentSerializer.plainText().serialize(event.message());
        chatInput.handleChat(player, plain);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        chatInput.clear(event.getPlayer().getUniqueId());
    }
}
