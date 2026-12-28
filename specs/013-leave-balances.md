# Spec-013：假別額度管理（特休／病假／事假額度與扣減）

- **狀態**：已實作完成並通過 Reviewer（`APPROVE`，Blocking: 0｜Minor: 4，後端 Minor 項目已順手補齊；待開 PR 合併 `master`）
- **對應分支**：`feat/013-leave-balances`
- **風險分級**：**Tier 2（高風險加強）**（涉及新增資料表 `V15`、額度預佔／扣減／釋放狀態機與併發鎖、HR 批次初始化與手動調整權限控管、稽核明細與防 IDOR）
- **相關 ADR**：[ADR-002](../docs/project/adr/002-authentication-session-jdbc.md)、[ADR-003](../docs/project/adr/003-api-response-format.md)、[ADR-004](../docs/project/adr/004-db-schema-and-migration.md)、[ADR-005](../docs/project/adr/005-frontend-ui-and-error-handling.md)

---

## 一、功能目標與使用者故事（User Stories）

- **員工（`EMPLOYEE` / 全員）**：
  - 身為員工，我想要查詢自己各年度的假別額度（核給、已核准使用、審核中預佔、剩餘可用）與異動流水，以便掌握剩餘可請天數。
  - 身為員工，我想要在 `/leaves/new` 申請請假時看到該假別目前剩餘可用天數，避免超額送單。
- **各級主管（`MANAGER`）**：
  - 身為主管，我想要查看管轄組織子樹下屬的年度假別額度狀況（唯讀），以便簽核與排班時參考。
- **人資（`HR_STAFF` / `HR_MANAGER`）**：
  - 身為人資，我想要依年度、部門、假別與關鍵字查詢全公司員工假別額度，並查看單筆異動流水。
  - 身為人資，我想要支援「單筆核給／調整額度（必填原因）」以及「年度批次初始化額度」，方便新年度開帳與特例補假。
- **系統與稽核**：
  - 每次請假送出、核准、退回、撤回與額度同步扣減／釋放須於同一交易內完成；所有 HR 核給／調整與批次初始化皆透過 `AuditLogService.record(AuditLogCommand)` 寫入 `audit_logs` / `audit_log_details`，並同步留存 `leave_balance_logs` 流水帳。

---

## 二、明確不做的範圍（Non-Goals）

- **不做勞基法到職年資自動階梯計算特休**（首版由 HR 單筆調整或批次初始化設定核給天數）。
- **不做跨年度未休特休自動遞延結轉或未休折現計算**（不涉薪資）。
- **不做加班單與補休（`COMPENSATORY`）自動入帳連動**（待後續加班單模組 Spec）。
- **不做額度匯入 Excel／`.xlsx`**（先提供頁面單筆調整與批次初始化）。

---

## 三、角色權限矩陣（草稿，待 Gate 1 確認 `leave:manage` 配置）

沿用既有 `leave:self`、`leave:approve`、`leave:read`，並新增精細權限碼：
- **`leave:manage`**（假別額度維護）：單筆核給／調整與年度批次初始化（已拍板授予 `HR_STAFF` 與 `HR_MANAGER`）。

| 動作 / 端點 | 未登入 | `EMPLOYEE` | `MANAGER` | `HR_STAFF` | `HR_MANAGER` | `IT_ADMIN` | 資料範圍限制（防 IDOR） |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| `GET /api/leaves/balances/me`（我的額度） | ❌ (401) | ✅ | ✅ | ✅ | ✅ | ✅ | 僅 `employee_id == 本人` |
| `GET /api/leaves/balances/me/logs`（我的額度流水） | ❌ (401) | ✅ | ✅ | ✅ | ✅ | ✅ | 僅本人額度紀錄 |
| `GET /api/leaves/balances/team`（團隊額度查詢） | ❌ (401) | ❌ (403) | ✅ | ❌ (403) | ❌ (403) | ❌ (403) | 僅管轄組織子樹下屬 |
| `GET /api/hr/leave-balances`（全公司額度查詢） | ❌ (401) | ❌ (403) | ❌ (403) | ✅ | ✅ | ❌ (403) | 全公司唯讀（`leave:read`） |
| `GET /api/hr/leave-balances/{id}/logs`（額度流水） | ❌ (401) | ❌ (403) | ❌ (403) | ✅ | ✅ | ❌ (403) | 全公司唯讀（`leave:read`） |
| `POST /api/hr/leave-balances/adjust`（單筆核給／調整） | ❌ (401) | ❌ (403) | ❌ (403) | ✅ | ✅ | ❌ (403) | `leave:manage`，調整原因必填 |
| `POST /api/hr/leave-balances/batch-init`（年度批次初始化） | ❌ (401) | ❌ (403) | ❌ (403) | ✅ | ✅ | ❌ (403) | `leave:manage`，已存在紀錄預設略過 |

---

## 四、業務規則與額度狀態機

### 1. 額度欄位定義
- `entitled_days`：年度核給總天數（`DECIMAL(5,1) >= 0`）。
- `pending_days`：待審核（`PENDING`）預佔天數（`DECIMAL(5,1) >= 0`）。
- `used_days`：已核准（`APPROVED`）實際扣減天數（`DECIMAL(5,1) >= 0`）。
- `remaining_days`：剩餘可用天數（**不落地儲存**，查詢時計算 `entitled_days - used_days - pending_days`）。

### 2. 受控假別與未建檔相容策略（建議方案 A）
- **僅對「已建立該年度 `leave_balances` 紀錄」的假別執行額度檢核與扣減**；若某假別（例如 `OTHER`）或尚未開帳之年度沒有對應 `leave_balances` 列，則放行請假單申請不阻擋既有流程。
- 跨年度請假（如 `2026-12-31`～`2027-01-02`）：複用 `LeaveDurationCalculator.calculateOverlapDays` 按年度拆算各年天數，分別檢核與預佔對應年度的額度。

### 3. 與 `LeaveRequestService` 同步之額度狀態機（同一 DB 交易）
```text
送出請假單（PENDING）  ──► 若受控且 remaining_days < days 則拒絕（"03"）；否則 pending_days += days（RESERVE）
主管核准（APPROVED）   ──► pending_days -= days、used_days += days（COMMIT）
主管退回（REJECTED）   ──► pending_days -= days（RELEASE）
員工撤回（CANCELLED）  ──► pending_days -= days（RELEASE）
```
- **併發防護**：沿用 `LeaveRequestService` 既有的 `pg_advisory_xact_lock("leave_employee_" + employeeId)` 序列化同一員工之請假／簽核／額度異動交易，並搭配 `leave_balances.version` 樂觀鎖雙重保護。
- **人資調整保護**：`adjust` 調整後之 `entitled_days` 不可小於 `used_days + pending_days`（防止出現負餘額）；若為 `0` 以上合法異動，寫入 `leave_balance_logs`（`ADJUST`）與 `audit_logs`。

---

## 五、驗收標準（Acceptance Criteria）

- [ ] **AC-1（我的額度查詢與防 IDOR）**：員工登入後 `GET /api/leaves/balances/me` 與 `/logs` 僅回傳本人資料；`/leaves/new` 選擇受控假別時正確顯示剩餘天數。
- [ ] **AC-2（送單預佔與超額阻擋）**：受控假別餘額充足時，送出假單後 `pending_days` 增加、`remaining_days` 減少並寫入 `RESERVE` 流水；餘額不足時回業務錯誤 `"03"` 且不寫入假單。
- [ ] **AC-3（核准轉實扣／退回與撤回釋放）**：主管核准後 `pending_days` 減少、`used_days` 增加（`COMMIT`）；退回或員工撤回後 `pending_days` 減少、`remaining_days` 恢復（`RELEASE`）；重複或過期 `version` 操作不重複扣退。
- [ ] **AC-4（跨年度請假拆算）**：跨越兩年度之請假單正確依年度拆算天數並分別預佔／扣減／釋放對應年度額度。
- [ ] **AC-5（人資查詢、單筆調整與批次初始化）**：`HR` 可依年度／部門／假別查詢全公司額度；單筆調整必填原因且禁止調至低於 `used_days + pending_days`；批次初始化已存在紀錄時略過不覆蓋；所有異動產生 `audit_logs` 與 `leave_balance_logs`。
- [ ] **AC-6（權限隔離與未登入 401）**：一般員工／主管呼叫 `/api/hr/leave-balances/**` 回 `403`；主管僅可查看管轄子樹下屬額度；未登入呼叫任一端點回 `401`。

---

## 六、資料表與前後端規劃摘要

### 1. Migration `V15__init_leave_balances.sql`（無物理外鍵）
- **`leave_balances`**（＋4 稽核欄、`version` 樂觀鎖）：
  - `id`（`BIGINT GENERATED ALWAYS AS IDENTITY PK`）
  - `employee_id`（`BIGINT NOT NULL`）、`year`（`INT NOT NULL`）、`leave_type`（`VARCHAR(32) NOT NULL`）
  - `entitled_days`、`pending_days`、`used_days`（`DECIMAL(5,1) NOT NULL DEFAULT 0 CHECK (>= 0)`）
  - `version`（`INT NOT NULL DEFAULT 0`）
  - `UK(employee_id, year, leave_type)`、索引 `(year, leave_type)`
- **`leave_balance_logs`**（Append-only 異動流水，僅 `created_at` / `created_by`）：
  - `id`（`PK`）、`balance_id`（`BIGINT NOT NULL IDX`）、`employee_id`（`BIGINT NOT NULL`）、`year`（`INT NOT NULL`）、`leave_type`（`VARCHAR(32) NOT NULL`）
  - `change_type`（`VARCHAR(16) NOT NULL CHECK (IN ('GRANT','ADJUST','RESERVE','COMMIT','RELEASE'))`）
  - `delta_days`（`DECIMAL(5,1) NOT NULL`）
  - `entitled_after`、`pending_after`、`used_after`（`DECIMAL(5,1) NOT NULL`）
  - `ref_leave_request_id`（`BIGINT NULL IDX`）、`reason`（`VARCHAR(300) NOT NULL`）
- **種子資料**：新增 `leave:manage` 權限碼（依 Gate 1 拍板分配角色）與 `sys_menus` 選單（「我的額度」`/leaves/balances`、「假別額度管理」`/hr/leave-balances`）。

### 2. 後端模組擴充（`com.staffhub.leave.*`）
- 新增 `LeaveBalance`、`LeaveBalanceLog` entity、`LeaveBalanceMapper`、`LeaveBalanceService`、`LeaveBalanceController`、`HrLeaveBalanceController`。
- 於 `LeaveRequestService` 串接 `reserveOnCreate`、`commitOnApprove`、`releaseOnClose`（確保同一交易＋鎖內執行）。

### 3. 前端頁面規劃（複用 `.sh-*` 共用樣式與 `useUrlListQuery`）
- `/leaves/balances`（我的假別額度與異動流水）
- `/leaves/new`（補上所選假別剩餘可用天數提示）
- `/hr/leave-balances`（人資額度管理：篩選、單筆調整、年度批次初始化、異動流水抽屜／檢視）

---

## 七、Gate 1 拍板紀錄（全採方案 A）

1. **未建立額度紀錄的假別處理策略（已拍板：方案 A）**：僅對「已有 `leave_balances` 紀錄」的假別執行扣減與餘額檢查（未開帳年度與 `OTHER` 不擋舊流程）。
2. **`leave:manage` 授權角色（已拍板：方案 A）**：`HR_STAFF` 與 `HR_MANAGER` 皆授予 `leave:manage`。
3. **額度流水表 `leave_balance_logs`（已拍板：方案 A）**：本次 `V15` 一併建立 Append-only 異動流水表，方便員工與人資對帳。
