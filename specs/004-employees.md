# Spec-004：員工主檔、多主管指派與階層資料範圍（Employees & Department Managers）

- **狀態**：已驗收並合併 `master`（PR #12，`497599c`；Living Spec，已對齊 `V5` RBAC 權限拆分）
- **對應分支**：`feat/004-employees`（已合併）
- **相關 ADR**：[ADR-002](../docs/project/adr/002-authentication-session-jdbc.md)、[ADR-003](../docs/project/adr/003-api-response-format.md)、[ADR-004](../docs/project/adr/004-db-schema-and-migration.md)、[ADR-005](../docs/project/adr/005-frontend-ui-and-error-handling.md)

---

## 一、功能目標與使用者故事（User Stories）
建立 StaffHub 員工主檔（`employees`）、組織多主管關聯（`department_managers`）與階層資料範圍（Data Scope）控管的完整前後端垂直切片：
- 身為 **已登入員工（具備 `employee:self`）**，我想要透過獨立的「個人資料（`/profile`）」頁面查看自己的員工基本資料、所屬組織單位、在職狀態與管轄單位（若擔任主管），以便確認個人人事資訊。
- 身為 **各級主管（具備 `employee:dept`）**，我想要查看自己所管轄組織單位及其底下所有子單位的員工清單與詳情（組長看全組、處長看全處含各組、老闆／副老闆看全公司），且無法越權查看非管轄部門員工。
- 身為 **具備 `employee:read` / `employee:write` 權限的人資人員（`HR_STAFF` / `HR_MANAGER`）**，我想要依關鍵字、所屬部門（含子單位）、在職狀態篩選並分頁查詢全公司員工清單，以及新增／編輯員工主檔、維護在職狀態（在職／留職停薪／離職）。
- 身為 **具備 `department:manage` 權限的人資主管（`HR_MANAGER`）**，我想要在組織架構頁（`/departments`）為各組織單位指派或解除多位正／副主管（`PRIMARY` / `DEPUTY`），並於停用部門時防止在職員工歸屬懸空。

---

## 二、明確不做的範圍（Non-Goals）
- **暫不做員工離職自動停用 `users` 帳號與踢除 Session**：離職與帳號停權牽涉跨模組生命週期連動，留待後續帳號管理規格一併規劃。
- **不做新增員工時同步建立 `users` 登入帳號**：本階段採 `userId` 選填，下拉選取既有未綁定 `users` 帳號（`/api/employees/available-users`）。
- **不做物理刪除（Hard Delete）**：員工一律以 `employment_status`（`ACTIVE` / `ON_LEAVE` / `RESIGNED`）管理生命週期（僅 `department_managers` 關聯紀錄允許於解除指派時移除）。
- **不做薪資、勞健保、考勤打卡與請假欄位**：依 [PRD.md](../docs/project/PRD.md) Global Non-Goals 執行。
- **不做批次匯入／匯出 Excel 或大頭貼檔案上傳**。
- **不直接回傳 `password_hash` 或帳號敏感欄位**：員工 DTO 與 `users` 安全欄位嚴格隔離。

---

## 三、角色權限矩陣（必填）

> **授權鐵律**：後端 `@PreAuthorize` 一律檢查功能權限碼（`PermissionCodes` 常數），**嚴禁寫死角色名稱**。現行 `V5` 字典中：`EMPLOYEE` 具 `employee:self`；`MANAGER` 具 `employee:self`、`employee:dept`；`HR_STAFF` 具 `employee:self`、`employee:read`、`employee:write`、`department:read`；`HR_MANAGER` 再多 `department:manage`；`IT_ADMIN` 僅具 `employee:self`、`system:admin`。

| 動作 / 端點 | `employee:self`（一般員工） | `employee:dept`（各級主管） | `employee:read`（全公司唯讀） | `employee:write`（全公司維護） | `department:manage`（組織管理） | 資料範圍限制（防 IDOR） |
| :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| `GET /api/employees/me`（查詢本人資料） | ✅ | ✅ | ✅ | ✅ | — | 強制依登入者 `user_id` 查詢，禁止帶入他人 ID；若尚未綁定員工主檔，回 `"01"` |
| `GET /api/employees`（分頁查詢員工清單） | ❌ (403) | ✅（管轄子樹） | ✅（全公司） | — | — | 若具 `employee:read` 可查全公司；否則具 `employee:dept` 者僅限「本人 ＋ 擔任主管之部門及其所有子孫部門」；兩者皆無回 `403` |
| `GET /api/employees/{id}`（查詢單一員工） | 僅本人 / ❌ (403) | 管轄子樹或本人 / ❌ (403) | ✅（全公司） | — | — | 非本人且不在管轄子樹內、亦無 `employee:read` 時一律回 `HTTP 403`，嚴防 IDOR |
| `POST /api/employees`（新增員工） | ❌ (403) | ❌ (403) | ❌ (403) | ✅ | — | `@PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).EMPLOYEE_WRITE)")` |
| `PUT /api/employees/{id}`（編輯員工資料） | ❌ (403) | ❌ (403) | ❌ (403) | ✅ | — | 同上，必帶 `version` 樂觀鎖 |
| `PATCH /api/employees/{id}/status`（變更在職狀態） | ❌ (403) | ❌ (403) | ❌ (403) | ✅ | — | 同上，必帶 `version` 樂觀鎖 |
| `GET /api/employees/available-users`（查未綁定帳號） | ❌ (403) | ❌ (403) | ❌ (403) | ✅ | — | 僅回傳 `{ id, username, status }`，嚴禁暴露 `password_hash` |
| `GET /api/departments/{id}/managers`（查詢部門主管） | ✅（僅限 `ACTIVE` 單位） | ✅（僅限 `ACTIVE` 單位） | ✅（具 `department:read` 含 `INACTIVE`） | — | ✅（含 `INACTIVE`） | 無 `department:read`/`department:manage` 者查 `INACTIVE` 單位一律回 `"01"`，與 `Spec-003` 一致 |
| `POST /api/departments/{id}/managers`（指派主管） | ❌ (403) | ❌ (403) | ❌ (403) | ❌ (403) | ✅ | 必具 `department:manage`；目標員工須為非離職狀態（`ACTIVE` / `ON_LEAVE`） |
| `DELETE /api/departments/{id}/managers/{employeeId}`（解除主管） | ❌ (403) | ❌ (403) | ❌ (403) | ❌ (403) | ✅ | 必具 `department:manage` |

---

## 四、業務規則與狀態機

### 4.1 員工欄位格式、預設前綴與唯一性規則
- **`employeeNo`（員工編號）**：
  - 必填、`trim()` 後轉大寫、長度 2～32 字元、僅允許大寫英數與 `-`、`_`（正則 `^[A-Z0-9][A-Z0-9_-]{1,31}$`）；全表唯一，重複時回 `"03"`。
  - **預設前綴規則**：前端開啟新增員工彈窗時，預設以台灣時間（`Asia/Taipei`）當天年月日帶入 **`EMP-yyyyMMdd-`**（例如 `EMP-20261220-`），使用者只需補上序號（如 `0001`）或依公司規則自行修改。
- **`fullName`（姓名）**：必填、`trim()` 後長度 1～100 字元。
- **`email`（公司信箱）**：必填、`trim()` 後轉小寫、合法 Email 格式、長度 ≤ 120 字元；全表唯一，重複時回 `"03"`。
- **`phone`（聯絡電話／分機）**：選填、`trim()` 後長度 ≤ 32 字元。
- **`jobTitle`（職稱）**：必填、`trim()` 後長度 1～64 字元（僅作業務顯示，不決定權限）。
- **`departmentId`（所屬組織單位）**：必填；新增或異動歸屬部門時，目標部門必須存在且狀態為 `ACTIVE`，否則回 `"03"`。
- **`userId`（綁定登入帳號）**：選填（允許先建員工主檔再開通帳號）；若有值，目標帳號必須存在於 `users` 且尚未被其他員工綁定（`UNIQUE`），重複綁定或查無帳號回 `"03"`。
- **`hireDate`（到職日期）**：必填，格式 `yyyy-MM-dd`（`LocalDate`）。
- **`resignDate`（離職日期）**：選填；若有值必須 `>= hireDate`，否則回 `"03"`；資料庫另設 `CHECK (resign_date IS NULL OR resign_date >= hireDate)` 雙重防護。

### 4.2 員工在職狀態機（`employment_status`）
- **狀態值**：`ACTIVE`（在職）、`ON_LEAVE`（留職停薪）、`RESIGNED`（離職）。
- **合法狀態轉換**：
  - `ACTIVE → ON_LEAVE`（留職停薪）：`resignDate` 必須為 `null`。
  - `ACTIVE → RESIGNED`（離職）：`resignDate` 必填且 `>= hireDate`。
  - `ON_LEAVE → ACTIVE`（復職）：`resignDate` 必須為 `null`。
  - `ON_LEAVE → RESIGNED`（離職）：`resignDate` 必填且 `>= hireDate`。
  - `RESIGNED → ACTIVE`（回任／誤標復原）：`resignDate` 清空為 `null`（必須由 `employee:write` 明確操作）。
- **同狀態重複轉換**：回 `"03"` 提示「該員工目前已處於該狀態」。

### 4.3 多主管指派規則（`department_managers`）
- 支援同一單位擁有多位主管（如 1 位 `PRIMARY` ＋ 多位 `DEPUTY`），以及同一位員工跨單位兼任主管。
- 複合唯一鍵 `(department_id, employee_id)`：同一員工不可重複指派於同一單位（重複時回 `"03"` 提示「該員工已是此單位的主管」）。
- **主管性質 `manager_type`**：`PRIMARY`（正主管）或 `DEPUTY`（副主管）；允許同單位調整已指派主管類型或直接解除後重派（或提供 `PUT` 更新 `managerType`）。
- **指派防呆**：
  - 目標部門必須存在且為 `ACTIVE`。
  - 目標員工必須存在且 `employment_status IN ('ACTIVE', 'ON_LEAVE')`（已離職員工禁止新指派為主管）。
- **員工離職聯動**：當員工狀態變更為 `RESIGNED` 時，於同一交易中檢核／自動解除其在 `department_managers` 的主管指派（或採阻擋提示先解除主管；本規格採**同一交易內自動清除該離職員工的主管指派紀錄**，避免離職後仍殘留幽靈主管與資料範圍）。

### 4.4 階層資料範圍（Data Scope）計算規則
- 當使用者具備 `employee:read` 時：**無範圍限制**（可查全公司）。
- 當使用者無 `employee:read` 但具備 `employee:dept` 時：
  1. 以登入者 `user_id` 查出對應 `employees.id`（若尚未綁定員工主檔，僅可看到空集合）。
  2. 查詢 `department_managers` 取得該員工擔任主管的 `department_id` 集合。
  3. 交由純 Java `DepartmentTreeResolver.collectSelfAndDescendantIds(...)` 展開上述部門及其**所有子孫部門 ID 集合**（支援防環）。
  4. 查詢時強制加上 `WHERE (e.department_id IN (<scopeDeptIds>) OR e.id = #{selfEmployeeId})`；若同時指定 `departmentId` 篩選條件，取交集（若所選部門不在管轄範圍內，清單回空頁 `[]`、單筆查詢回 `HTTP 403`）。
- 當使用者兩者皆無（僅具 `employee:self`）時：僅可透過 `/api/employees/me` 或 `/api/employees/{selfId}` 查詢本人。

### 4.5 併發控制與部門停用防呆連動
- **樂觀鎖（`version`）**：`PUT /api/employees/{id}` 與 `PATCH /api/employees/{id}/status` 強制於 SQL 檢核 `WHERE id = #{id} AND version = #{version}` 並遞增 `version + 1`；衝突時回 `"03"`。
- **部門停用防呆（銜接 `Spec-003` Non-Goals）**：於 `DepartmentService` 停用部門（`ACTIVE → INACTIVE`）前，新增檢查：
  1. 該部門不得存在 `employment_status IN ('ACTIVE', 'ON_LEAVE')` 的員工；若有，回 `"03"` 提示「該單位尚有在職或留職停薪員工，請先完成轉調或離職作業」。
  2. 該部門不得仍有 `department_managers` 主管指派紀錄；若有，回 `"03"` 提示「該單位尚有指派主管，請先解除主管指派」。

---

## 五、驗收標準（Acceptance Criteria）
- [x] **AC-1（個人資料 `/profile` 與 `/api/employees/me`）**：所有已登入且綁定員工主檔的使用者，可從側邊欄與右上角使用者選單進入 `/profile` 查看本人資料、所屬單位與擔任主管之單位清單；未綁定員工主檔之帳號回 `"01"` 並顯示友善空狀態。
- [x] **AC-2（員工編號預設前綴）**：前端新增員工彈窗開啟時，自動以台灣時間當日年月日預填 `EMP-yyyyMMdd-` 前綴，且後端接受合法自訂編號與正規化大寫。
- [x] **AC-3（管理端分頁篩選與 CRUD）**：具 `employee:read` 者可分頁查詢全公司員工清單（支援 `keyword`、`departmentId` ＋ `includeSubDepartments`、`employmentStatus`）；具 `employee:write` 者可完成新增（含 `userId` 選填綁定）、編輯、變更在職狀態，`version` 遞增且 `created_by` / `updated_by` 正確寫入。
- [x] **AC-4（多主管指派與離職自動解除）**：具 `department:manage` 者可在 `/departments` 檢視、指派多位 `PRIMARY` / `DEPUTY` 主管與解除主管；員工狀態改為 `RESIGNED` 時，同交易自動清除其 `department_managers` 紀錄。
- [x] **AC-5（階層 Data Scope 防越權 403）**：
  - 未登入存取 `/api/employees/**` 或 `/api/departments/*/managers` → `HTTP 401`。
  - **組長（`employee:dept`）** 僅能查到自己組內員工與本人，查他組員工 `GET /api/employees/{otherId}` → `HTTP 403`；**處長** 可查全處含底下各組，查他處員工 → `HTTP 403`；**老闆／副老闆** 可查全公司。
  - 一般員工（僅 `employee:self`）呼叫 `GET /api/employees` 或查他人 `GET /api/employees/{otherId}` → `HTTP 403`。
  - 無 `employee:write` 者呼叫新增／編輯／變更狀態／`available-users` → `HTTP 403`。
  - 無 `department:manage` 者呼叫指派／解除主管 → `HTTP 403`。
- [x] **AC-6（業務規則 `"03"` 與驗證 `"02"`）**：
  - `employeeNo` / `email` 重複、指向 `INACTIVE` 部門、重複綁定 `userId`、離職缺 `resignDate` 或 `resignDate < hireDate`、樂觀鎖衝突、重複指派同單位主管、指派已離職員工為主管、停用仍有員工或主管之部門 → `"03"`。
  - 缺必填、Email 格式錯誤、`employeeNo` 非法字元 → `HTTP 200` + `status = "02"` 含 `errors` 明細。
- [x] **AC-7（前端雙主題與測試回歸）**：
  - `/employees`（對具 `employee:read` 或 `employee:dept` 者可見，主管為唯讀模式）、`/profile`（所有已登入者可見）、`/departments`（右側詳情卡整合主管清單與指派／解除彈窗）於淺色／深色雙主題皆正常顯示。
  - `dev` Profile 種子資料涵蓋範例員工與多主管指派（例如總公司老闆＋副老闆、人資處處長、研發處組長）。
  - 後端真實 `staffhub_test` PostgreSQL 整合測試（含純 Java `DepartmentTreeResolver` 子孫收集測試）與前端單元測試全綠，Spotless / lint / type-check / build 全數通過。

---

## 六、設計與契約摘要（實作藍圖）

### 6.1 資料庫與 Flyway Migration（`V4__init_employees_and_managers.sql`）
依 [DATABASE.md](../docs/project/DATABASE.md#L128-L158) 一次建立兩張表：
1. **`employees`**：`id`、`employee_no`（UNIQUE）、`user_id`（NULL, UNIQUE, IDX）、`department_id`（IDX）、`full_name`、`email`（UNIQUE）、`phone`、`job_title`、`employment_status`（IDX, CHECK）、`hire_date`、`resign_date`（CHECK `>= hire_date`）、`version`、標準 4 稽核欄。
2. **`department_managers`**：`id`、`department_id`（IDX）、`employee_id`（IDX）、`manager_type`（`CHECK IN ('PRIMARY','DEPUTY')`）、複合唯一鍵 `uk_department_managers_dept_emp (department_id, employee_id)`、標準 4 稽核欄。

> 同步更新 [DATABASE.md](../docs/project/DATABASE.md) 第四節標註：`department_managers` 已併入 `V4__init_employees_and_managers.sql`（`Spec-004`）。

### 6.2 後端模組分層
- **`com.staffhub.common.dto.PageResponse<T>`**：共用分頁回應結構 `{ items, page, size, total, totalPages }`。
- **`com.staffhub.department`（擴充）**：
  - `DepartmentTreeResolver`：新增 `collectSelfAndDescendantIds(List<Department> flatList, Collection<Long> rootIds)`（純 Java 防環展開子樹）。
  - `DepartmentManager` Entity、`ManagerType` Enum（`PRIMARY` / `DEPUTY`）、`DepartmentManagerMapper`（＋ XML）、`DepartmentManagerService`、`DepartmentManagerController`。
  - `DepartmentService`：停用部門前檢核無 `ACTIVE` / `ON_LEAVE` 員工與無 `department_managers` 紀錄。
- **`com.staffhub.employee`（新增）**：
  - `EmployeeController`、`EmployeeService`（含 `EmployeeDataScopeService` 或內聚於 Service 之資料範圍解析邏輯）、`EmployeeMapper`（＋ XML，遵循多參數加 `@Param` 約束）。
  - `Employee` Entity、`EmploymentStatus` Enum、DTOs（`CreateEmployeeRequest`、`UpdateEmployeeRequest`、`UpdateEmployeeStatusRequest`、`EmployeeResponse`、`EmployeeListItemResponse`、`AvailableUserOptionResponse`、`ManagedDepartmentSummary`）。
  - `DevEmployeeDataSeeder`（`@Profile("dev")`，冪等寫入範例員工與多主管指派）。

### 6.3 REST API 契約（統一包裹於 `ApiResponse<T>`）

| Method & Path | Query / Body | Response `data` |
| :--- | :--- | :--- |
| `GET /api/employees/me` | — | `EmployeeResponse`（含 `managedDepartments`） |
| `GET /api/employees` | `?keyword=&departmentId=&includeSubDepartments=true&employmentStatus=&page=1&size=20` | `PageResponse<EmployeeListItemResponse>` |
| `GET /api/employees/{id}` | Path `id` | `EmployeeResponse` |
| `GET /api/employees/available-users` | — | `List<AvailableUserOptionResponse>` |
| `POST /api/employees` | `{ employeeNo, userId, departmentId, fullName, email, phone, jobTitle, hireDate }` | `EmployeeResponse` |
| `PUT /api/employees/{id}` | `{ employeeNo, userId, departmentId, fullName, email, phone, jobTitle, hireDate, version }` | `EmployeeResponse` |
| `PATCH /api/employees/{id}/status` | `{ employmentStatus, resignDate, version }` | `EmployeeResponse` |
| `GET /api/departments/{id}/managers` | Path `id` | `List<DepartmentManagerResponse>` |
| `POST /api/departments/{id}/managers` | `{ employeeId, managerType }` | `DepartmentManagerResponse` |
| `DELETE /api/departments/{id}/managers/{employeeId}` | Path `id`, `employeeId` | `Void` |

### 6.4 前端實作規劃（`staffhub-frontend/`）
- **API 模組**：`src/api/employees.ts`（含分頁型別與 7 個員工端點）、擴充 `src/api/departments.ts`（新增 3 個部門主管端點）。
- **路由與選單**：
  - `src/router/index.ts`：新增 `/employees`（`requiredAnyPermissions: [PERMISSION_CODES.EMPLOYEE_READ, PERMISSION_CODES.EMPLOYEE_DEPT]`）與 `/profile`（所有已登入者皆可進入）。
  - `src/components/layout/AppLayout.vue`：側邊欄啟用「員工管理」與「個人資料」，右上角使用者下拉選單新增「個人資料」跳轉至 `/profile`。
- **頁面與元件**：
  - `src/views/employees/ProfileView.vue`：個人資料卡、在職狀態與管轄單位清單。
  - `src/views/employees/EmployeeListView.vue`：篩選列、分頁表格；依 `employee:write` 決定是否顯示新增／編輯／狀態變更按鈕。
  - `src/views/employees/EmployeeFormDialog.vue`：新增時自動預填台灣時間 `EMP-yyyyMMdd-` 前綴，含部門下拉與選填未綁定帳號下拉。
  - `src/views/employees/EmployeeStatusDialog.vue`：狀態變更與離職日期輸入（提示離職將自動解除主管指派）。
  - `src/views/departments/DepartmentListView.vue`：右側詳情卡新增「單位主管」區塊，具 `department:manage` 者可指派或解除正／副主管。

---

## 七、變更紀錄
- **2026-12**：對齊 `V5` RBAC 權限拆分（將 `employee:manage` 拆為 `employee:read`／`employee:write`，區分 `HR_STAFF`／`HR_MANAGER`／`IT_ADMIN` 職責）並勾選已驗收項目。
