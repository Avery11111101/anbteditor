package com.avery.anbteditor.backend;

import com.avery.anbteditor.core.ComponentCodecBridge;
import com.mojang.serialization.DataResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * 單人世界整合伺服器後端：安全排程至 Server Thread 讀寫 Entity、BlockEntity、Player 與 ItemStack。
 */
public final class IntegratedServerBackend implements EditorBackend {

    private static final List<String> PLAYER_WARNINGS = List.of(
            "注意：直接修改玩家 Pos、Dimension、Health、UUID 或 Inventory 等即時狀態欄位可能會立即傳送或覆寫當前狀態。"
    );

    @Override
    public String id() {
        return "IntegratedServer";
    }

    @Override
    public boolean supports(EditorTarget target) {
        return Minecraft.getInstance().getSingleplayerServer() != null;
    }

    @Override
    public CompletableFuture<EditorSessionData> load(EditorTarget target) {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) {
            return CompletableFuture.failedFuture(new IllegalStateException("目前不在單人整合伺服器中"));
        }
        CompletableFuture<EditorSessionData> future = new CompletableFuture<>();
        server.execute(() -> {
            try {
                future.complete(readOnServerThread(server, target));
            } catch (Exception e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    @Override
    public CompletableFuture<ApplyOutcome> applyNbt(EditorTarget target, CompoundTag updatedNbt) {
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) {
            return CompletableFuture.completedFuture(ApplyOutcome.fail("目前不在單人整合伺服器中"));
        }
        CompletableFuture<ApplyOutcome> future = new CompletableFuture<>();
        server.execute(() -> {
            try {
                future.complete(writeNbtOnServerThread(server, target, updatedNbt));
            } catch (Exception e) {
                future.complete(ApplyOutcome.fail("寫入失敗: " + e.getMessage()));
            }
        });
        return future;
    }

    @Override
    public CompletableFuture<ApplyOutcome> applyItemStack(EditorTarget target, ItemStack updatedStack) {
        if (!(target instanceof EditorTarget.ItemSlotTarget itemTarget)) {
            return CompletableFuture.completedFuture(ApplyOutcome.fail("目標不是物品槽位"));
        }
        IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
        ServerPlayer localPlayer = getLocalServerPlayer(server);
        if (server == null || localPlayer == null) {
            return CompletableFuture.completedFuture(ApplyOutcome.fail("找不到單人伺服器玩家"));
        }
        CompletableFuture<ApplyOutcome> future = new CompletableFuture<>();
        ItemStack copy = updatedStack.copy();
        server.execute(() -> {
            localPlayer.getInventory().setItem(itemTarget.inventorySlot(), copy);
            localPlayer.inventoryMenu.broadcastChanges();
            future.complete(ApplyOutcome.ok("已由單人伺服器寫回物品"));
        });
        return future;
    }

    private EditorSessionData readOnServerThread(IntegratedServer server, EditorTarget target) {
        return switch (target) {
            case EditorTarget.ItemSlotTarget itemTarget -> {
                ServerPlayer player = requireLocalPlayer(server);
                ItemStack stack = player.getInventory().getItem(itemTarget.inventorySlot()).copy();
                CompoundTag tag = ComponentCodecBridge.encodeItemStack(stack, server.registryAccess())
                        .orElseGet(CompoundTag::new);
                yield new EditorSessionData(target, tag, Optional.of(stack), id(), List.of());
            }
            case EditorTarget.EntityTarget entityTarget -> {
                Entity entity = findEntity(server, entityTarget);
                if (entity == null) {
                    throw new IllegalStateException("找不到目標實體: " + entityTarget.entityUuid());
                }
                TagValueOutput out = TagValueOutput.createWithContext(
                        ProblemReporter.DISCARDING,
                        entity.level().registryAccess()
                );
                entity.saveWithoutId(out);
                List<String> warnings = entity instanceof ServerPlayer ? PLAYER_WARNINGS : List.of();
                yield new EditorSessionData(target, out.buildResult(), Optional.empty(), id(), warnings);
            }
            case EditorTarget.BlockEntityTarget blockTarget -> {
                ServerLevel level = server.getLevel(blockTarget.dimension());
                if (level == null) {
                    throw new IllegalStateException("找不到維度: " + blockTarget.dimension());
                }
                BlockEntity be = level.getBlockEntity(blockTarget.pos());
                if (be == null) {
                    throw new IllegalStateException("目標位置沒有方塊實體: " + blockTarget.pos());
                }
                CompoundTag tag = be.saveWithFullMetadata(level.registryAccess());
                yield new EditorSessionData(target, tag, Optional.empty(), id(), List.of());
            }
            case EditorTarget.PlayerTarget playerTarget -> {
                ServerPlayer player = server.getPlayerList().getPlayer(playerTarget.playerUuid());
                if (player == null) {
                    throw new IllegalStateException("找不到玩家: " + playerTarget.playerName());
                }
                TagValueOutput out = TagValueOutput.createWithContext(
                        ProblemReporter.DISCARDING,
                        player.level().registryAccess()
                );
                player.saveWithoutId(out);
                yield new EditorSessionData(target, out.buildResult(), Optional.empty(), id(), PLAYER_WARNINGS);
            }
        };
    }

    private ApplyOutcome writeNbtOnServerThread(IntegratedServer server, EditorTarget target, CompoundTag nbt) {
        return switch (target) {
            case EditorTarget.ItemSlotTarget itemTarget -> {
                ServerPlayer player = requireLocalPlayer(server);
                DataResult<ItemStack> decoded = ComponentCodecBridge.decodeItemStack(nbt, server.registryAccess());
                if (decoded.isError()) {
                    yield ApplyOutcome.fail(decoded.error().map(DataResult.Error::message).orElse("物品格式錯誤"));
                }
                player.getInventory().setItem(itemTarget.inventorySlot(), decoded.getOrThrow());
                player.inventoryMenu.broadcastChanges();
                yield ApplyOutcome.ok("已透過單人伺服器寫回物品");
            }
            case EditorTarget.EntityTarget entityTarget -> {
                Entity entity = findEntity(server, entityTarget);
                if (entity == null) {
                    yield ApplyOutcome.fail("找不到目標實體");
                }
                ValueInput input = TagValueInput.create(
                        ProblemReporter.DISCARDING,
                        entity.level().registryAccess(),
                        nbt
                );
                entity.load(input);
                yield ApplyOutcome.ok("已寫回實體 NBT");
            }
            case EditorTarget.BlockEntityTarget blockTarget -> {
                ServerLevel level = server.getLevel(blockTarget.dimension());
                if (level == null) {
                    yield ApplyOutcome.fail("找不到目標維度");
                }
                BlockEntity be = level.getBlockEntity(blockTarget.pos());
                if (be == null) {
                    yield ApplyOutcome.fail("目標位置已無方塊實體");
                }
                ValueInput input = TagValueInput.create(
                        ProblemReporter.DISCARDING,
                        level.registryAccess(),
                        nbt
                );
                be.loadWithComponents(input);
                be.setChanged();
                BlockState state = level.getBlockState(blockTarget.pos());
                level.sendBlockUpdated(blockTarget.pos(), state, state, Block.UPDATE_ALL);
                yield ApplyOutcome.ok("已寫回方塊實體並同步至客戶端");
            }
            case EditorTarget.PlayerTarget playerTarget -> {
                ServerPlayer player = server.getPlayerList().getPlayer(playerTarget.playerUuid());
                if (player == null) {
                    yield ApplyOutcome.fail("找不到目標玩家");
                }
                ValueInput input = TagValueInput.create(
                        ProblemReporter.DISCARDING,
                        player.level().registryAccess(),
                        nbt
                );
                player.load(input);
                player.inventoryMenu.broadcastChanges();
                player.onUpdateAbilities();
                yield ApplyOutcome.ok("已安全寫回玩家 NBT");
            }
        };
    }

    private static Entity findEntity(IntegratedServer server, EditorTarget.EntityTarget target) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity found = level.getEntity(target.entityUuid());
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static ServerPlayer getLocalServerPlayer(IntegratedServer server) {
        if (server == null || Minecraft.getInstance().player == null) {
            return null;
        }
        return server.getPlayerList().getPlayer(Minecraft.getInstance().player.getUUID());
    }

    private static ServerPlayer requireLocalPlayer(IntegratedServer server) {
        ServerPlayer player = getLocalServerPlayer(server);
        if (player == null) {
            throw new IllegalStateException("找不到本地伺服器玩家實例");
        }
        return player;
    }
}
