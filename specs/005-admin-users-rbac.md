# Spec-005：帳號開通、啟停與 RBAC 角色權限管理（`system:admin`）

- **狀態**：已完成實作與獨立審查（待 Gate 3 PR 合併）
- **對應分支**：`feat/005-admin-users-rbac`
- **風險分級**：**Tier 2（高風險加強）**（涉及認證帳號啟停、密碼重設、Session 即時失效、RBAC 權限異動與防系統鎖死）
- **相關 ADR**：[ADR-002](../docs/project/adr/002-authentication-session-jdbc.md)、[ADR-003](../docs/project/adr/003-api-response-format.md)、[ADR-004](../docs/project/adr/004-db-schema-and-migration.md)、[ADR-005](../docs/project/adr/005-frontend-ui-and-error-handling.md)

---

## 一、功能目標與使用者故事（User Stories）
補齊 StaffHub 系統管理員（`system:admin`）所需的帳號生命週期與 RBAC 角色權限維護閉環（復用 `V2__init_auth_rbac.sql` 既有 5 表與 `SessionTerminationService`，**無需新增 Flyway Migration**）：
- 身為 **系統管理員（`system:admin`）**，我想要查詢全系統登入帳號清單並開通新帳號（可選擇直接綁定既有未綁定員工主檔 `employees`），以便新進人員能登入系統。
- 身為 **系統管理員（`system:admin`）**，我想要停用、鎖定、啟用／解鎖帳號或重設密碼，並確保停用／鎖定／重設密碼後該帳號所有活躍 Session 立即失效，以便即時控管資安風險。
- 身為 **系統管理員（`system:admin`）**，我想要指派帳號的角色（`user_roles`）並調整角色的功能權限碼矩陣（`role_permissions`），同時具備「防系統鎖死」護欄（不得停用／拔除最後一位有效 `ADMIN` 或移除 `ADMIN` 的 `system:admin` 權限），以便彈性維護 RBAC 授權。

---

## 二、明確不做的範圍（Non-Goals）
- **不做物理刪除帳號（Hard Delete）**：一律採 `ACTIVE` / `DISABLED` / `LOCKED` 狀態控管。
- **不做新增／刪除自訂角色或 `permissions` 權限碼字典**：維持 `V2` 既定 4 角色（`EMPLOYEE`、`MANAGER`、`HR`、`ADMIN`）與 5 個後端綁定之功能權限碼。
- **不做使用者自助修改密碼或忘記密碼寄信流程**（無外部 Email 服務）。
- **不做登入失敗自動鎖定計數器**：本階段僅提供管理員手動 `LOCKED` ↔ `ACTIVE` 切換。
- **不做獨立操作稽核日誌查詢頁面**：異動時更新 `updated_at` / `updated_by` 並輸出結構化日誌（嚴禁記錄明文密碼或 `passwordHash`）。

---

## 三、角色權限矩陣（必填）

> **授權鐵律**：本 Spec 所有端點一律於 Controller 層以 `@PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).SYSTEM_ADMIN)")` 控管，**嚴禁寫死角色名稱**。未登入回 **HTTP 401**；無 `system:admin` 權限回 **HTTP 403**。

| 動作 / 端點 | 無 `system:admin` 權限者 | 具 `system:admin` 權限者 | 防護 / 副作用 |
| :--- | :---: | :---: | :--- |
| `GET /api/admin/users`（分頁清單） | ❌ (403) | ✅ | 嚴禁回傳 `passwordHash` |
| `GET /api/admin/users/{id}`（帳號詳情） | ❌ (403) | ✅ | 含角色與關聯員工摘要（無密碼） |
| `POST /api/admin/users`（開通新帳號） | ❌ (403) | ✅ | BCrypt 雜湊密碼；可選綁定未綁定員工 |
| `PATCH /api/admin/users/{id}/status`（啟停／解鎖） | ❌ (403) | ✅ | 必帶 `version`；禁停用自身與最後有效 `ADMIN`；非 `ACTIVE` 立即踢除 Session |
| `PUT /api/admin/users/{id}/roles`（指派角色） | ❌ (403) | ✅ | 必帶 `version`；禁拔除最後有效 `ADMIN`；異動後立即踢除 Session |
| `PATCH /api/admin/users/{id}/password`（重設密碼） | ❌ (403) | ✅ | 必帶 `version`；BCrypt 雜湊；重設後立即踢除 Session |
| `GET /api/admin/roles`（角色與權限矩陣） | ❌ (403) | ✅ | 列出所有角色與各自目前綁定權限碼 |
| `GET /api/admin/permissions`（權限碼字典） | ❌ (403) | ✅ | 供前端矩陣顯示與勾選 |
| `PUT /api/admin/roles/{id}/permissions`（更新角色權限） | ❌ (403) | ✅ | 禁移除 `ADMIN` 之 `system:admin`；異動後踢除持有該角色帳號之活躍 Session |

---

## 四、業務規則與安全護欄

### 4.1 帳號開通與密碼規則
- **`username`**：必填、`trim()` 後長度 3～64 字元，**開通時嚴格限制小寫英數字、`.`、`-`、`_`**（正則 `^[a-z0-9][a-z0-9._-]{2,63}$`），前後端皆直接拒絕大寫（不靜默轉換）；全表唯一（沿用 `V2` `uk_users_username`），重複回 `"03"`。
- **登入頁 `username` 體驗**：前端登入輸入框在輸入／貼上時**即時轉為小寫顯示**（所見即所得且相容手機鍵盤自動首字大寫）；後端登入驗證統一先 `trim().toLowerCase(Locale.ROOT)`，確保 `SessionTerminationService` 的 `principalName` 永遠一致。
- **`initialPassword` / `newPassword`**：必填、長度 8～72 字元（符合 BCrypt 上限且具基本強度）、禁止全空白；後端一律以既有 `PasswordEncoder`（BCrypt）雜湊後儲存，**DTO、日誌與回應皆嚴禁出現明文或雜湊值**。
- **`roleCodes`**：必填且至少 1 個，全部代碼必須存在於 `roles` 資料表；否則回 `"03"`。
- **`employeeId`（選填）**：開通帳號時可同時指定尚未綁定帳號（`employees.user_id IS NULL`）且存在的員工；若員工不存在或已綁定其他帳號則回 `"03"`。建立帳號與更新 `employees.user_id` 須於同一交易內完成（遵循 `ADR-004` 無物理外鍵護欄）。

### 4.2 帳號狀態機與防鎖死護欄（`ACTIVE` / `DISABLED` / `LOCKED`）
- 支援管理員在 `ACTIVE`、`DISABLED`、`LOCKED` 間切換（如停用 `ACTIVE → DISABLED`、啟用 `DISABLED → ACTIVE`、鎖定 `ACTIVE → LOCKED`、解鎖 `LOCKED → ACTIVE`）。
- **禁止自鎖／自停**：管理員不可將**自身當前登入帳號**設為 `DISABLED` 或 `LOCKED`（回 `"03"`）。
- **防最後一位有效 `ADMIN` 鎖死**：
  1. 狀態變更為 `DISABLED` / `LOCKED` 時，若目標帳號持有 `ADMIN` 角色，且系統目前「狀態為 `ACTIVE` 且持有 `ADMIN` 角色」的帳號數 `<= 1`，一律拒絕並回 `"03"`。
  2. 指派角色（`PUT /api/admin/users/{id}/roles`）時，若原本持有 `ADMIN` 且新角色集合不含 `ADMIN`，同樣檢核剩餘有效 `ADMIN` 數不可歸零（回 `"03"`）。
- **樂觀鎖**：狀態變更、角色指派、重設密碼皆必帶 `version`，版本不符回 `"03"`。

### 4.3 角色權限碼維護護欄（`role_permissions`）
- 更新角色權限時，傳入之 `permissionCodes` 必須全部存在於 `permissions` 表。
- **防系統鎖死**：若目標角色代碼為 `ADMIN`，新的 `permissionCodes` **必須包含 `system:admin`**，否則拒回 `"03"`。
- **Session 即時失效原則**：
  - 帳號轉為 `DISABLED` / `LOCKED` → 呼叫 `SessionTerminationService.invalidateAllSessions(username)`。
  - 帳號重設密碼 → 呼叫 `SessionTerminationService.invalidateAllSessions(username)`。
  - 帳號角色異動 → 呼叫 `SessionTerminationService.invalidateAllSessions(username)`（重新登入以載入最新權限）。
  - 角色權限矩陣異動 → 查出所有持有該角色之帳號並逐一呼叫 `SessionTerminationService.invalidateAllSessions(username)`。
  - 註：`SessionTerminationService.invalidateAllSessions` **統一於資料庫異動成功後（或同一服務交易結尾）執行**，確保新 Session 不會讀到舊授權。

---

## 五、驗收標準（Acceptance Criteria）
- [x] **AC-1（未登入 401 與非管理員 403）**：未登入呼叫任何 `/api/admin/**` 回 HTTP 401；僅有 `EMPLOYEE` / `MANAGER` / `HR`（無 `system:admin`）帳號呼叫回 HTTP 403。
- [x] **AC-2（開通帳號與綁定員工）**：`system:admin` 可成功開通新帳號、指定角色並選填綁定未綁定員工；新帳號立即可登入且 `/api/auth/me` 回傳正確角色與權限碼；回應與清單皆無 `passwordHash`；重複 `username` 或重複綁定員工皆回 `"03"`。
- [x] **AC-3（啟停／鎖定與 Session 即時失效）**：目標帳號已登入持有有效 Session Cookie 時，管理員將其設為 `DISABLED` 或 `LOCKED` 後，目標帳號再次呼叫 `/api/auth/me` 回 HTTP 401，且重新登入失敗。
- [x] **AC-4（重設密碼與 Session 即時失效）**：管理員重設密碼後，目標帳號原有 Session 立即失效，舊密碼無法登入，新密碼可正常登入。
- [x] **AC-5（防最後有效 ADMIN 鎖死與防自停）**：僅存 1 位有效 `ADMIN` 時，嘗試停用、鎖定該帳號，或拔除其 `ADMIN` 角色，或嘗試移除 `ADMIN` 角色之 `system:admin` 權限碼，一律回 `"03"`；管理員嘗試停用自身亦回 `"03"`。
- [x] **AC-6（角色權限矩陣即時生效）**：更新某角色權限碼（例如替 `MANAGER` 新增或移除某權限碼）後，持有該角色之使用者活躍 Session 立即失效，重新登入後權限碼清單反映最新設定。
- [x] **AC-7（樂觀鎖）**：`version` 過期時，狀態變更、角色指派、重設密碼皆回 `"03"`。
- [x] **AC-8（前端整合）**：新增 `/admin/users`（帳號清單、開通、啟停／解鎖、角色指派、重設密碼 Dialog）與 `/admin/roles`（角色權限勾選矩陣），`AppLayout` 側邊欄僅對 `system:admin` 顯示；前端 `type-check`、`lint`、`test:unit`、`build` 全綠。

---

## 六、設計與契約摘要（實作藍圖）

### 6.1 資料庫
- **無新增 Flyway Migration**，直接沿用 `V2__init_auth_rbac.sql` 之 `users`、`roles`、`permissions`、`user_roles`、`role_permissions` 與 `V4` 之 `employees.user_id`。

### 6.2 後端模組規劃（擴充 `com.staffhub.auth`）
- 沿用 `com.staffhub.auth` 既有分層（不另開重複 package）：
  - `controller/`：`AdminUserController`（`/api/admin/users/**`）、`AdminRoleController`（`/api/admin/roles/**`、`/api/admin/permissions`）
  - `service/`：`AdminUserService`、`AdminRoleService`（皆復用 `SessionTerminationService`、`PasswordEncoder`、`EmployeeMapper` 既有能力）
  - `mapper/`：擴充 `UserMapper`、`RoleMapper`（及對應 XML）支援分頁查詢、狀態／密碼／`version` 更新、`user_roles` 與 `role_permissions` 整批取代
  - `dto/`：新增對應 Request / Response Records（**嚴格 DTO 隔離，絕不包含 `passwordHash`**）

### 6.3 REST API 契約（統一包裹於 `ApiResponse<T>`）
- `GET /api/admin/users?keyword=&status=&roleCode=&page=1&size=20` → `PageResponse<AdminUserListItemResponse>`
- `GET /api/admin/users/{id}` → `AdminUserDetailResponse`
- `POST /api/admin/users` → `AdminUserDetailResponse`（Body：`username`, `initialPassword`, `roleCodes`, `employeeId?`）
- `PATCH /api/admin/users/{id}/status` → `AdminUserDetailResponse`（Body：`status`, `version`）
- `PUT /api/admin/users/{id}/roles` → `AdminUserDetailResponse`（Body：`roleCodes`, `version`）
- `PATCH /api/admin/users/{id}/password` → `AdminUserDetailResponse`（Body：`newPassword`, `version`）
- `GET /api/admin/roles` → `List<RoleWithPermissionsResponse>`
- `GET /api/admin/permissions` → `List<PermissionItemResponse>`
- `PUT /api/admin/roles/{id}/permissions` → `RoleWithPermissionsResponse`（Body：`permissionCodes`）

### 6.4 前端實作規劃（`staffhub-frontend/`）
- API 模組：`src/api/admin.ts`
- 路由（`meta: { requiresAuth: true, requiredAnyPermissions: [PERMISSION_CODES.SYSTEM_ADMIN] }`）：
  - `/admin/users`：`src/views/admin/UserListView.vue` ＋ `UserCreateDialog.vue` ＋ `UserRolesDialog.vue` ＋ `UserResetPasswordDialog.vue`
  - `/admin/roles`：`src/views/admin/RolePermissionView.vue`
- 導覽（`AppLayout.vue`）：啟用既有「角色與權限」（連至 `/admin/roles`）並新增「帳號管理」（連至 `/admin/users`）。
- 登入頁微調：`src/views/LoginView.vue` 帳號輸入框於輸入／貼上時即時轉為小寫顯示（`username` 規則對齊開通頁）。
