# ANbtEditor

支援 **Minecraft Java Edition 26.3 / 26.4** 的 Fabric 模組，提供遊戲內即時 **NBT 與 Data Component** 雙模式編輯器，採「前端 UI 固定、後端讀寫通道可抽換」的模組化架構。

## 功能特色
- **動態註冊表探勘**：執行期直接讀取 `DATA_COMPONENT_TYPE`、`ITEM`、`ENTITY_TYPE`、`BLOCK_ENTITY_TYPE` 註冊表，自動支援原版與其他模組的物品組件，並透過 `Codec` 進行序列化與格式驗證。
- **雙檢視模式**：
  - **組件檢視（Component View）**：支援搜尋過濾、動態補全新增/移除 Data Component、快速編輯 `minecraft:custom_data`。
  - **樹狀檢視（Tree View）**：支援全部 12 種 NBT 型別編輯、展開/收合、單節點與整顆樹 SNBT 複製／貼上。
- **三層後端自動路由**：
  1. `IntegratedServerBackend`：單人世界直接安全排程至整合伺服器執行緒讀寫物品、實體、方塊實體與玩家資料。
  2. `CreativeInventoryBackend`：無伺服器外掛時，於創造模式透過標準創造模式槽位封包寫回物品（相容原版與一般多人伺服器）。
  3. `PaperBridgeBackend`：透過 `anbteditor:*` Plugin Messaging 協定對接未來 Paper 外掛（詳細格式見 [PROTOCOL.md](PROTOCOL.md)）。

## 使用方式
1. 安裝 Fabric Loader (`>=0.20.1`) 與 Fabric API。
2. 進入遊戲後，將準心對準實體或方塊實體（如箱子、熔爐），或手持欲編輯的物品，按下預設快捷鍵 **`N`**（潛行空手可編輯玩家自身資料）。
3. 編輯完成後點擊 **「儲存並套用」** 即可即時寫回。

## 建置方式
```bash
./gradlew :26.3:build :26.4:build
```

## 更新日誌
### v1.0.0
- 初始化 Stonecutter 多版本架構（Minecraft `26.3`、`26.4`）。
- 完成動態註冊表探勘、Tree View / Component View 純原版 UI、三種後端通道與 `PROTOCOL.md` 協定規格。
