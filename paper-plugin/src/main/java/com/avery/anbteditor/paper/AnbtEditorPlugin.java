package com.avery.anbteditor.paper;

import com.avery.anbteditor.paper.command.AnbtEditorCommand;
import com.avery.anbteditor.paper.gui.ChatInputManager;
import com.avery.anbteditor.paper.gui.GuiListener;
import com.avery.anbteditor.paper.gui.MainMenuGui;
import com.avery.anbteditor.paper.nbt.NbtTargetHandler;
import com.avery.anbteditor.paper.nbt.NbtTargetHandler.TargetException;
import com.avery.anbteditor.paper.nbt.NbtTargetHandler.TargetLocator;
import com.avery.anbteditor.paper.protocol.AnbtProtocol;
import com.avery.anbteditor.paper.protocol.AnbtProtocol.TargetType;
import com.avery.anbteditor.paper.protocol.ByteBufIO;
import com.avery.anbteditor.paper.protocol.NbtChunker;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ANbtEditor Paper 橋接外掛主類。
 */
public final class AnbtEditorPlugin extends JavaPlugin implements PluginMessageListener, Listener {

    private final Map<UUID, Map<UUID, PendingTransfer>> pendingTransfers = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> lastSentCapabilityMask = new ConcurrentHashMap<>();
    private ChatInputManager chatInputManager;
    private BukkitTask capabilitySyncTask;

    @Override
    public void onEnable() {
        var messenger = getServer().getMessenger();
        messenger.registerIncomingPluginChannel(this, AnbtProtocol.CHANNEL_REQUEST_DATA, this);
        messenger.registerIncomingPluginChannel(this, AnbtProtocol.CHANNEL_APPLY_HEADER, this);
        messenger.registerIncomingPluginChannel(this, AnbtProtocol.CHANNEL_DATA_CHUNK, this);

        messenger.registerOutgoingPluginChannel(this, AnbtProtocol.CHANNEL_HANDSHAKE);
        messenger.registerOutgoingPluginChannel(this, AnbtProtocol.CHANNEL_DATA_CHUNK);
        messenger.registerOutgoingPluginChannel(this, AnbtProtocol.CHANNEL_APPLY_RESULT);

        this.chatInputManager = new ChatInputManager(this);
        MainMenuGui mainMenuGui = new MainMenuGui(chatInputManager);

        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(new GuiListener(chatInputManager), this);

        var cmd = getCommand("anbteditor");
        if (cmd != null) {
            AnbtEditorCommand executor = new AnbtEditorCommand(chatInputManager, mainMenuGui);
            cmd.setExecutor(executor);
            cmd.setTabCompleter(executor);
        }

        getLogger().info("ANbtEditor Paper 橋接外掛已啟用 (協定版本: " + AnbtProtocol.PROTOCOL_VERSION + ")");
        this.capabilitySyncTask = Bukkit.getScheduler().runTaskTimer(this, this::syncOnlinePlayerCapabilities, 40L, 40L);
    }

    @Override
    public void onDisable() {
        if (capabilitySyncTask != null) {
            capabilitySyncTask.cancel();
            capabilitySyncTask = null;
        }
        pendingTransfers.clear();
        lastSentCapabilityMask.clear();
        if (chatInputManager != null) {
            chatInputManager.clearAll();
        }
        getServer().getMessenger().unregisterIncomingPluginChannel(this);
        getServer().getMessenger().unregisterOutgoingPluginChannel(this);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // 延遲 20 ticks 補發一次 Handshake，確保權限系統載入完畢且客戶端已完成頻道註冊
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (player.isOnline() && player.getListeningPluginChannels().contains(AnbtProtocol.CHANNEL_HANDSHAKE)) {
                sendHandshake(player, NbtTargetHandler.computeCapabilityMask(player));
            }
        }, 20L);
    }

    @EventHandler
    public void onPlayerRegisterChannel(PlayerRegisterChannelEvent event) {
        if (!AnbtProtocol.CHANNEL_HANDSHAKE.equals(event.getChannel())) {
            return;
        }
        Player player = event.getPlayer();
        // 客戶端註冊 anbteditor:handshake 後立即發送，避免 Paper 因尚未註冊而靜默丟棄封包
        sendHandshake(player, NbtTargetHandler.computeCapabilityMask(player));
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        pendingTransfers.remove(uuid);
        lastSentCapabilityMask.remove(uuid);
    }

    @Override
    public void onPluginMessageReceived(@NotNull String channel, @NotNull Player player, byte @NotNull [] message) {
        try {
            switch (channel) {
                case AnbtProtocol.CHANNEL_REQUEST_DATA -> handleRequestData(player, message);
                case AnbtProtocol.CHANNEL_APPLY_HEADER -> handleApplyHeader(player, message);
                case AnbtProtocol.CHANNEL_DATA_CHUNK -> handleDataChunk(player, message);
                default -> {
                }
            }
        } catch (Exception e) {
            getLogger().warning("處理來自 " + player.getName() + " 的封包 (" + channel + ") 時發生錯誤: " + e.getMessage());
        }
    }

    private void handleRequestData(Player player, byte[] message) throws IOException {
        DataInputStream in = ByteBufIO.newInput(message);
        UUID requestId = ByteBufIO.readUuid(in);
        TargetType type = TargetType.fromId(ByteBufIO.readVarInt(in));
        TargetLocator locator = NbtTargetHandler.readLocator(in, type);

        try {
            byte[] rawNbt = NbtTargetHandler.readRawNbt(player, locator);
            byte[] compressed = NbtChunker.gzipCompress(rawNbt);
            List<byte[]> chunks = NbtChunker.split(compressed);
            int totalChunks = chunks.size();
            for (int i = 0; i < totalChunks; i++) {
                byte[] chunkData = chunks.get(i);
                int index = i;
                byte[] packet = ByteBufIO.buildPacket(out -> {
                    ByteBufIO.writeUuid(out, requestId);
                    ByteBufIO.writeVarInt(out, index);
                    ByteBufIO.writeVarInt(out, totalChunks);
                    ByteBufIO.writeByteArray(out, chunkData);
                });
                player.sendPluginMessage(this, AnbtProtocol.CHANNEL_DATA_CHUNK, packet);
            }
        } catch (TargetException te) {
            sendApplyResult(player, requestId, te.status, te.getMessage());
        } catch (Exception e) {
            getLogger().log(java.util.logging.Level.WARNING, "讀取目標 NBT 失敗 (" + player.getName() + ")", e);
            sendApplyResult(player, requestId, AnbtProtocol.STATUS_INTERNAL_ERROR, "讀取失敗: " + e.getMessage());
        }
    }

    private void handleApplyHeader(Player player, byte[] message) throws IOException {
        DataInputStream in = ByteBufIO.newInput(message);
        UUID transferId = ByteBufIO.readUuid(in);
        TargetType type = TargetType.fromId(ByteBufIO.readVarInt(in));
        TargetLocator locator = NbtTargetHandler.readLocator(in, type);
        int totalChunks = ByteBufIO.readVarInt(in);
        int totalCompressedBytes = ByteBufIO.readVarInt(in);

        if (totalChunks <= 0 || totalChunks > 1024 || totalCompressedBytes < 0 || totalCompressedBytes > NbtChunker.MAX_DECOMPRESSED_BYTES) {
            sendApplyResult(player, transferId, AnbtProtocol.STATUS_INVALID_FORMAT, "分塊數量或大小超出限制");
            return;
        }

        pendingTransfers
                .computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>())
                .put(transferId, new PendingTransfer(locator, totalChunks, totalCompressedBytes));
    }

    private void handleDataChunk(Player player, byte[] message) throws IOException {
        DataInputStream in = ByteBufIO.newInput(message);
        UUID transferId = ByteBufIO.readUuid(in);
        int chunkIndex = ByteBufIO.readVarInt(in);
        int totalChunks = ByteBufIO.readVarInt(in);
        byte[] data = ByteBufIO.readByteArray(in, NbtChunker.MAX_PACKET_CHUNK_BYTES);

        Map<UUID, PendingTransfer> playerTransfers = pendingTransfers.get(player.getUniqueId());
        if (playerTransfers == null) {
            return;
        }
        PendingTransfer transfer = playerTransfers.get(transferId);
        if (transfer == null || transfer.totalChunks != totalChunks || chunkIndex < 0 || chunkIndex >= totalChunks) {
            return;
        }

        transfer.chunks[chunkIndex] = data;
        if (!transfer.isComplete()) {
            return;
        }

        playerTransfers.remove(transferId);
        try {
            byte[] compressed = transfer.assemble();
            byte[] rawNbt = NbtChunker.gzipDecompress(compressed);
            String resultMsg = NbtTargetHandler.applyRawNbt(player, transfer.locator, rawNbt);
            sendApplyResult(player, transferId, AnbtProtocol.STATUS_OK, resultMsg);
        } catch (TargetException te) {
            sendApplyResult(player, transferId, te.status, te.getMessage());
        } catch (IOException ioe) {
            sendApplyResult(player, transferId, AnbtProtocol.STATUS_INVALID_FORMAT, "NBT 解壓失敗: " + ioe.getMessage());
        }
    }

    private void syncOnlinePlayerCapabilities() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || !player.getListeningPluginChannels().contains(AnbtProtocol.CHANNEL_HANDSHAKE)) {
                continue;
            }
            int currentMask = NbtTargetHandler.computeCapabilityMask(player);
            Integer previousMask = lastSentCapabilityMask.get(player.getUniqueId());
            if (previousMask == null || previousMask != currentMask) {
                sendHandshake(player, currentMask);
            }
        }
    }

    private void sendHandshake(Player player, int capabilityMask) {
        try {
            String version = getPluginMeta().getVersion();
            byte[] packet = ByteBufIO.buildPacket(out -> {
                ByteBufIO.writeVarInt(out, AnbtProtocol.PROTOCOL_VERSION);
                ByteBufIO.writeString(out, version, 64);
                ByteBufIO.writeVarInt(out, capabilityMask);
            });
            player.sendPluginMessage(this, AnbtProtocol.CHANNEL_HANDSHAKE, packet);
            lastSentCapabilityMask.put(player.getUniqueId(), capabilityMask);
        } catch (IOException e) {
            getLogger().warning("發送 Handshake 失敗: " + e.getMessage());
        }
    }

    private void sendApplyResult(Player player, UUID transferId, int status, String message) {
        try {
            byte[] packet = ByteBufIO.buildPacket(out -> {
                ByteBufIO.writeUuid(out, transferId);
                ByteBufIO.writeVarInt(out, status);
                ByteBufIO.writeString(out, message != null ? message : "", 512);
            });
            player.sendPluginMessage(this, AnbtProtocol.CHANNEL_APPLY_RESULT, packet);
        } catch (IOException e) {
            getLogger().warning("發送 ApplyResult 失敗: " + e.getMessage());
        }
    }

    private static final class PendingTransfer {
        final TargetLocator locator;
        final int totalChunks;
        final int expectedBytes;
        final byte[][] chunks;

        PendingTransfer(TargetLocator locator, int totalChunks, int expectedBytes) {
            this.locator = locator;
            this.totalChunks = totalChunks;
            this.expectedBytes = expectedBytes;
            this.chunks = new byte[totalChunks][];
        }

        boolean isComplete() {
            for (byte[] chunk : chunks) {
                if (chunk == null) {
                    return false;
                }
            }
            return true;
        }

        byte[] assemble() throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream(expectedBytes);
            for (byte[] chunk : chunks) {
                out.write(chunk);
            }
            return out.toByteArray();
        }
    }
}
