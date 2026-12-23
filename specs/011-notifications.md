# Spec-011：站內通知層（跨模組共用基建 ＋ SSE 即時推播）

- **狀態**：已合併 `master`（PR #24）
- **對應分支**：`feat/011-notifications`
- **相關 ADR**：[ADR-006](file:///c:/Users/k9798/OneDrive/桌面/ai-dev-practice/docs/project/adr/006-in-app-notification-sse.md)

---

## 一、功能目標與使用者故事（User Stories）
- 身為 **各級主管（`MANAGER`）**，當直屬部門員工送出請假單時，我希望在線上能**立即於右下角收到即時提醒**；若當下未登入，則在**下次登入時右下角看到聚合的待審核提醒**，且點擊即可直達簽核頁。
- 身為 **各級主管（`MANAGER`）**，當某張待審核請假單已被自己（從其他頁面）、同單位另一位主管或申請人撤回而結案後，我希望**待辦通知自動消失且紅點即時減少**，下次登入不再重複提醒已處理的單據。
- 身為 **一般員工（`EMPLOYEE`）**，當我的請假單被主管核准或駁回時，我希望收到結果通知並能從頂欄鈴鐺或通知列表點擊直達假單詳情頁。
- 身為 **所有登入使用者**，我希望能在頂欄看到未讀紅點與最近 5 筆通知，並可在 `/notifications` 獨立整頁篩選全部／未讀、類別與一鍵全部已讀。
- 身為 **開發者**，我希望建立跨模組共用的 `com.staffhub.notification.*` 通知門面，讓未來其他表單（加班、補打卡等）能一行呼叫發送通知與自動結案，無須重造輪子。

## 二、明確不做的範圍（Non-Goals）
- 不做外部真實 Email／LINE／簡訊推播（保留 `AFTER_COMMIT` 擴充邊界）。
- 不做 WebSocket / STOMP 雙向通訊（依 ADR-006 採單向 SSE）。
- 不做 Redis / MQ 多節點廣播（單體階段採 `NotificationPushPort` + 記憶體 `SseNotificationPushAdapter`）。
- 不做通知偏好設定頁（如自訂關閉某類通知、靜音時段）。
- 不做歷史通知自動排程清理（待日後引入排程模組再評估）。

## 三、角色權限矩陣（必填）

> 通知為「個人信箱」模型，**所有已登入且通過強制改密檢查的使用者**皆可存取**本人**通知，不另外新增 RBAC 權限碼（避免 `IT_ADMIN` 或其他角色漏授）；`recipient_user_id` 一律取自當前 Session，嚴禁由前端傳入。

| 動作 / 端點 | EMPLOYEE | MANAGER | HR_STAFF | HR_MANAGER | IT_ADMIN | 資料範圍限制（防 IDOR） |
| :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| 查詢通知摘要 `GET /api/notifications/summary` | ✅ | ✅ | ✅ | ✅ | ✅ | 僅限 `recipient_user_id == 本人` |
| 查詢通知列表 `GET /api/notifications` | ✅ | ✅ | ✅ | ✅ | ✅ | 僅限 `recipient_user_id == 本人` |
| 單筆標記已讀 `PATCH /api/notifications/{id}/read` | ✅ | ✅ | ✅ | ✅ | ✅ | 僅限本人所有（非本人回 404，防 IDOR） |
| 全部標記已讀 `PATCH /api/notifications/read-all` | ✅ | ✅ | ✅ | ✅ | ✅ | 僅更新本人未讀通知 |
| 訂閱 SSE 流 `GET /api/notifications/stream` | ✅ | ✅ | ✅ | ✅ | ✅ | 僅訂閱本人 `userId` 對應之推送通道 |

*(未登入一律回 `401`；處於強制改密狀態依既有 `MustChangePasswordFilter` 規範攔截。)*

## 四、業務規則與事件觸發

### 1. 通知類型與結案語意
- **`category`（模組分類）**：`LEAVE`（請假）、`SYSTEM`（系統保留）
- **`level`（通知層級）**：
  - `ACTION`：需處理之待辦（例如請假待審核）。可手動已讀，且**當來源單據離開待辦狀態時，必須自動結案（`resolved_at = now()` 且 `read_at = COALESCE(read_at, now())`）**。
  - `INFO`：一般通知（例如請假已核准／駁回／撤回）。由使用者點擊或按已讀清除未讀狀態。

### 2. 請假模組第一批串接事件（`LeaveRequestService`）
1. **送出請假單（`→ PENDING`）**
   - **接收者解析規則（已拍板：直屬優先＋向上遞補）**：
     - 依申請人所屬部門 `department_id` 尋找**該部門目前有效（在職且帳號啟用）的主管**（不含申請人本人，避免自審提醒）。
     - 若該部門無有效主管，則沿部門樹 `parent_id` **逐層向上尋找最近一層**擁有有效主管的單位；找到即停止（避免老闆掛在 `HQ` 收到全公司每張假單洗版）。
   - **通知內容**：`category = 'LEAVE'`、`level = 'ACTION'`、`title = '新的請假單待審核'`、`content = '{申請人姓名} 申請 {假別}（{天數} 天）'`、`target_route = '/leaves/approvals'`、`source_type = 'LEAVE_REQUEST'`、`source_id = leaveRequest.id`。
2. **核准／駁回請假單（`PENDING → APPROVED / REJECTED`）**
   - 先呼叫 `resolveBySource("LEAVE_REQUEST", leaveRequest.id)`：**自動結案**這張單所有未結案的 `ACTION` 通知，並對所有受影響的主管發送 SSE `sync` 事件（紅點即時更新）。
   - 再發送 `INFO` 通知給**申請人**（`user_id`）：`title = '請假單已核准'` 或 `'請假單已駁回'`、`target_route = '/leaves/' + leaveRequest.id`。
3. **員工撤回請假單（`PENDING → CANCELLED`）**
   - 先呼叫 `resolveBySource("LEAVE_REQUEST", leaveRequest.id)`：**自動結案**所有相關主管的待審核 `ACTION` 通知，並推播 SSE `sync` 事件讓主管端紅點即時 −1。

### 3. 前端互動與登入提醒規則
- **登入後右下角聚合彈窗**（Element Plus `ElNotification`，`position: 'bottom-right'`）：
  - 登入進入主畫面後呼叫 `GET /api/notifications/summary`。
  - 若 `pendingActionCount > 0`，顯示一則聚合提醒（例如「**您有 N 筆待審核事項**」，點擊前往 `/leaves/approvals`）；若無待辦但 `unreadInfoCount > 0`，顯示最新一則未讀摘要。
  - 使用 `sessionStorage` 記錄本次登入已彈窗提示（避免每次按 F5 重複彈出）；登出時清除旗標，下次重新登入會再次提醒。
- **SSE 即時推播（`useEventSource`）**：
  - `AppLayout.vue` 登入掛載時訂閱 `/api/notifications/stream`，監聽：
    - `notification` 事件：更新未讀數、刷新頂欄快取列表，並在右下角彈出即時通知（若為同一時間連續多筆，簡短提示即可）。
    - `sync` 事件：重新拉取 `GET /api/notifications/summary`（使其他主管已處理完單據後，紅點即時減少）。
    - `heartbeat` / comment：維持連線活性，前端忽略。
  - 登出或元件卸載時確實關閉 SSE 連線。
- **頂欄鈴鐺＋紅點**（[AppLayout.vue](file:///c:/Users/k9798/OneDrive/桌面/ai-dev-practice/staffhub-frontend/src/components/layout/AppLayout.vue)）：
  - 放置於頂欄右側、登出按鈕旁；`el-badge` 顯示未讀總數（超過 99 顯示 `99+`）。
  - 點擊開啟 `el-popover` 顯示最近 5 筆通知，支援單筆點擊標記已讀並跳轉 `targetRoute`，底部連往 `/notifications`。
- **完整通知列表頁 `/notifications`**：
  - 沿用既有 `FilterBar` + `DataTableCard`，支援篩選全部／未讀、分類（`LEAVE` / `SYSTEM`）、單筆已讀跳轉與「全部標記已讀」。

## 五、驗收標準（Acceptance Criteria）
- [ ] **AC-1（送審通知與直屬遞補）**：員工送出請假單後，其所屬部門有效主管收到 `ACTION` 通知；若該部門無主管，則往上遞補至最近一層有主管的單位，且不會重複通知更高層級（如 `HQ`）或申請人本人。
- [ ] **AC-2（即時 SSE 推播）**：主管在線開啟系統時，員工送審後透過 `AFTER_COMMIT` SSE 推送 `notification` 事件，主管端無須重整即可看到未讀數 +1 與右下角提醒。
- [ ] **AC-3（離線登入補提醒）**：主管未登入期間有未處理的 `ACTION` 通知，重新登入後右下角會跳出聚合待審核提醒；同一登入 Session 內按 F5 不會重複彈出。
- [ ] **AC-4（審核／撤回自動結案）**：請假單經任一主管核准、駁回，或由申請人撤回後，該單所有關聯 `ACTION` 通知自動標記 `resolved_at` 與 `read_at`，並推播 `sync` 事件讓同單位其他主管未讀數即時 −1；後續登入不再提醒此筆待辦。
- [ ] **AC-5（結果通知與單筆／全部已讀）**：主管核准或駁回後，申請人收到 `INFO` 通知並可跳轉 `/leaves/{id}`；點擊單筆已讀與「全部標記已讀」後，資料庫 `read_at` 與頂欄紅點正確同步。
- [ ] **AC-6（未登入 401）**：未登入呼叫任何 `/api/notifications/**`（含 `/stream`）一律回傳 `401`。
- [ ] **AC-7（防 IDOR）**：使用者 A 無法透過 `PATCH /api/notifications/{id}/read` 標記屬於使用者 B 的通知（回傳 `404` 且資料庫狀態不變）。
- [ ] **AC-8（交易一致性）**：若請假單送審交易因業務檢核失敗（如日期重疊）rollback，**不得**寫入通知亦**不得**推播任何 SSE 事件。

## 六、設計與契約摘要（Gate 2 補齊）

### 1. 資料表 / Migration 變動（`V12__init_notifications.sql`）
沿用專案規範（**無物理外鍵**、統一 `TIMESTAMP` / `Asia/Taipei`、`BIGINT GENERATED ALWAYS AS IDENTITY`）：

```sql
CREATE TABLE notifications (
    id                BIGINT GENERATED ALWAYS AS IDENTITY,
    recipient_user_id BIGINT       NOT NULL,
    category          VARCHAR(32)  NOT NULL, -- LEAVE / SYSTEM
    level             VARCHAR(16)  NOT NULL, -- ACTION / INFO
    title             VARCHAR(120) NOT NULL,
    content           VARCHAR(500) NOT NULL,
    target_route      VARCHAR(255),
    source_type       VARCHAR(64),
    source_id         BIGINT,
    read_at           TIMESTAMP,
    resolved_at       TIMESTAMP,
    created_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT chk_notifications_category CHECK (category IN ('LEAVE', 'SYSTEM')),
    CONSTRAINT chk_notifications_level CHECK (level IN ('ACTION', 'INFO'))
);

-- 頂欄未讀數、登入摘要與個人分頁列表查詢
CREATE INDEX idx_notifications_recipient_unread_created
    ON notifications (recipient_user_id, read_at, created_at DESC);

-- 依來源單據自動結案（resolveBySource）
CREATE INDEX idx_notifications_source_unresolved
    ON notifications (source_type, source_id)
    WHERE resolved_at IS NULL AND level = 'ACTION';
```

### 2. API 契約（初步規劃）
- `GET /api/notifications/summary` → `{ unreadCount, pendingActionCount, unreadInfoCount, recentItems[] }`
- `GET /api/notifications?page=1&pageSize=10&unreadOnly=false&category=` → 標準分頁 `PageResponse<NotificationResponse>`
- `PATCH /api/notifications/{id}/read` → 更新本人該筆 `read_at`，回傳更新後狀態
- `PATCH /api/notifications/read-all` → 更新本人所有未讀 `read_at`，回傳影響筆數
- `GET /api/notifications/stream` → `text/event-stream`（`SseEmitter`，timeout 30 分鐘，事件名稱：`notification`、`sync`、`heartbeat`）

### 3. 後端模組結構（`com.staffhub.notification.*`）
- `NotificationController`（REST + SSE `/stream`）
- `NotificationService`（`send`、`resolveBySource`、`getSummary`、`list`、`markRead`、`markAllRead`）
- `NotificationPushPort`（推播介面）＆ `SseNotificationPushAdapter`（單機記憶體管理 + 定時 heartbeat 清理）
- `NotificationEventListener`（`@TransactionalEventListener(phase = AFTER_COMMIT)` 觸發推送）
- `NotificationMapper`（MyBatis XML / Interface）
- `NotificationTargetResolver`（封裝直屬部門主管查找＋向上遞補邏輯）
