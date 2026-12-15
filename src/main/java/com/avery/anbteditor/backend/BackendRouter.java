package com.avery.anbteditor.backend;

import com.avery.anbteditor.client.PaperClientNetwork;
import com.avery.anbteditor.protocol.AnbtProtocol;
import com.avery.anbteditor.protocol.payload.HandshakePayload;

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
        HandshakePayload handshake = PaperClientNetwork.getHandshake();
        if (handshake == null) {
            if (target instanceof EditorTarget.ItemSlotTarget) {
                return "伺服器未安裝配套 Paper 外掛（或尚未完成頻道握手），僅可使用創造模式物品編輯。";
            }
            return "伺服器未安裝配套 Paper 外掛（或尚未完成頻道握手），無法編輯實體、方塊實體或玩家資料（僅可使用創造模式物品編輯）。";
        }
        if (handshake.protocolVersion() != AnbtProtocol.PROTOCOL_VERSION) {
            return "伺服器 Paper 外掛協定版本不相容（伺服器：" + handshake.protocolVersion()
                    + "，客戶端：" + AnbtProtocol.PROTOCOL_VERSION + "）。";
        }
        return "已連線至 Paper 外掛（v" + handshake.pluginVersion()
                + "），但你沒有編輯此目標的權限（需 OP 或 anbteditor.use.*，取得權限後請重新連線）。";
    }
}
