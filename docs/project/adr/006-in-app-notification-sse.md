# ADR-006：站內通知架構與即時推播選型（DB 持久化 ＋ `AFTER_COMMIT` SSE）

- **日期**：2026-12-22
- **狀態**：已採納
- **決策者**：架構師 / 團隊

---

## 一、背景（Context）
StaffHub 在 Phase 2 引入表單簽核流程（`Spec-010` 請假單申請與主管簽核）後，需要一套跨模組共用的站內通知基建，支援：
1. **即時提醒**：員工送出請假單時，在線主管無須重整頁面即可收到待審核通知。
2. **離線／登入補提醒**：主管當下未登入或未開啟網頁，下次登入時右下角仍需聚合提醒尚待處理的事項。
3. **審核後自動停止提醒**：單據已核准、駁回或撤回後（即使主管是直接從側邊欄進入簽核頁處理，或由同單位另一位主管搶先處理），不應再重複提醒「待審核」。
4. **架構相容性**：需零額外基礎設施負擔，並無縫整合既有 `Spring Boot 4.1.3` + `Spring Session JDBC`（Cookie 認證）+ `PostgreSQL` + `Vue 3`。

## 二、考慮過的方案（Options Considered）
- **方案 A：純 REST 輪詢（Polling）**
  - 優點：實作最簡單、無長連線管理成本。
  - 缺點：即時性差、持續產生無效請求，不符合即時彈窗體驗。
- **方案 B：WebSocket（`spring-boot-starter-websocket` + STOMP）**
  - 優點：全雙工雙向通訊，適合聊天室或多人協作編輯。
  - 缺點：站內通知為單向「後端 → 前端」推播，屬於殺雞用牛刀；需額外引入依賴並自行處理 Handshake 認證、CSRF／CORS、心跳與重連邏輯。
- **方案 C：DB 強一致持久化 ＋ `AFTER_COMMIT` SSE（Server-Sent Events）即時推播**（採納）
  - 優點：
    - 基於標準 HTTP（`text/event-stream`），瀏覽器原生 `EventSource` 自動攜帶 `Spring Session` Cookie，免額外認證與依賴。
    - 原生支援斷線自動重連；Spring MVC 內建 `SseEmitter`，前端可直接使用既有 `@vueuse/core` 的 `useEventSource`。
    - 以 PostgreSQL `notifications` 表作為唯一事實來源（Single Source of Truth），SSE 僅負責「即時送達」，離線者下次登入仍可完整看到通知。
  - 缺點：記憶體內 `SseEmitter` 僅適用單機部署，多實例水平擴展時需替換推播轉發層。
- **方案 D：導入 Redis / MQ（RabbitMQ、Kafka）**
  - 優點：原生支援分散式廣播。
  - 缺點：現階段單體架構過度設計，額外增加容器與維運成本。

## 三、最終決定（Decision）
採納 **方案 C**，並確立以下跨模組設計原則：

1. **DB 持久化為唯一事實來源（`Propagation.REQUIRED`）**：
   - `NotificationService.send(...)` 與業務異動（如送審、核准、駁回、撤回）於**同一個資料庫交易內**寫入 `notifications` 表，確保不會出現「單據成功但通知遺失」。
2. **交易提交後才推播（`AFTER_COMMIT`）**：
   - 推播事件透過 `ApplicationEventPublisher` 發佈，並由 `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` 接手推送，嚴禁在 DB 交易內執行網路 I/O（避免佔用連線池或因 rollback 誤推假通知）。
3. **單向 SSE 推播與擴充介面隔離（`NotificationPushPort`）**：
   - 定義 `NotificationPushPort` 介面；單體階段實作為 `SseNotificationPushAdapter`（`ConcurrentHashMap<Long, Set<SseEmitter>>` 支援同帳號多分頁，含 timeout 與定時心跳 comment 清理機制）。
   - 未來若需多節點部署，僅需替換此 Adapter（例如改用 PostgreSQL `LISTEN/NOTIFY` 或 Redis Pub/Sub），業務模組與前端無需修改。
4. **`ACTION` 與 `INFO` 通知採雙軌結案語意**：
   - `ACTION`（需處理待辦，如「請假待審核」）：除手動已讀外，**必須**於來源單據離開待辦狀態時呼叫 `NotificationService.resolveBySource(sourceType, sourceId)` 自動結案（標記 `read_at` / `resolved_at`），並透過 SSE 推播 `sync` 事件讓同單位其他主管頂欄紅點即時同步減少。
   - `INFO`（結果通知，如「請假已核准」）：依使用者點擊查看或標記已讀結束提醒。
5. **零新增第三方套件**：
   - 後端僅使用 Spring 內建 `SseEmitter` 與 `ApplicationEventPublisher`；前端僅使用既有 `@vueuse/core`（`useEventSource`）與 Element Plus（`ElNotification`、`el-badge`、`el-popover`）。

## 四、影響與約束（Consequences & Guardrails）
- **嚴禁將 SSE 連線當成唯一通知投遞管道**：任何新模組接入通知前，必須先寫入 `notifications` 表，不可只呼叫 `NotificationPushPort` 記憶體推送。
- **嚴禁在業務交易內直接推送 SSE**：所有推播一律經過 `AFTER_COMMIT` 監聽器。
- **嚴格防 IDOR**：SSE 訂閱流與所有 `/api/notifications/**` 端點均僅依 Session 內當前登入者 `userId` 操作，不接受前端傳入 `recipientUserId` 查詢他人通知。
- **前端連線與提醒節制**：
  - 登入右下角聚合彈窗透過 `sessionStorage` 避免重新整理（F5）時重複彈出，登出時清除。
  - SSE 收到新通知或 `sync` 事件時，僅更新未讀數與必要提醒，避免同單位多筆待辦造成畫面彈窗洗版。
- **對外通道邊界**：本架構僅涵蓋站內通知；若未來需接真實 Email／LINE／簡訊，應獨立新增 `AFTER_COMMIT` 非同步監聽器實作，不阻塞主交易。
