# Spec-010：請假單申請與主管簽核流程（Phase 2 首張真實表單模組）

- **狀態**：已驗收並完成 Gate 3 審閱（PR #22 待人類手動合併 `master`）
- **對應分支**：`feat/010-leave-requests`
- **風險分級**：**Tier 2（高風險）**（涉及新增業務資料表 `V11`、權限碼擴充、階層主管簽核資料範圍防 IDOR、禁止自簽、狀態機併發樂觀鎖與稽核日誌連動）
- **相關 ADR**：[ADR-002](../docs/project/adr/002-authentication-session-jdbc.md)、[ADR-003](../docs/project/adr/003-api-response-format.md)、[ADR-004](../docs/project/adr/004-db-schema-and-migration.md)、[ADR-005](../docs/project/adr/005-frontend-ui-and-error-handling.md)

---

## 一、功能目標與使用者故事（User Stories）

- **員工（`EMPLOYEE`）**：
  - 身為員工，我想要提交請假單（選擇假別、起訖日期時間、填寫事由），以便正式向主管申請休假。
  - 身為員工，我想要查詢自己的請假紀錄與審核狀態／簽核意見，並在主管審核前撤回（`CANCELLED`）請假單，以便追蹤與調整行程。
- **各級主管（`MANAGER`）**：
  - 身為部門主管（組長／處長／副老闆／老闆），我想要檢視管轄組織子樹下屬的待簽核與歷史請假單，以便掌握團隊出勤狀況。
  - 身為部門主管，我想要核准（`APPROVED`）或退回（`REJECTED`，必填退回原因）下屬的待審核請假單，以便完成簽核流程。
- **人資（`HR_STAFF` / `HR_MANAGER`）**：
  - 身為人資，我想要唯讀查詢全公司請假單（依部門、假別、狀態、日期區間、關鍵字篩選），以便進行出勤彙整與核對。
- **系統與稽核**：
  - 每次送出、核准、退回、撤回皆須透過既有的 `AuditLogService.record(AuditLogCommand)` 與 `@AuditField` 寫入 `audit_logs` / `audit_log_details`，支援後台中文 Diff 查詢。

---

## 二、明確不做的範圍（Non-Goals）

- **不做請假額度表與特休自動計算／遞延結轉**（不建 `leave_balances`；有需求於後續 Spec 擴充）。
- **不做多階串簽／會簽／動態簽核流程引擎**（MVP 採**單階主管簽核**：任何具備該員工上層／所屬部門主管身分之 `MANAGER` 皆可簽核，核准或退回即結案）。
- **不做代理簽核／請假職務代理人欄位連動**（避免首版過度設計）。
- **不做附件檔案上傳本體**（不引入檔案儲存／S3／MinIO；如有證明文件需求另開獨立附件模組 Spec）。
- **不做外部真實 Email／LINE／簡訊通知**（維持站內狀態查詢為主，必要時於 Service 保留通知擴充介面）。
- **不做國定假日行事曆排除演算法與薪資扣薪計算**（請假天數計算採純 Java 工具，詳見第四節規則與第七節確認項）。

---

## 三、角色權限矩陣（必填）

新增 3 個精簡權限碼（寫入 `V11` Migration 之 `permissions` / `role_permissions`，同步擴充 `PermissionCodes.java`）：
- `leave:self`：員工自助（申請、查詢本人、撤回本人待審假單）
- `leave:approve`：主管簽核（查詢管轄組織子樹假單、核准／退回下屬假單）
- `leave:read`：人資全公司查詢（唯讀檢視全公司假單明細）

| 動作 / 端點 | 未登入 | `EMPLOYEE` | `MANAGER` | `HR_STAFF` | `HR_MANAGER` | `IT_ADMIN` | 資料範圍限制（防 IDOR） |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: | :--- |
| `POST /api/leaves`（送出假單） | ❌ (401) | ✅ | ✅ | ✅ | ✅ | ✅ | 僅限本人（從 `SecurityContext` 解析對應 `employee_id`；未綁定員工主檔回 `"03"`） |
| `GET /api/leaves/me`（我的假單） | ❌ (401) | ✅ | ✅ | ✅ | ✅ | ✅ | 僅 `employee_id == 本人` |
| `POST /api/leaves/{id}/cancel`（撤回） | ❌ (401) | ✅ | ✅ | ✅ | ✅ | ✅ | 僅本人且狀態為 `PENDING`（他人的假單回 `403` 或 `"01"` 防探測） |
| `GET /api/leaves/approvals`（主管待簽／已簽列表） | ❌ (401) | ❌ (403) | ✅ | ❌ (403) | ❌ (403) | ❌ (403) | 僅「本人擔任正／副主管之組織單位及其所有子單位員工」，且預設排除本人假單 |
| `POST /api/leaves/{id}/approve`（核准） | ❌ (401) | ❌ (403) | ✅ | ❌ (403) | ❌ (403) | ❌ (403) | 須在管轄子樹內、**嚴禁自簽**、狀態必為 `PENDING` |
| `POST /api/leaves/{id}/reject`（退回） | ❌ (401) | ❌ (403) | ✅ | ❌ (403) | ❌ (403) | ❌ (403) | 須在管轄子樹內、**嚴禁自簽**、狀態必為 `PENDING`、退回原因必填 |
| `GET /api/leaves/{id}`（單筆明細） | ❌ (401) | 僅本人 | 本人／管轄子樹 | 全公司 | 全公司 | 僅本人 | 非可視範圍一律回 `403` |
| `GET /api/hr/leaves`（全公司假單查詢） | ❌ (401) | ❌ (403) | ❌ (403) | ✅ | ✅ | ❌ (403) | 全公司唯讀（不具簽核權，落實職責分離 SoD） |

> 說明：`HR_MANAGER` 若同時負責管理人資部門團隊，可依既有 RBAC 模型疊加 `MANAGER` 角色以取得 `leave:approve`。

---

## 四、業務規則與狀態機

### 1. 合法狀態轉換
```text
（送出）──► PENDING
PENDING ──► APPROVED   （管轄主管核准）
PENDING ──► REJECTED   （管轄主管退回，必填簽核意見）
PENDING ──► CANCELLED  （申請人本人撤回）
```
- 終態（`APPROVED`、`REJECTED`、`CANCELLED`）**不可再變更**，亦不可刪除（嚴格留存紀錄）。
- 所有狀態變更皆須帶 `version` 樂觀鎖（`WHERE id = #{id} AND status = 'PENDING' AND version = #{version}`），更新筆數為 `0` 時回業務錯誤 `"03"`（避免兩人同時核准／撤回競態）。

### 2. 核心業務規則
1. **員工主檔綁定檢查**：申請人帳號必須已關聯有效的 `employees` 紀錄且 `employment_status != 'RESIGNED'`，否則拒絕送出（`"03"`）。
2. **假別白名單（`sys_params`）**：假別代碼（`leave_type`）須存在於 `sys_params` 且 `enabled = TRUE`；預設種子包含：`ANNUAL`（特休）、`SICK`（病假）、`PERSONAL`（事假）、`COMPENSATORY`（補休）、`OTHER`（其他）。
3. **起訖日期與時段／天數計算**：
   - 採 **`DATE` ＋ `AM`／`PM`／`FULL` 時段**（最小單位 **0.5 天**，零時區坑）：
     - 單日請假（`startDate == endDate`）：支援 `FULL`（1.0 天）、`AM`（0.5 天）、`PM`（0.5 天）；`startPeriod` 須等於 `endPeriod`。
     - 跨日請假（`startDate < endDate`）：`startPeriod` 可為 `FULL` 或 `PM`（若首日 `AM` 表示整天請滿等同 `FULL`，後端正規化或驗證）；`endPeriod` 可為 `FULL` 或 `AM`。
   - 計算規則抽成純 Java 領域類別 `LeaveDurationCalculator`，**自動排除週六與週日**（不含國定假日行事曆，前端欄位提示「未含國定假日」）；排除週末後若 `totalDays <= 0`，拒絕送出（`"03"`）。
4. **請假區間重疊防呆**：同一員工已存在狀態為 `PENDING` 或 `APPROVED` 且時間區間重疊之假單時，拒絕送出（`"03"`，防止重複請假）；`REJECTED`／`CANCELLED` 不計入重疊。
5. **嚴禁自簽（Self-Approval Prevention）**：即使主管本身亦具 `leave:approve`，若 `leaveRequest.employeeId == currentEmployeeId`，呼叫核准／退回一律拒絕（`403` 或 `"03"`）。
6. **簽核意見規則**：
   - 核准（`APPROVED`）：`reviewComment` 選填（最長 500 字）。
   - 退回（`REJECTED`）：`reviewComment` **必填**（不可為空白，最長 500 字）。
7. **部門快照**：送出假單當下快照記錄 `department_id`，避免員工未來轉調部門導致歷史假單歸屬飄移。
8. **單號規則**：業務單號 `request_no` 具唯一索引（格式建議：`LV-YYYYMMDD-流水號`，如 `LV-20261222-0001`，不暴露自增 PK 順序於業務展示）。
9. **稽核日誌**：新增 `AuditModule.LEAVE("請假管理")` 與必要動作（`APPROVE("核准")`、`REJECT("退回")`、`CANCEL("撤回")`）；所有狀態變更紀錄透過 `@AuditField` 寫入 `audit_logs` 與 `audit_log_details`。

---

## 五、驗收標準（Acceptance Criteria）

- [ ] **AC-1（正常送出與查詢）**：員工提交合法假單後回傳 `status="00"` 與 `request_no`，初始狀態為 `PENDING`，`GET /api/leaves/me` 可查到且支援 `useUrlListQuery` URL 篩選／分頁。
- [ ] **AC-2（區間重疊與輸入防呆）**：`endAt < startAt`、無效假別或與本人既有 `PENDING`／`APPROVED` 假單重疊時，正確拒絕並回 `"02"` 或 `"03"`，不寫入 DB。
- [ ] **AC-3（主管簽核與資料範圍）**：組長／處長／老闆（`MANAGER`）可查詢管轄子樹下屬假單並執行核准／退回（退回未填原因必擋）；跨部門或非管轄員工假單回 `403`（防 IDOR）。
- [ ] **AC-4（嚴禁自簽與狀態機／樂觀鎖）**：主管嘗試核准／退回本人假單被拒；已 `CANCELLED`／`APPROVED`／`REJECTED` 之假單不可重複簽核或撤回；舊 `version` 併發更新回 `"03"`。
- [ ] **AC-5（員工撤回）**：申請人於 `PENDING` 狀態可撤回為 `CANCELLED`；非本人或非 `PENDING` 狀態皆被拒。
- [ ] **AC-6（人資全公司唯讀查詢與權限隔離）**：`HR_STAFF`／`HR_MANAGER` 可透過 `GET /api/hr/leaves` 查全公司假單並以部門／狀態／假別篩選，但**不可**呼叫主管簽核端點（`403`）；`IT_ADMIN` 無權查全公司假單（`403`）。
- [ ] **AC-7（未登入 401 與稽核日誌連動）**：未登入呼叫任一 `/api/leaves/**` 或 `/api/hr/leaves` 回 `401`；送出、核准、退回、撤回皆產生對應 `audit_logs` 與 `audit_log_details` 中文欄位明細。

---

## 六、設計與契約摘要（Gate 2 確認後細化）

### 1. 資料表 / Migration（`V11__init_leave_requests.sql`）
- **新增 `leave_requests`**（無物理外鍵、＋標準 4 稽核欄、`version` 樂觀鎖）：
  - `id`（`BIGINT GENERATED ALWAYS AS IDENTITY PK`）
  - `request_no`（`VARCHAR(32) NOT NULL UNIQUE`）
  - `employee_id`（`BIGINT NOT NULL`，邏輯關聯 `employees.id`）
  - `department_id`（`BIGINT NOT NULL`，送出當下部門快照，邏輯關聯 `departments.id`）
  - `leave_type`（`VARCHAR(32) NOT NULL`，對應 `sys_params.group_code = 'leave_type'`）
  - `start_date`（`DATE NOT NULL`）、`start_period`（`VARCHAR(8) NOT NULL DEFAULT 'FULL' CHECK (IN ('FULL','AM','PM'))`）
  - `end_date`（`DATE NOT NULL`）、`end_period`（`VARCHAR(8) NOT NULL DEFAULT 'FULL' CHECK (IN ('FULL','AM','PM'))`）
  - `total_days`（`DECIMAL(5,1) NOT NULL CHECK (total_days > 0)`）
  - `reason`（`VARCHAR(500) NOT NULL`）
  - `status`（`VARCHAR(32) NOT NULL DEFAULT 'PENDING' CHECK (IN ('PENDING','APPROVED','REJECTED','CANCELLED'))`）
  - `reviewer_employee_id`（`BIGINT NULL`，邏輯關聯 `employees.id`）
  - `reviewed_at`（`TIMESTAMP NULL`）
  - `review_comment`（`VARCHAR(500) NULL`）
  - `version`（`INT NOT NULL DEFAULT 0`）
  - **索引**：
    - `idx_leave_requests_employee_status_date (employee_id, status, start_date, end_date)`（查詢本人與重疊檢核）
    - `idx_leave_requests_dept_status_created (department_id, status, created_at DESC)`（主管待簽與 HR 依部門篩選）
    - `idx_leave_requests_status_created (status, created_at DESC)`（全公司列表排序）
- **種子資料（同 `V11`）**：
  - `permissions`：新增 `leave:self`、`leave:approve`、`leave:read`。
  - `role_permissions`：`EMPLOYEE`／`MANAGER`／`HR_STAFF`／`HR_MANAGER`／`IT_ADMIN` 皆授予 `leave:self`；`MANAGER` 授予 `leave:approve`；`HR_STAFF`／`HR_MANAGER` 授予 `leave:read`。
  - `sys_params`：新增 `leave_type`（5 筆）與 `leave_status`（4 筆，`is_system = TRUE`）。
  - `sys_menus`：新增 `leave-group` 目錄（含 `my-leaves` `/leaves`、`leave-approvals` `/leaves/approvals`、`hr-leaves` `/hr/leaves`）。

### 2. 前端頁面規劃（全數沿用既有基建）
- `/leaves`（我的請假單：列表篩選 `useUrlListQuery` ＋ 新增申請抽屜／彈窗 `useFormAction` ＋ 撤回 `useConfirmAction` ＋ `StatusTag` 接 `leave_status`/`leave_type`）
- `/leaves/approvals`（主管簽核中心：待簽／已簽 Tab 篩選 ＋ 檢視明細抽屜 ＋ 核准／退回操作）
- `/hr/leaves`（人資假單查詢：全公司篩選與明細檢視抽屜，唯讀）
- 所有 API 回傳統一套用 `ApiResponse<PageResponse<T>>`，完成後啟動 `dev` 後端執行 `npm run sync:api` 更新 `src/types/api.generated.ts`。

### 3. 後端模組規劃
- 新增獨立 feature package：`com.staffhub.leave.*`
  - `controller/`（`LeaveRequestController`、`HrLeaveController`）
  - `service/`（`LeaveRequestService`、`LeaveDurationCalculator`、`LeaveRequestNoGenerator`）
  - `mapper/`（`LeaveRequestMapper` + `LeaveRequestMapper.xml`）
  - `converter/`（`LeaveRequestConverter`，MapStruct）
  - `dto/`、`entity/`、`enums/`
- 複用既有 `DepartmentTreeResolver` 與 `DepartmentMapper` 計算主管管轄組織子樹，避免重複寫樹展開邏輯。

---

## 七、Gate 1 拍板紀錄與後續待辦

1. **請假時間粒度（已拍板：方案 A）**：採用 `DATE` ＋ 時段（`FULL` / `AM` / `PM`），最小單位 **0.5 天**，零時區問題。
2. **週末計算規則（已拍板：方案 A）**：自動排除週六與週日（不含國定假日行事曆，前端 UI 明確提示「未含國定假日」）。
3. **站內通知層（已拍板：暫緩，尚未實作）**：本階段**不建立**通知層／`LeaveNotificationService`，已登記於 `PROGRESS.md` 待辦清單，待後續通知模組 Spec 再統一規劃接入。
