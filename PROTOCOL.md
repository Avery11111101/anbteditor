# ANbtEditor Paper 橋接通訊協定規格（`anbteditor`）

本文件定義 Fabric 客戶端模組 `anbteditor` 與未來 Paper 伺服器外掛之間的標準 Plugin Messaging 通訊協定（協定版本：`1`）。

---

## 1. Channel ID 與傳輸原則

所有封包皆使用 Minecraft Play 階段 `CustomPacketPayload`（Paper 端對應 `PluginMessageListener` / `Messenger`）：

| Channel ID | 方向 | 用途說明 |
| :--- | :--- | :--- |
| `anbteditor:handshake` | S2C | 伺服器在玩家登入（`PlayerJoinEvent`）後通知外掛版本與允許的編輯權限 |
| `anbteditor:request_data` | C2S | 客戶端向伺服器請求目標的完整 NBT 資料 |
| `anbteditor:apply_header` | C2S | 客戶端宣告即將傳送修改後的 NBT 分塊資料 |
| `anbteditor:data_chunk` | 雙向 (C2S / S2C) | 傳輸 GZIP 壓縮後的二進位 NBT 分塊（單塊上限 `24,576` bytes） |
| `anbteditor:apply_result` | S2C | 伺服器回應寫回驗證結果與狀態訊息 |

> [!NOTE]
> 所有整數長度與列舉皆使用 Minecraft 標準 `VarInt`（7-bit 變長整數），字串使用 `VarInt` 長度前綴的 UTF-8，UUID 使用 16 bytes（MSB `long` + LSB `long`），`BlockPos` 使用 Minecraft 標準 64-bit 打包座標（`asLong()`）。

---

## 2. 共用欄位編碼定義

### 2.1 `TargetType`（`VarInt`）
| 值 | 名稱 | 說明 |
| :--- | :--- | :--- |
| `0` | `INVENTORY_SLOT` | 玩家背包槽位（`0..40`） |
| `1` | `ENTITY_UUID` | 世界中的實體 UUID |
| `2` | `BLOCK_POS` | 方塊實體座標（`BlockPos`） |
| `3` | `PLAYER_UUID` | 玩家資料 UUID |

### 2.2 `TargetLocator`（依 `TargetType` 決定欄位）
- `INVENTORY_SLOT (0)`：`VarInt slotIndex`
- `ENTITY_UUID (1)`：`UUID entityUuid`（2 × `long`）
- `BLOCK_POS (2)`：`BlockPos`（1 × `long`，`((x & 0x3FFFFFF) << 38) | ((z & 0x3FFFFFF) << 12) | (y & 0xFFF)`）
- `PLAYER_UUID (3)`：`UUID playerUuid`（2 × `long`）

### 2.3 `capabilityMask`（`VarInt` 位元遮罩）
- `1 << 0` (`1`)：`CAP_ITEM`
- `1 << 1` (`2`)：`CAP_ENTITY`
- `1 << 2` (`4`)：`CAP_BLOCK_ENTITY`
- `1 << 3` (`8`)：`CAP_PLAYER`

---

## 3. 各封包 ByteBuf 結構

### 3.1 `anbteditor:handshake`（S2C）
1. `protocolVersion` (`VarInt`) — 目前為 `1`
2. `pluginVersion` (`String`, max 64) — 例如 `"1.0.0"`
3. `capabilityMask` (`VarInt`) — 伺服器依玩家權限計算的可用目標遮罩

### 3.2 `anbteditor:request_data`（C2S）
1. `requestId` (`UUID`) — 本次請求識別碼，伺服器回傳 `data_chunk` 時必須使用相同的 `transferId`
2. `targetType` (`VarInt`)
3. `locator` (`TargetLocator`)

### 3.3 `anbteditor:apply_header`（C2S）
1. `transferId` (`UUID`) — 本次寫回傳輸識別碼
2. `targetType` (`VarInt`)
3. `locator` (`TargetLocator`)
4. `totalChunks` (`VarInt`)
5. `totalCompressedBytes` (`VarInt`)

### 3.4 `anbteditor:data_chunk`（C2S & S2C）
1. `transferId` (`UUID`) — 對應 `requestId`（S2C）或 `apply_header.transferId`（C2S）
2. `chunkIndex` (`VarInt`) — 由 `0` 開始的分塊索引
3. `totalChunks` (`VarInt`) — 總分塊數
4. `data` (`VarInt` 長度 + `byte[]`, max `25,600`) — GZIP 壓縮後的二進位 NBT 切片

> **重組與解壓**：接收端收齊 `0 .. totalChunks - 1` 後依序串接，再使用 GZIP 解壓並以標準 NBT `CompoundTag` 讀取（上限建議設為 16 MB 以防 Zip Bomb）。

### 3.5 `anbteditor:apply_result`（S2C）
1. `transferId` (`UUID`) — 對應 `apply_header.transferId`
2. `status` (`VarInt`)：
   - `0`：`OK`
   - `1`：`PERMISSION_DENIED`
   - `2`：`INVALID_FORMAT`
   - `3`：`TARGET_NOT_FOUND`
   - `4`：`INTERNAL_ERROR`
3. `message` (`String`, max 512) — 顯示於編輯器底部狀態列的訊息

---

## 4. Paper 端實作流程建議
1. 在 `onEnable()` 註冊 Incoming：`anbteditor:request_data`、`anbteditor:apply_header`、`anbteditor:data_chunk`；Outgoing：`anbteditor:handshake`、`anbteditor:data_chunk`、`anbteditor:apply_result`。
2. 玩家加入時檢查權限（如 `anbteditor.use.*`）並發送 `anbteditor:handshake`。
3. 收到 `request_data` 時於主執行緒讀取目標 NBT，GZIP 壓縮後切塊發送 `data_chunk`。
4. 收到 `apply_header` + 對應所有 `data_chunk` 後，解壓並驗證權限與 NBT 格式，套用至目標後回傳 `apply_result`。
