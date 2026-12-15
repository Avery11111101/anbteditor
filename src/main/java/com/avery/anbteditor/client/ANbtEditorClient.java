package com.avery.anbteditor.client;

import com.avery.anbteditor.ANbtEditorMod;
import com.avery.anbteditor.backend.BackendRouter;
import com.avery.anbteditor.backend.EditorBackend;
import com.avery.anbteditor.backend.EditorTarget;
import com.avery.anbteditor.client.ui.NbtEditorScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Optional;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;

/**
 * 客戶端入口：註冊快捷鍵、網路監聽與目標自動偵測路由。
 */
public class ANbtEditorClient implements ClientModInitializer {

    private static final KeyMapping.Category KEY_CATEGORY = KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath(ANbtEditorMod.MOD_ID, "main")
    );

    private static final BackendRouter ROUTER = new BackendRouter();
    private static KeyMapping openEditorKey;

    @Override
    public void onInitializeClient() {
        PaperClientNetwork.register();

        openEditorKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.anbteditor.open",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_N,
                KEY_CATEGORY
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openEditorKey.consumeClick()) {
                handleOpenShortcut(client);
            }
        });
    }

    private static void handleOpenShortcut(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            return;
        }
        EditorTarget target = detectTarget(mc);
        if (target == null) {
            mc.player.sendOverlayMessage(Component.literal("§e[ANbtEditor] §f請手持物品或將準心對準實體／方塊實體（潛行空手可編輯自身）。"));
            return;
        }

        Optional<BackendRouter.RouteResult> resolved = ROUTER.resolve(target);
        if (resolved.isEmpty()) {
            mc.player.sendSystemMessage(Component.literal("§c[ANbtEditor] §f" + ROUTER.explainUnavailable(target)));
            return;
        }

        EditorBackend backend = resolved.get().backend();
        backend.load(target).whenComplete((session, err) -> mc.execute(() -> {
            if (err != null) {
                Throwable cause = (err instanceof CompletionException && err.getCause() != null)
                        ? err.getCause()
                        : err;
                String msg = cause instanceof TimeoutException
                        ? "等待伺服器回應逾時（10 秒），請確認伺服器已安裝最新版 ANbtEditor 外掛並檢查伺服器 Console 日誌"
                        : (cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName());
                mc.player.sendSystemMessage(Component.literal("§c[ANbtEditor] 讀取失敗: " + msg));
                return;
            }
            mc.setScreenAndShow(new NbtEditorScreen(backend, session));
        }));
    }

    private static EditorTarget detectTarget(Minecraft mc) {
        HitResult hit = mc.hitResult;
        if (hit instanceof EntityHitResult entityHit) {
            Entity entity = entityHit.getEntity();
            return new EditorTarget.EntityTarget(
                    entity.getUUID(),
                    entity.getId(),
                    entity.getName().getString()
            );
        }
        if (hit instanceof BlockHitResult blockHit) {
            BlockPos pos = blockHit.getBlockPos();
            BlockEntity be = mc.level.getBlockEntity(pos);
            if (be != null) {
                String blockName = mc.level.getBlockState(pos).getBlock().getName().getString();
                return new EditorTarget.BlockEntityTarget(pos, mc.level.dimension(), blockName);
            }
        }
        ItemStack mainHand = mc.player.getInventory().getSelectedItem();
        if (!mainHand.isEmpty()) {
            return new EditorTarget.ItemSlotTarget(mc.player.getInventory().getSelectedSlot(), mainHand);
        }
        if (mc.player.isShiftKeyDown()) {
            return new EditorTarget.PlayerTarget(mc.player.getUUID(), mc.player.getName().getString());
        }
        return null;
    }
}
