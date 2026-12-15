package com.avery.anbteditor.paper.gui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 管理玩家透過聊天欄輸入數值、名稱、Lore 或 SNBT 的等待狀態。
 */
public final class ChatInputManager {

    private final Plugin plugin;
    private final Map<UUID, PendingInput> pendingInputs = new ConcurrentHashMap<>();

    public ChatInputManager(Plugin plugin) {
        this.plugin = plugin;
    }

    public void requestInput(Player player, String title, String hint, Consumer<String> onInput, Runnable onCancel) {
        pendingInputs.put(player.getUniqueId(), new PendingInput(onInput, onCancel));
        player.closeInventory();
        player.sendMessage(Component.empty());
        player.sendMessage(Component.text("▶ [ANbtEditor] ", NamedTextColor.GOLD)
                .append(Component.text(title, NamedTextColor.YELLOW)));
        if (hint != null && !hint.isEmpty()) {
            player.sendMessage(Component.text("  提示: " + hint, NamedTextColor.GRAY));
        }
        player.sendMessage(Component.text("  請直接在聊天欄輸入內容，或輸入 ", NamedTextColor.GRAY)
                .append(Component.text("cancel", NamedTextColor.RED))
                .append(Component.text(" 取消。", NamedTextColor.GRAY)));
    }

    public boolean hasPending(UUID playerId) {
        return pendingInputs.containsKey(playerId);
    }

    public boolean handleChat(Player player, String rawMessage) {
        PendingInput pending = pendingInputs.remove(player.getUniqueId());
        if (pending == null) {
            return false;
        }
        String trimmed = rawMessage.trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (trimmed.equalsIgnoreCase("cancel")) {
                player.sendMessage(Component.text("[ANbtEditor] 已取消輸入。", NamedTextColor.GRAY));
                if (pending.onCancel() != null) {
                    pending.onCancel().run();
                }
                return;
            }
            pending.onInput().accept(trimmed);
        });
        return true;
    }

    public void clear(UUID playerId) {
        pendingInputs.remove(playerId);
    }

    public void clearAll() {
        pendingInputs.clear();
    }

    private record PendingInput(Consumer<String> onInput, Runnable onCancel) {
    }
}
