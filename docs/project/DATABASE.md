# DATABASE：StaffHub 資料庫字典（L1）

> **真相來源**：Flyway Migration（`staffhub-backend/src/main/resources/db/migration/`）。新增 Migration 必於同 PR 同步本檔；禁改已合併舊檔。規範見 [ADR-004](./adr/004-db-schema-and-migration.md)。
> **索引**：共用慣例｜`V1` Session｜`V2` 認證與 RBAC｜`V3` 部門樹｜`V4` 員工與多主管｜`V5` RBAC 重構｜`V6` `sys_params`｜`V7` `sys_menus`｜`V8` `audit_logs`｜`V9` 帳號安全｜`V10` `audit_log_details`｜`V11` `leave_requests`｜`V12` `notifications`｜`V13` 通知選單種子｜`V14` 請假月報選單種子｜`V15` 假別額度與流水｜`V16` 簽核主管索引｜`V17` 選單樹重構

## 共用慣例
- **標準 4 稽核欄**（標註「＋4稽核」者預設含）：`created_at` / `updated_at`（`TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP`，`Asia/Taipei`）、`created_by` / `updated_by`（`BIGINT NULL`，邏輯關聯 `users.id`）。
- **樂觀鎖**：`version` 更新時檢核 `WHERE id = #{id} AND version = #{version}` 並遞增。
- **無物理外鍵**：`*_id` 皆為邏輯關聯且必建索引；由 Service 交易檢核父紀錄並以狀態欄位取代物理刪除（`spring_session_attributes` 依官方結構保留物理 FK）。

---

## `V1`（`Spec-002`）— Spring Session JDBC
> 由 Spring Session 託管（`initialize-schema: never`），業務程式禁直接讀寫。

- **`spring_session`**：`primary_id`（`CHAR(36) PK`）、`session_id`（`CHAR(36) UK`）、`creation_time` / `last_access_time` / `expiry_time`（`BIGINT`，`expiry_time` 建 `IDX`）、`max_inactive_interval`（`INT` 預設 1800s）、`principal_name`（`VARCHAR(100) IDX`）。
- **`spring_session_attributes`**：複合 `PK(session_primary_id, attribute_name)`、`attribute_bytes`（`BYTEA`）。

---

## `V2`（`Spec-002`）— 認證與 RBAC

### `users`（＋4稽核）
| 欄位 | 型別 | Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | N | `PK`, IDENTITY | 帳號 ID |
| `username` | `VARCHAR(64)` | N | `UK` | 登入帳號 |
| `password_hash` | `VARCHAR(100)` | N | — | `BCrypt` 雜湊（禁暴露於 DTO/Log） |
| `status` | `VARCHAR(32)` | N | `DEFAULT 'ACTIVE'`, `CHECK(ACTIVE/DISABLED/LOCKED)` | 帳號狀態 |
| `last_login_at` | `TIMESTAMP` | Y | — | 最後登入時間 |
| `version` | `BIGINT` | N | `DEFAULT 0` | 樂觀鎖 |

### `roles`（＋4稽核）
| 欄位 | 型別 | Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | N | `PK`, IDENTITY | 角色 ID |
| `code` | `VARCHAR(32)` | N | `UK` | `EMPLOYEE` / `MANAGER` / `HR_STAFF` / `HR_MANAGER` / `IT_ADMIN` |
| `name` | `VARCHAR(64)` | N | — | 角色中文名 |
| `description` | `VARCHAR(255)` | Y | — | 說明 |

### `permissions`（＋4稽核）
| 欄位 | 型別 | Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | N | `PK`, IDENTITY | 權限 ID |
| `code` | `VARCHAR(64)` | N | `UK` | 權限碼（見下方 `V5`） |
| `name` | `VARCHAR(64)` | N | — | 權限中文名 |
| `module` | `VARCHAR(32)` | N | `IDX` | 所屬模組 |

### `user_roles` / `role_permissions`（僅 `created_at` / `created_by`）
- **`user_roles`**：`id`（`PK`）、`user_id`（`IDX` → `users.id`）、`role_id`（`IDX` → `roles.id`），`UK(user_id, role_id)`。
- **`role_permissions`**：`id`（`PK`）、`role_id`（`IDX` → `roles.id`）、`permission_id`（`IDX` → `permissions.id`），`UK(role_id, permission_id)`。

---

## `V3`（`Spec-003`）— 組織部門樹

### `departments`（＋4稽核）
> 僅以 `parent_id` 為階層真相，由 `DepartmentTreeResolver` 展開子樹並防環。

| 欄位 | 型別 | Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | N | `PK`, IDENTITY | 單位 ID |
| `code` | `VARCHAR(32)` | N | `UK` | 單位代碼 |
| `name` | `VARCHAR(100)` | N | — | 單位名稱 |
| `unit_type` | `VARCHAR(32)` | N | `CHECK(COMPANY/DIVISION/TEAM)` | 層級 |
| `parent_id` | `BIGINT` | Y | `IDX` | → `departments.id`（頂層 NULL） |
| `status` | `VARCHAR(32)` | N | `IDX`, `DEFAULT 'ACTIVE'`, `CHECK(ACTIVE/INACTIVE)` | 狀態 |
| `version` | `BIGINT` | N | `DEFAULT 0` | 樂觀鎖 |

---

## `V4`（`Spec-004`）— 員工主檔與多主管

### `department_managers`（＋4稽核）
| 欄位 | 型別 | Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | N | `PK`, IDENTITY | 關聯 ID |
| `department_id` | `BIGINT` | N | `IDX`, `UK(department_id, employee_id)` | → `departments.id` |
| `employee_id` | `BIGINT` | N | `IDX`, `UK(department_id, employee_id)` | → `employees.id` |
| `manager_type` | `VARCHAR(32)` | N | `DEFAULT 'PRIMARY'`, `CHECK(PRIMARY/DEPUTY)` | 正／副主管 |

### `employees`（＋4稽核）
| 欄位 | 型別 | Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | N | `PK`, IDENTITY | 員工 ID |
| `employee_no` | `VARCHAR(32)` | N | `UK` | 業務員編 |
| `user_id` | `BIGINT` | Y | `UK`, `IDX` | → `users.id`（1:1，可後開帳號） |
| `department_id` | `BIGINT` | N | `IDX` | → `departments.id` |
| `full_name` | `VARCHAR(100)` | N | — | 姓名 |
| `email` | `VARCHAR(120)` | N | `UK` | 公司信箱 |
| `phone` | `VARCHAR(32)` | Y | — | 電話／分機 |
| `job_title` | `VARCHAR(64)` | N | — | 職稱 |
| `employment_status` | `VARCHAR(32)` | N | `DEFAULT 'ACTIVE'`, `CHECK(ACTIVE/ON_LEAVE/RESIGNED)` | 在職狀態 |
| `hire_date` | `DATE` | N | — | 到職日 |
| `resign_date` | `DATE` | Y | `CHECK(NULL OR >= hire_date)` | 離職日 |
| `version` | `BIGINT` | N | `DEFAULT 0` | 樂觀鎖 |

---

## `V5`（`Spec-002`）— RBAC 角色與權限碼重構
> 不改 `V2`，新增 `V5` 重建 5 角色 × 7 權限碼（14 筆 `role_permissions`）；`ADMIN` → `IT_ADMIN`、`HR` → `HR_STAFF`、新增 `HR_MANAGER`，移除舊 `employee:manage`。
- `EMPLOYEE`：`employee:self`
- `MANAGER`：`employee:self`、`employee:dept`
- `HR_STAFF`：`employee:self`、`employee:read`、`employee:write`、`department:read`
- `HR_MANAGER`：`employee:self`、`employee:read`、`employee:write`、`department:read`、`department:manage`
- `IT_ADMIN`：`employee:self`、`system:admin`

---

## `V6`（`Spec-005`）— 系統參數字典

### `sys_params`（＋4稽核）
> 禁存 `roles`/`permissions`（改走 `/api/auth/metadata`）。`is_system=TRUE` 禁改鍵名／停用／刪除。索引：`idx_sys_params_group_enabled_sort (group_code, enabled, sort_order, id)`。

| 欄位 | 型別 | Null | 約束 / 預設 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | N | `PK`, IDENTITY | 參數 ID |
| `group_code` | `VARCHAR(64)` | N | `UK(group_code, param_key)` | 群組代碼 |
| `param_key` | `VARCHAR(64)` | N | `UK(group_code, param_key)` | 鍵值 |
| `param_label` | `VARCHAR(120)` | N | — | 顯示名稱 |
| `sort_order` | `INTEGER` | N | `0` | 排序（0～9999） |
| `enabled` | `BOOLEAN` | N | `TRUE` | 是否啟用 |
| `is_system` | `BOOLEAN` | N | `FALSE` | 系統核心保護 |
| `description` | `VARCHAR(255)` | Y | `NULL` | 說明 |
| `version` | `INTEGER` | N | `0` | 樂觀鎖 |

- **預置 `is_system=TRUE`（11 筆）**：`user_status`、`employee_status`、`department_level`、`department_status`。

---

## `V7`（`Spec-006`）— 動態選單樹

### `sys_menus`（＋4稽核）
> 權限碼驅動，不建 `role_menus`。索引：`idx_sys_menus_parent_id`、`idx_sys_menus_enabled_sort (enabled, visible, sort_order, id)`。

| 欄位 | 型別 | Null | 約束 / 預設 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | N | `PK`, IDENTITY | 節點 ID |
| `parent_id` | `BIGINT` | Y | `IDX` | → `sys_menus.id`（頂層 NULL） |
| `code` | `VARCHAR(64)` | N | `UK` | 選單代碼 |
| `title` | `VARCHAR(64)` | N | — | 顯示名稱 |
| `menu_type` | `VARCHAR(16)` | N | `CHECK(DIR/MENU)` | 節點類型 |
| `path` | `VARCHAR(160)` | Y | `NULL` | 站內路徑（`DIR` 必 NULL，`MENU` 以 `/` 開頭） |
| `icon_key` | `VARCHAR(64)` | Y | `NULL` | 前端白名單圖示鍵 |
| `required_any_permissions` | `VARCHAR(255)` | Y | `NULL` | 逗號分隔權限碼（空值全員可見） |
| `sort_order` | `INTEGER` | N | `0` | 同層排序 |
| `visible` / `enabled` | `BOOLEAN` | N | `TRUE` | 顯示／啟用 |
| `is_system` | `BOOLEAN` | N | `FALSE` | 核心入口保護（`admin-menus`、`system-group` 防鎖死） |
| `version` | `INTEGER` | N | `0` | 樂觀鎖 |

- **預置種子（10 筆）**：`home`、`departments`、`hr-group`（→ `employees`、`profile`）、`system-group`（→ `admin-users`、`admin-roles`、`admin-params`、`admin-menus`）。

---

## `V8`（`Spec-007`）— 操作稽核日誌主表（`audit_logs`）
> 嚴格 Append-only、無物理外鍵；僅記錄關鍵異動操作，不記錄純讀取請求。同步新增權限碼 `audit:read`（授予 `IT_ADMIN`）與選單種子 `admin-audit-logs`。
> 索引：`idx_audit_logs_created_at (created_at DESC, id DESC)`、`idx_audit_logs_trace_id`、`idx_audit_logs_module_target (module, target_type, target_id)`、`idx_audit_logs_actor_user_id`。

| 欄位 | 型別 | Null | 預設／約束 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | N | `PK`, IDENTITY | 稽核日誌技術主鍵 |
| `trace_id` | `VARCHAR(64)` | N | `IDX` | 請求追蹤碼（對齊 `X-Trace-Id` / MDC） |
| `actor_user_id` | `BIGINT` | Y | `IDX` | 操作者帳號 ID（邏輯關聯 `users.id`，匿名情境可 NULL） |
| `actor_username` | `VARCHAR(64)` | N | — | 操作者帳號快照名稱 |
| `module` | `VARCHAR(32)` | N | `IDX` | 業務模組代碼（`ADMIN_USER`、`EMPLOYEE` 等） |
| `action` | `VARCHAR(32)` | N | — | 操作動作代碼（`CREATE`、`UPDATE` 等） |
| `target_type` | `VARCHAR(64)` | N | `IDX` | 目標實體類型 |
| `target_id` | `VARCHAR(64)` | N | `IDX` | 目標實體識別碼 |
| `target_label` | `VARCHAR(160)` | Y | `NULL` | 目標顯示名稱快照 |
| `before_data` | `JSONB` | Y | `NULL` | 變更前脫敏快照 |
| `after_data` | `JSONB` | Y | `NULL` | 變更後脫敏快照 |
| `ip_address` | `VARCHAR(64)` | Y | `NULL` | 請求來源 IP |
| `created_at` | `TIMESTAMP` | N | `CURRENT_TIMESTAMP` | 建立時間（`Asia/Taipei`） |

---

## `V9`（`Spec-008`）— 帳號安全基線欄位（擴充 `users`）
| 欄位 | 型別 | Null | 預設 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `must_change_password` | `BOOLEAN` | N | `FALSE` | 下次登入是否強制先修改密碼（開通／重設後設 `TRUE`） |
| `password_changed_at` | `TIMESTAMP` | Y | `NULL` | 最後修改密碼時間（`Asia/Taipei`） |
| `failed_login_count` | `INT` | N | `0` | 連續密碼錯誤次數（成功登入／解鎖／重設密碼後歸零） |
| `locked_until` | `TIMESTAMP` | Y | `NULL` | 自動暫時鎖定截止時間（到期自動恢復，不覆寫 `status`） |

---

## `V10` — 操作稽核日誌欄位變更明細表（`audit_log_details`）
嚴格 Append-only、無物理外鍵；寫入時配合 `@AuditField("中文")` 白名單反射展開一欄一列明細，並支援依 `field_name` 索引查詢。

| 欄位 | 型別 | Null | 預設／約束 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | N | `IDENTITY PK` | 明細技術主鍵 |
| `audit_log_id` | `BIGINT` | N | 邏輯關聯 `audit_logs.id` | 所屬稽核日誌主紀錄 ID（無物理外鍵） |
| `field_name` | `VARCHAR(64)` | N | — | 變更欄位英文鍵名（如 `paramLabel`、`status`） |
| `field_label` | `VARCHAR(100)` | N | — | 欄位中文顯示名稱快照（如 `參數顯示名稱`、`狀態`） |
| `before_value` | `TEXT` | Y | `NULL` | 變更前脫敏字串化值 |
| `after_value` | `TEXT` | Y | `NULL` | 變更後脫敏字串化值 |

- **索引**：`idx_audit_log_details_audit_log_id (audit_log_id, id)`、`idx_audit_log_details_field_name (field_name, audit_log_id DESC)`。

---

## `V11`（`Spec-010`）— 請假單主表（`leave_requests`）
無物理外鍵、＋標準 4 稽核欄、`version` 樂觀鎖；採 `DATE + FULL/AM/PM`（最小 0.5 天，自動排除週末），單號產生與同員工重疊檢核採 PostgreSQL `pg_advisory_xact_lock` 序列化。

| 欄位 | 型別 | Null | 約束 / 預設 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | N | `PK`, IDENTITY | 請假單技術主鍵 |
| `request_no` | `VARCHAR(32)` | N | `UK` | 業務單號（如 `LV-YYYYMMDD-0001`） |
| `employee_id` | `BIGINT` | N | `IDX` | 邏輯關聯 `employees.id` |
| `department_id` | `BIGINT` | N | `IDX` | 送出當下部門快照（邏輯關聯 `departments.id`） |
| `leave_type` | `VARCHAR(32)` | N | — | 假別代碼（對應 `sys_params.leave_type`） |
| `start_date` / `end_date` | `DATE` | N | `CHECK(end >= start)` | 請假起訖日期 |
| `start_period` / `end_period` | `VARCHAR(8)` | N | `DEFAULT 'FULL'`, `CHECK(FULL/AM/PM)` | 請假起訖時段 |
| `total_days` | `DECIMAL(5,1)` | N | `CHECK(> 0)` | 請假總天數（排除週六／週日） |
| `reason` | `VARCHAR(500)` | N | — | 請假事由 |
| `status` | `VARCHAR(32)` | N | `DEFAULT 'PENDING'`, `CHECK(PENDING/APPROVED/REJECTED/CANCELLED)` | 簽核狀態 |
| `reviewer_employee_id` | `BIGINT` | Y | — | 簽核主管員工 ID（邏輯關聯 `employees.id`） |
| `reviewed_at` | `TIMESTAMP` | Y | `NULL` | 簽核完成時間（`Asia/Taipei`） |
| `review_comment` | `VARCHAR(500)` | Y | `NULL` | 簽核意見（退回時必填） |
| `version` | `INTEGER` | N | `0` | 樂觀鎖版本號 |

- **索引**：`idx_leave_requests_employee_status_date (employee_id, status, start_date, end_date)`、`idx_leave_requests_dept_status_created (department_id, status, created_at DESC)`、`idx_leave_requests_status_created (status, created_at DESC)`、`idx_leave_requests_reviewer_employee_id (reviewer_employee_id)`（`V16`）。
- **權限碼（新增 3 碼，全系統共 11 碼 / 23 筆 `role_permissions`）**：`leave:self`（全員）、`leave:approve`（`MANAGER`）、`leave:read`（`HR_STAFF`、`HR_MANAGER`）。
- **字典與選單種子**：`sys_params` 新增 `leave_type`（5 筆）與 `leave_status`（4 筆，`is_system=TRUE`）；`sys_menus` 新增 `leave-group`（→ `my-leaves` `/leaves`、`leave-approvals` `/leaves/approvals`、`hr-leaves` `/hr/leaves`）。

---

## `V12`（`Spec-011`）— 站內通知主表（`notifications`）
無物理外鍵、全系統統一 `TIMESTAMP`（`Asia/Taipei`）；以 DB 持久化作為唯一事實來源，搭配 `@TransactionalEventListener(AFTER_COMMIT)` SSE 即時推播（見 [ADR-006](./adr/006-in-app-notification-sse.md)）。

| 欄位 | 型別 | Null | 約束 / 預設 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | N | `PK`, IDENTITY | 通知技術主鍵 |
| `recipient_user_id` | `BIGINT` | N | `IDX` | 接收者帳號 ID（邏輯關聯 `users.id`） |
| `category` | `VARCHAR(32)` | N | `CHECK(LEAVE/SYSTEM)` | 模組分類 |
| `level` | `VARCHAR(16)` | N | `CHECK(ACTION/INFO)` | 通知層級（待辦／一般結果通知） |
| `title` | `VARCHAR(120)` | N | — | 通知標題 |
| `content` | `VARCHAR(500)` | N | — | 通知內文摘要 |
| `target_route` | `VARCHAR(255)` | Y | `NULL` | 前端點擊跳轉路由 |
| `source_type` | `VARCHAR(64)` | Y | `NULL` | 來源單據類型（如 `LEAVE_REQUEST`） |
| `source_id` | `BIGINT` | Y | `NULL` | 來源單據 ID（供 `resolveBySource` 自動結案） |
| `read_at` | `TIMESTAMP` | Y | `NULL` | 已讀時間（`NULL` 表示未讀） |
| `resolved_at` | `TIMESTAMP` | Y | `NULL` | 待辦結案時間（`ACTION` 來源離開待辦自動填入） |
| `created_at` | `TIMESTAMP` | N | `DEFAULT CURRENT_TIMESTAMP` | 通知建立時間（`Asia/Taipei`） |

- **索引**：`idx_notifications_recipient_unread_created (recipient_user_id, read_at, created_at DESC)`、`idx_notifications_source_unresolved (source_type, source_id) WHERE resolved_at IS NULL AND level = 'ACTION'`。

---

## `V13`（`Spec-011`）— 站內通知選單種子
- `sys_menus` 新增頂層選單 `notifications`（`站內通知`、`/notifications`、`icon_key = 'Bell'`、`required_any_permissions = NULL` 全員可見、`sort_order = 90`）。

---

## `V14`（`Spec-012`）— HR 請假月報選單種子
- `sys_menus` 於 `leave-group` 下新增 `hr-leave-monthly-report`（`請假月報`、`/hr/leaves/monthly-report`、`icon_key = 'List'`、`required_any_permissions = 'leave:read'`、`sort_order = 40`）。

---

## `V15`（`Spec-013`）— 假別額度主表（`leave_balances`）與異動流水表（`leave_balance_logs`）
無物理外鍵；`leave_balances` 含標準 4 稽核欄與 `version` 樂觀鎖，`leave_balance_logs` 為 Append-only（僅 `created_at` / `created_by`）。

### `leave_balances`
| 欄位 | 型別 | Null | 約束 / 預設 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | N | `PK`, IDENTITY | 額度技術主鍵 |
| `employee_id` | `BIGINT` | N | `UK`, `IDX` | 邏輯關聯 `employees.id` |
| `year` | `INTEGER` | N | `UK`, `IDX`, `CHECK(2000..2100)` | 額度年度 |
| `leave_type` | `VARCHAR(32)` | N | `UK`, `IDX` | 假別代碼（對應 `sys_params.leave_type`） |
| `entitled_days` | `DECIMAL(5,1)` | N | `DEFAULT 0`, `CHECK(>= 0)` | 年度核給總天數 |
| `pending_days` | `DECIMAL(5,1)` | N | `DEFAULT 0`, `CHECK(>= 0)` | 待審核（`PENDING`）預佔天數 |
| `used_days` | `DECIMAL(5,1)` | N | `DEFAULT 0`, `CHECK(>= 0)` | 已核准（`APPROVED`）實扣天數 |
| `version` | `INTEGER` | N | `DEFAULT 0` | 樂觀鎖版本號 |

- **剩餘可用天數**：不落地儲存，查詢時計算 `entitled_days - used_days - pending_days`。
- **索引**：`idx_leave_balances_year_type (year, leave_type)`、`idx_leave_balances_employee_year (employee_id, year)`。

### `leave_balance_logs`
| 欄位 | 型別 | Null | 約束 / 預設 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | N | `PK`, IDENTITY | 流水技術主鍵 |
| `balance_id` | `BIGINT` | N | `IDX` | 邏輯關聯 `leave_balances.id` |
| `employee_id` / `year` / `leave_type` | `BIGINT`/`INT`/`VARCHAR(32)` | N | `IDX(emp, year)` | 冗餘查詢鍵 |
| `change_type` | `VARCHAR(16)` | N | `CHECK(GRANT/ADJUST/RESERVE/COMMIT/RELEASE)` | 異動類型 |
| `delta_days` | `DECIMAL(5,1)` | N | — | 本次異動天數 |
| `entitled_after` / `pending_after` / `used_after` | `DECIMAL(5,1)` | N | — | 異動後快照數值 |
| `ref_leave_request_id` | `BIGINT` | Y | `IDX` | 邏輯關聯 `leave_requests.id` |
| `reason` | `VARCHAR(300)` | N | — | 異動原因／單號 |
| `created_at` / `created_by` | `TIMESTAMP`/`BIGINT` | N/Y | — | 建立時間與操作者 |

- **權限碼**：新增 `leave:manage`（授予 `HR_STAFF`、`HR_MANAGER`；全系統共 12 碼 / 25 筆 `role_permissions`）。
- **選單種子**：`sys_menus` 於 `leave-group` 下新增 `my-leave-balances`（`/leaves/balances`、`leave:self`、`sort_order = 15`）與 `hr-leave-balances`（`/hr/leave-balances`、`leave:read,leave:manage`、`sort_order = 50`）。

---

## `V17` — 選單樹重構（表單中心 vs 人事管理）
- 將 `sys_menus` 原 `leave-group`（`請假管理`）更名為 `forms-group`（`表單中心`、`icon_key = 'Document'`、`sort_order = 25`），保留自助與主管簽核入口：`my-leaves`（`10`）、`my-leave-balances`（`20`）、`leave-approvals`（`30`），為第二張表單預留結構。
- 將 HR 請假管理功能移入 `hr-group`（`人事管理`）：`hr-leaves`（`30`）、`hr-leave-balances`（`40`）、`hr-leave-monthly-report`（`50`），維持既有權限碼與路由路徑不變。
