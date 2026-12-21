# DATABASE：StaffHub 資料庫字典（Data Dictionary，L1）

> **用途**：集中維護 StaffHub 所有資料表的欄位定義、型別、約束、索引、無物理外鍵邏輯關聯與繁體中文說明。  
> **同步鐵律**：Flyway Migration（`staffhub-backend/src/main/resources/db/migration/`）為資料庫執行真相；凡新增 Migration，**必須於同一個 PR 同步更新本檔**，確保 AI 與人類查閱時零落差。  
> **規範依據**：[ADR-004（Schema 規範、無物理外鍵護欄與 Flyway 策略）](./adr/004-db-schema-and-migration.md)

> **快速索引（省 Token 按需精讀）**：一、共用稽核與樂觀鎖欄位｜二、`V1` Spring Session（`SPRING_SESSION`、`SPRING_SESSION_ATTRIBUTES`）｜三、`V2` 認證與 RBAC（`users`、`roles`、`permissions`、`user_roles`、`role_permissions`）｜四、`V3` 組織部門樹（`departments`、`department_managers`）｜五、`V4` 員工主檔（`employees`）｜六、`V5` RBAC 角色與權限碼重構｜七、`V6` 系統參數（`sys_params`）｜八、`V7` 動態選單樹（`sys_menus`）

### 閱讀與版本編號說明（`V1`、`V2`、`V3`… 是什麼？）
- 本檔各章節標註的 **`V1`、`V2`、`V3`、`V4`、`V5`** 對應 Flyway 的版控 SQL 檔版本號，命名固定為 **`V<遞增整數>__<snake_case英文描述>.sql`**（注意版本號與描述之間為**兩個底線 `__`**）：
  - `V1__init_spring_session.sql`（`Spec-002`）、`V2__init_auth_rbac.sql`（`Spec-002`）、`V3__init_departments.sql`（`Spec-003`）、`V4__init_employees_and_managers.sql`（`Spec-004`）、`V5__refine_rbac_roles_and_permissions.sql`（`Spec-006`）。
- **日後新增／修改欄位怎麼做？** 嚴禁回頭修改已合併的舊檔（如 `V4`），一律新增下一版（如 `V5__add_employee_xxx.sql`）寫 `ALTER TABLE ...`，並於同一個 PR 直接把新欄位補進本檔對應資料表的表格中。

---

## 一、全系統共用欄位定義（核心業務表預設具備）

為避免重複敘述，下方各業務表凡標註「含標準 4 稽核欄」者，皆統一包含以下四個欄位：

| 欄位名稱 | 型別 | 可為 Null | 預設值 / 約束 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `created_at` | `TIMESTAMP` | 否 | `DEFAULT CURRENT_TIMESTAMP` | 資料建立時間（台灣時間 `Asia/Taipei`） |
| `updated_at` | `TIMESTAMP` | 否 | `DEFAULT CURRENT_TIMESTAMP` | 最後修改時間（台灣時間 `Asia/Taipei`） |
| `created_by` | `BIGINT` | 是 | 邏輯關聯 `users.id` | 建立者帳號 ID（系統初始化／排程可為 `NULL`） |
| `updated_by` | `BIGINT` | 是 | 邏輯關聯 `users.id` | 最後修改者帳號 ID（系統初始化／排程可為 `NULL`） |

> **樂觀鎖欄位慣例**：`version BIGINT NOT NULL DEFAULT 0` — 每次更新時於 `WHERE id = #{id} AND version = #{version}` 檢核並遞增 `version + 1`，防止多人同時編輯靜默覆蓋。

---

## 二、`V1`（`Spec-002`）— Spring Session JDBC 基礎表

> 採 Spring Session JDBC 官方 PostgreSQL 結構收編至 `V1__init_spring_session.sql`，並關閉 `spring.session.jdbc.initialize-schema: never`。業務程式碼禁止直接讀寫這兩張表。

### 1. `spring_session`（使用者 Session 主表）
| 欄位名稱 | 型別 | 可為 Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `primary_id` | `CHAR(36)` | 否 | `PK` | Spring Session 內部主鍵 |
| `session_id` | `CHAR(36)` | 否 | `UNIQUE`（`spring_session_ix1`） | 對應瀏覽器 `STAFFHUB_SESSION` Cookie 之識別碼 |
| `creation_time` | `BIGINT` | 否 | — | 建立時間戳（epoch ms） |
| `last_access_time` | `BIGINT` | 否 | — | 最後存取時間戳（用於 30m 滑動逾時） |
| `max_inactive_interval` | `INT` | 否 | — | 最大閒置秒數（預設 `1800` 秒 = 30 分鐘） |
| `expiry_time` | `BIGINT` | 否 | `IDX`（`spring_session_ix2`） | 到期時間戳（背景定時清理過期 Session 依據） |
| `principal_name` | `VARCHAR(100)` | 是 | `IDX`（`spring_session_ix3`） | 登入帳號名稱（用於停權／離職時依帳號批次踢除 Session） |

### 2. `spring_session_attributes`（Session 屬性表）
| 欄位名稱 | 型別 | 可為 Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `session_primary_id` | `CHAR(36)` | 否 | 複合 `PK`（含 `attribute_name`） | 關聯 `spring_session.primary_id`（Spring 官方結構採物理 FK `ON DELETE CASCADE`） |
| `attribute_name` | `VARCHAR(200)` | 否 | 複合 `PK` | 屬性鍵名（如 `SPRING_SECURITY_CONTEXT`） |
| `attribute_bytes` | `BYTEA` | 否 | — | 序列化後的屬性位元組資料 |

---

## 三、`V2`（`Spec-002`）— 認證與 RBAC 權限表

### 3. `users`（系統登入帳號）
> 僅負責登入認證與安全狀態，與人事個資（`employees`）分離，避免查詢員工列表外洩 `password_hash`。含標準 4 稽核欄。

| 欄位名稱 | 型別 | 可為 Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | 否 | `PK`, `GENERATED ALWAYS AS IDENTITY` | 帳號主鍵 ID |
| `username` | `VARCHAR(64)` | 否 | `UNIQUE` | 登入帳號（建議小寫英數或公司信箱前綴） |
| `password_hash` | `VARCHAR(100)` | 否 | — | `BCrypt` 密碼雜湊值（嚴禁明文、嚴禁暴露於 DTO 或 Log） |
| `status` | `VARCHAR(32)` | 否 | `DEFAULT 'ACTIVE'`, `CHECK (status IN ('ACTIVE','DISABLED','LOCKED'))` | 帳號狀態：`ACTIVE` 啟用、`DISABLED` 停用（離職／人工停權）、`LOCKED` 鎖定 |
| `last_login_at` | `TIMESTAMP` | 是 | — | 最後成功登入時間（台灣時間 `Asia/Taipei`） |
| `version` | `BIGINT` | 否 | `DEFAULT 0` | 樂觀鎖版本號 |

### 4. `roles`（系統角色定義）
> 負責打包一組細粒度權限碼。含標準 4 稽核欄。

| 欄位名稱 | 型別 | 可為 Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | 否 | `PK`, `GENERATED ALWAYS AS IDENTITY` | 角色主鍵 ID |
| `code` | `VARCHAR(32)` | 否 | `UNIQUE` | 角色代碼（如 `EMPLOYEE`、`MANAGER`、`HR_STAFF`、`HR_MANAGER`、`IT_ADMIN`） |
| `name` | `VARCHAR(64)` | 否 | — | 角色中文顯示名稱（如「一般員工」、「各級主管」、「人資專員」、「人資主管」、「資訊系統管理員」） |
| `description` | `VARCHAR(255)` | 是 | — | 角色職責與使用說明 |

### 5. `permissions`（細粒度功能權限碼）
> 後端 `@PreAuthorize` 一律檢查權限碼而非寫死角色名。含標準 4 稽核欄。

| 欄位名稱 | 型別 | 可為 Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | 否 | `PK`, `GENERATED ALWAYS AS IDENTITY` | 權限主鍵 ID |
| `code` | `VARCHAR(64)` | 否 | `UNIQUE` | 功能權限碼（精簡功能導向命名，如 `employee:self`、`employee:dept`、`employee:read`、`employee:write`、`department:read`、`department:manage`、`system:admin`） |
| `name` | `VARCHAR(64)` | 否 | — | 權限中文名稱 |
| `module` | `VARCHAR(32)` | 否 | `IDX` | 所屬業務模組（如 `auth`、`department`、`employee`） |

### 6. `user_roles`（帳號 ↔ 角色關聯表）
> 無物理外鍵；所有 `*_id` 必建索引並於應用層交易檢核父紀錄存在。

| 欄位名稱 | 型別 | 可為 Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | 否 | `PK`, `GENERATED ALWAYS AS IDENTITY` | 關聯主鍵 ID |
| `user_id` | `BIGINT` | 否 | `IDX`, 複合 `UNIQUE (user_id, role_id)` | 邏輯關聯 `users.id` |
| `role_id` | `BIGINT` | 否 | `IDX`, 複合 `UNIQUE (user_id, role_id)` | 邏輯關聯 `roles.id` |
| `created_at` | `TIMESTAMP` | 否 | `DEFAULT CURRENT_TIMESTAMP` | 指派時間（台灣時間 `Asia/Taipei`） |
| `created_by` | `BIGINT` | 是 | — | 指派操作者 `users.id` |

### 7. `role_permissions`（角色 ↔ 權限關聯表）
> 無物理外鍵；所有 `*_id` 必建索引並於應用層交易檢核父紀錄存在。

| 欄位名稱 | 型別 | 可為 Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | 否 | `PK`, `GENERATED ALWAYS AS IDENTITY` | 關聯主鍵 ID |
| `role_id` | `BIGINT` | 否 | `IDX`, 複合 `UNIQUE (role_id, permission_id)` | 邏輯關聯 `roles.id` |
| `permission_id` | `BIGINT` | 否 | `IDX`, 複合 `UNIQUE (role_id, permission_id)` | 邏輯關聯 `permissions.id` |
| `created_at` | `TIMESTAMP` | 否 | `DEFAULT CURRENT_TIMESTAMP` | 建立時間（台灣時間 `Asia/Taipei`） |
| `created_by` | `BIGINT` | 是 | — | 操作者 `users.id` |

---

## 四、`V3`（`Spec-003`）— 組織部門樹（`departments` 已建置；`department_managers` 延後至 `Spec-004` 後）

### 8. `departments`（企業階層組織單位：公司 → 處 → 組）
> 僅以 `parent_id` 作為唯一階層真相（不存冗餘 `path`／`level`）；由後端單次輕量查詢交由純 Java `DepartmentTreeResolver` 展開子樹並防環。含標準 4 稽核欄。索引：`uk_departments_code`、`idx_departments_parent_id`、`idx_departments_status`。

| 欄位名稱 | 型別 | 可為 Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | 否 | `PK`, `GENERATED ALWAYS AS IDENTITY` | 組織單位主鍵 ID |
| `code` | `VARCHAR(32)` | 否 | `UNIQUE` | 組織代碼（如 `HQ`、`HR-DIV`、`HR-REC`） |
| `name` | `VARCHAR(100)` | 否 | — | 組織名稱（如「總公司」、「人資處」、「招募組」） |
| `unit_type` | `VARCHAR(32)` | 否 | `CHECK (unit_type IN ('COMPANY','DIVISION','TEAM'))` | 組織層級：`COMPANY` 公司、`DIVISION` 處、`TEAM` 組 |
| `parent_id` | `BIGINT` | 是 | `IDX` | 邏輯關聯 `departments.id`（最上層公司為 `NULL`，處指公司，組指處） |
| `status` | `VARCHAR(32)` | 否 | `IDX`, `DEFAULT 'ACTIVE'`, `CHECK (status IN ('ACTIVE','INACTIVE'))` | 組織狀態：`ACTIVE` 運作中、`INACTIVE` 停用／裁撤（取代物理刪除） |
| `version` | `BIGINT` | 否 | `DEFAULT 0` | 樂觀鎖版本號（防止多人同時調整組織歸屬覆蓋） |

### 9. `department_managers`（組織單位多主管關聯表 — 已併入 `V4__init_employees_and_managers.sql`）
> 已於 `Spec-004` 與 `employees` 一併在 `V4__init_employees_and_managers.sql` 建立。支援同一公司掛 1 位老闆 ＋ 多位副老闆、同一組掛多位組長，以及同一人跨單位兼任主管。含標準 4 稽核欄。

| 欄位名稱 | 型別 | 可為 Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | 否 | `PK`, `GENERATED ALWAYS AS IDENTITY` | 關聯主鍵 ID |
| `department_id` | `BIGINT` | 否 | `IDX`, 複合 `UNIQUE (department_id, employee_id)` | 邏輯關聯 `departments.id`（所管轄之公司／處／組） |
| `employee_id` | `BIGINT` | 否 | `IDX`, 複合 `UNIQUE (department_id, employee_id)` | 邏輯關聯 `employees.id`（擔任主管之員工） |
| `manager_type` | `VARCHAR(32)` | 否 | `DEFAULT 'PRIMARY'`, `CHECK (manager_type IN ('PRIMARY','DEPUTY'))` | 主管性質：`PRIMARY` 正主管（如老闆／處長／正組長）、`DEPUTY` 副主管（如多位副老闆／副組長） |

---

## 五、`V4`（`Spec-004`）— 員工主檔與多主管關聯（`V4__init_employees_and_managers.sql`）

### 10. `employees`（員工基本資料與在職狀態）
> 存放人事基本資料、職稱與所屬組織單位，與 `users` 採 1:1 邏輯關聯。含標準 4 稽核欄。

| 欄位名稱 | 型別 | 可為 Null | 約束 / 索引 | 說明 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | 否 | `PK`, `GENERATED ALWAYS AS IDENTITY` | 員工技術主鍵 ID |
| `employee_no` | `VARCHAR(32)` | 否 | `UNIQUE` | 對外業務員工編號（如 `EMP-2026-0001`） |
| `user_id` | `BIGINT` | 是 | `UNIQUE`, `IDX` | 邏輯關聯 `users.id`（1:1 對應登入帳號；允許先建員工主檔再開通登入帳號） |
| `department_id` | `BIGINT` | 否 | `IDX` | 邏輯關聯 `departments.id`（員工目前歸屬之公司／處／組） |
| `full_name` | `VARCHAR(100)` | 否 | — | 員工姓名 |
| `email` | `VARCHAR(120)` | 否 | `UNIQUE` | 公司電子信箱 |
| `phone` | `VARCHAR(32)` | 是 | — | 聯絡電話或分機 |
| `job_title` | `VARCHAR(64)` | 否 | — | 職稱顯示名稱（如「老闆」、「副老闆」、「處長」、「組長」、「組員」） |
| `employment_status` | `VARCHAR(32)` | 否 | `DEFAULT 'ACTIVE'`, `CHECK (employment_status IN ('ACTIVE','ON_LEAVE','RESIGNED'))` | 在職狀態：`ACTIVE` 在職、`ON_LEAVE` 留職停薪、`RESIGNED` 離職（取代物理刪除） |
| `hire_date` | `DATE` | 否 | — | 到職日期 |
| `resign_date` | `DATE` | 是 | `CHECK (resign_date IS NULL OR resign_date >= hire_date)` | 離職日期（在職時為 `NULL`） |
| `version` | `BIGINT` | 否 | `DEFAULT 0` | 樂觀鎖版本號（防止多位 HR 同時編輯靜默覆蓋） |

---

## 六、`V5`（`Spec-006`）— RBAC 角色與權限碼重構（`V5__refine_rbac_roles_and_permissions.sql`）

> 不修改既有 `V2` Migration（維護 Flyway checksum 完整），採新增 `V5` 執行以下字典資料重構（表結構不變）：
> - **角色更名與新增**（保留原 `roles.id` 與既有 `user_roles` 關聯）：`ADMIN` → `IT_ADMIN`（資訊系統管理員）、`HR` → `HR_STAFF`（人資專員），新增 `HR_MANAGER`（人資主管）。
> - **權限碼拆分**：新增 `employee:read`、`employee:write`、`department:read`，並移除舊權限碼 `employee:manage`。
> - **重建 5 角色 × 7 權限碼矩陣（共 14 筆 `role_permissions`）**：
>   - `EMPLOYEE`：`employee:self`
>   - `MANAGER`：`employee:self`、`employee:dept`
>   - `HR_STAFF`：`employee:self`、`employee:read`、`employee:write`、`department:read`
>   - `HR_MANAGER`：`employee:self`、`employee:read`、`employee:write`、`department:read`、`department:manage`
>   - `IT_ADMIN`：`employee:self`、`system:admin`
> - **開發環境重置提醒**：若本機舊 `staffhub_dev` 仍殘留舊測試帳號（`admin` / `hr`），可執行 `docker compose down -v && docker compose up -d --wait` 重置後由 `DevDataSeeder` 與 `DevEmployeeDataSeeder` 重新建立 6 組開發帳號（`it-admin`、`boss`、`hr-manager`、`hr-staff`、`manager`、`employee`）。

---

## 七、`V6`（`Spec-005`）— 系統參數字典表（`V6__init_sys_params.sql`）

### 11. `sys_params`（通用系統參數與業務字典）
> **設計鐵律**：
> - **禁止**將 `roles` 或 `permissions` 搬進 `sys_params`（角色／權限改由 `GET /api/auth/metadata` 直接同步，避免雙份資料來源）。
> - **核心保護**：程式邏輯綁定之基礎字典須標記 `is_system = TRUE`（禁止改 `group_code`/`param_key`、禁停用、禁刪除，僅允許調整 `param_label`、`sort_order`、`description`）。
> - 透過後台 API 新增的參數一律由後端強制設為 `is_system = FALSE`。

| 欄位名稱 | 型別 | 必填 | 預設值 | 說明與約束 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | Y | IDENTITY | 參數技術主鍵 ID（`pk_sys_params`） |
| `group_code` | `VARCHAR(64)` | Y | — | 參數群組代碼（`^[a-z0-9][a-z0-9_-]{1,63}$`） |
| `param_key` | `VARCHAR(64)` | Y | — | 群組內唯一鍵值（`uk_sys_params_group_key`） |
| `param_label` | `VARCHAR(120)` | Y | — | 繁體中文顯示名稱 |
| `sort_order` | `INTEGER` | Y | `0` | 排序值（0～9999，由小到大） |
| `enabled` | `BOOLEAN` | Y | `TRUE` | 是否啟用（停用項目不回傳至 `GET /api/params`） |
| `is_system` | `BOOLEAN` | Y | `FALSE` | 是否為系統核心保護參數 |
| `description` | `VARCHAR(255)` | N | `NULL` | 參數用途說明 |
| `version` | `INTEGER` | Y | `0` | 樂觀鎖版本號 |
| `created_at` / `updated_at` | `TIMESTAMP` | Y | `CURRENT_TIMESTAMP` | 稽核時間（`Asia/Taipei`） |
| `created_by` / `updated_by` | `BIGINT` | N | `NULL` | 邏輯關聯 `users.id` |

- **索引**：`idx_sys_params_group_enabled_sort (group_code, enabled, sort_order, id)`。
- **預置 `is_system = TRUE` 群組（11 筆）**：`user_status`（`ACTIVE`/`DISABLED`/`LOCKED`）、`employee_status`（`ACTIVE`/`ON_LEAVE`/`RESIGNED`）、`department_level`（`COMPANY`/`DIVISION`/`TEAM`）、`department_status`（`ACTIVE`/`DISABLED`）。

---

## 八、`V7`（`Spec-006`）— 動態選單樹資料表（`V7__init_sys_menus.sql`）

### 12. `sys_menus`（權限碼驅動動態選單樹）
> 採權限碼綁定方案（`required_any_permissions`），不另建 `role_menus`；無物理外鍵，`parent_id` 邏輯關聯 `sys_menus.id`，`created_by`/`updated_by` 邏輯關聯 `users.id`。

| 欄位名稱 | 型別 | 必填 | 預設值 | 說明與約束 |
| :--- | :--- | :---: | :--- | :--- |
| `id` | `BIGINT` | Y | IDENTITY | 選單節點技術主鍵 ID（`pk_sys_menus`） |
| `parent_id` | `BIGINT` | N | `NULL` | 上層目錄節點 ID（邏輯關聯 `sys_menus.id`，頂層為 `NULL`） |
| `code` | `VARCHAR(64)` | Y | — | 唯一選單代碼（`uk_sys_menus_code`） |
| `title` | `VARCHAR(64)` | Y | — | 側邊欄與麵包屑繁體中文顯示名稱 |
| `menu_type` | `VARCHAR(16)` | Y | — | 節點類型（`CHECK (menu_type IN ('DIR', 'MENU'))`） |
| `path` | `VARCHAR(160)` | N | `NULL` | 站內路由路徑（`DIR` 必為 `NULL`；`MENU` 必填且 `/` 開頭） |
| `icon_key` | `VARCHAR(64)` | N | `NULL` | 前端 `MENU_ICON_MAP` 白名單圖示鍵名 |
| `required_any_permissions` | `VARCHAR(255)` | N | `NULL` | 逗號分隔權限碼（任一命中即可見；空值全員可見） |
| `sort_order` | `INTEGER` | Y | `0` | 同層排序值（由小到大） |
| `visible` | `BOOLEAN` | Y | `TRUE` | 是否顯示於側邊欄 |
| `enabled` | `BOOLEAN` | Y | `TRUE` | 是否啟用 |
| `is_system` | `BOOLEAN` | Y | `FALSE` | 是否為系統核心入口（禁刪；`admin-menus` 禁停用／隱藏／改為 DIR；`system-group` 禁停用／隱藏） |
| `version` | `INTEGER` | Y | `0` | 樂觀鎖版本號 |
| `created_at` / `updated_at` | `TIMESTAMP` | Y | `CURRENT_TIMESTAMP` | 稽核時間（`Asia/Taipei`） |
| `created_by` / `updated_by` | `BIGINT` | N | `NULL` | 邏輯關聯 `users.id` |

- **索引**：`idx_sys_menus_parent_id (parent_id)`、`idx_sys_menus_enabled_sort (enabled, visible, sort_order, id)`。
- **預置種子（10 筆）**：`home`、`departments`、`hr-group`（→ `employees`、`profile`）、`system-group`（`is_system = TRUE` → `admin-users`、`admin-roles`、`admin-params`、`admin-menus` `is_system = TRUE`）。
