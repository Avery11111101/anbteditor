package com.avery.anbteditor.paper.gui;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * 管理玩家透過聊天欄輸入數值、名稱、Lore 或 SNBT 的等待狀態與防外洩攔截。
 */
public final class ChatInputManager {

    private static final long INPUT_TIMEOUT_TICKS = 20L * 60;

    private final Plugin plugin;
    private final Map<UUID, ChatSession> pendingInputs = new ConcurrentHashMap<>();

    public ChatInputManager(Plugin plugin) {
        this.plugin = plugin;
    }

    public void requestInput(Player player, String title, String hint, Consumer<String> onInput, Runnable onCancel) {
        UUID playerId = player.getUniqueId();
        ChatSession session = new ChatSession(playerId, onInput, onCancel);
        ChatSession previous = pendingInputs.put(playerId, session);
        if (previous != null) {
            previous.cancelSession();
        }
        session.start();

        player.closeInventory();
        player.sendMessage(Component.empty());
        player.sendMessage(Component.text("▶ [ANbtEditor] ", NamedTextColor.GOLD)
                .append(Component.text(title, NamedTextColor.YELLOW)));
        if (hint != null && !hint.isEmpty()) {
            player.sendMessage(Component.text("  提示: " + hint, NamedTextColor.GRAY));
        }
        player.sendMessage(Component.text("  請於 60 秒內直接在聊天欄輸入內容，或輸入 ", NamedTextColor.GRAY)
                .append(Component.text("cancel", NamedTextColor.RED))
                .append(Component.text(" 取消。", NamedTextColor.GRAY)));
    }

    public boolean hasPending(UUID playerId) {
        return pendingInputs.containsKey(playerId);
    }

    public void clear(UUID playerId) {
        ChatSession session = pendingInputs.remove(playerId);
        if (session != null) {
            session.cancelSession();
        }
    }

    public void clearAll() {
        for (UUID playerId : pendingInputs.keySet()) {
            clear(playerId);
        }
    }

    /**
     * 單次玩家聊天輸入的專屬監聽會話，確保雙事件與雙優先級完整攔截並延遲註銷。
     */
    private final class ChatSession implements Listener {

        private final UUID playerId;
        private final Consumer<String> onInput;
        private final Runnable onCancel;
        private final AtomicBoolean handled = new AtomicBoolean(false);
        private volatile boolean active = true;
        private BukkitTask timeoutTask;

        private ChatSession(UUID playerId, Consumer<String> onInput, Runnable onCancel) {
            this.playerId = playerId;
            this.onInput = onInput;
            this.onCancel = onCancel;
        }

        private void start() {
            this.timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, this::onTimeout, INPUT_TIMEOUT_TICKS);
            Bukkit.getPluginManager().registerEvents(this, plugin);
        }

        @EventHandler(priority = EventPriority.LOWEST)
        public void onAsyncChatLowest(AsyncChatEvent event) {
            if (!active || !event.getPlayer().getUniqueId().equals(playerId)) {
                return;
            }
            event.setCancelled(true);
            event.viewers().clear();
            String plain = PlainTextComponentSerializer.plainText().serialize(event.message());
            completeWithInput(plain);
        }

        @EventHandler(priority = EventPriority.HIGHEST)
        public void onAsyncChatHighest(AsyncChatEvent event) {
            if (!active || !event.getPlayer().getUniqueId().equals(playerId)) {
                return;
            }
            event.setCancelled(true);
            event.viewers().clear();
        }

        @SuppressWarnings("deprecation")
        @EventHandler(priority = EventPriority.LOWEST)
        public void onLegacyAsyncChatLowest(AsyncPlayerChatEvent event) {
            if (!active || !event.getPlayer().getUniqueId().equals(playerId)) {
                return;
            }
            event.setCancelled(true);
            event.getRecipients().clear();
            completeWithInput(event.getMessage());
        }

        @SuppressWarnings("deprecation")
        @EventHandler(priority = EventPriority.HIGHEST)
        public void onLegacyAsyncChatHighest(AsyncPlayerChatEvent event) {
            if (!active || !event.getPlayer().getUniqueId().equals(playerId)) {
                return;
            }
            event.setCancelled(true);
            event.getRecipients().clear();
        }

        private void completeWithInput(String rawMessage) {
            if (!handled.compareAndSet(false, true)) {
                return;
            }
            String trimmed = rawMessage == null ? "" : rawMessage.trim();
            // 不可於非同步聊天事件內直接註銷監聽器，統一排程至主執行緒下一 tick 清理並執行回呼
            Bukkit.getScheduler().runTask(plugin, () -> {
                active = false;
                cancelTimeout();
                HandlerList.unregisterAll(this);
                pendingInputs.remove(playerId, this);
                Player online = Bukkit.getPlayer(playerId);
                if (online == null || !online.isOnline()) {
                    return;
                }
                if (trimmed.equalsIgnoreCase("cancel")) {
                    online.sendMessage(Component.text("[ANbtEditor] 已取消輸入。", NamedTextColor.GRAY));
                    if (onCancel != null) {
                        onCancel.run();
                    }
                    return;
                }
                onInput.accept(trimmed);
            });
        }

        private void onTimeout() {
            if (!handled.compareAndSet(false, true)) {
                return;
            }
            active = false;
            timeoutTask = null;
            HandlerList.unregisterAll(this);
            pendingInputs.remove(playerId, this);
            Player online = Bukkit.getPlayer(playerId);
            if (online != null && online.isOnline()) {
                online.sendMessage(Component.text("[ANbtEditor] 聊天輸入已逾時（60 秒），自動取消。", NamedTextColor.GRAY));
            }
        }

        private void cancelSession() {
            handled.set(true);
            active = false;
            cancelTimeout();
            HandlerList.unregisterAll(this);
        }

        private void cancelTimeout() {
            if (timeoutTask != null) {
                timeoutTask.cancel();
                timeoutTask = null;
            }
        }
    }
}
