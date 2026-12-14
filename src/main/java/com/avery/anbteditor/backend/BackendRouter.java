package com.avery.anbteditor.backend;

import java.util.Optional;

/**
 * 依目前連線環境與編輯目標自動路由至最適合的後端通道。
 */
public final class BackendRouter {

    private final CreativeInventoryBackend creativeBackend = new CreativeInventoryBackend();
    private final IntegratedServerBackend integratedBackend = new IntegratedServerBackend();
    private final PaperBridgeBackend paperBackend = new PaperBridgeBackend();

    public record RouteResult(EditorBackend backend, String reason) {
    }

    public Optional<RouteResult> resolve(EditorTarget target) {
        if (integratedBackend.supports(target)) {
            return Optional.of(new RouteResult(integratedBackend, "單人整合伺服器"));
        }
        if (paperBackend.supports(target)) {
            return Optional.of(new RouteResult(paperBackend, "Paper 外掛橋接通道"));
        }
        if (creativeBackend.supports(target)) {
            return Optional.of(new RouteResult(creativeBackend, "純客戶端創造模式"));
        }
        return Optional.empty();
    }

    public String explainUnavailable(EditorTarget target) {
        if (target instanceof EditorTarget.ItemSlotTarget) {
            return "伺服器未安裝配套 Paper 外掛，僅可使用創造模式物品編輯（請先切換至創造模式）。";
        }
        return "伺服器未安裝配套 Paper 外掛，無法編輯實體、方塊實體或玩家資料（僅可使用創造模式物品編輯）。";
    }
}
