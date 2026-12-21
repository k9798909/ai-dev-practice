# Spec-005：系統參數維護（字典表）與角色／權限 Metadata 同步

- **狀態**：已完成實作與獨立審查（分支 `feat/005-system-params`，待開 PR 合併）
- **對應分支**：`feat/005-system-params`
- **風險分級**：**Tier 1（標準）**（涉及系統設定管理端點，需嚴格把關 `system:admin` 授權與 `is_system` 防誤刪）
- **相關 ADR**：[ADR-002](../docs/project/adr/002-authentication-session-jdbc.md)、[ADR-003](../docs/project/adr/003-api-response-format.md)、[ADR-004](../docs/project/adr/004-db-schema-and-migration.md)、[ADR-005](../docs/project/adr/005-frontend-ui-and-error-handling.md)

---

## 一、功能目標與使用者故事（User Stories）

解決前端散落 Hardcode 顯示文案（例如 [HomeView.vue](../staffhub-frontend/src/views/HomeView.vue) 寫死 `ROLE_LABELS`、`CAPABILITY_ITEMS`）與後續功能下拉選項無法隨後端同步更新的問題：
- 身為 **已登入員工（任何角色）**，我想要前端在登入後向後端取得最新的**角色／權限中文說明**與**系統參數字典**，確保畫面文字與後端資料庫保持一致，不再因前後端不同步顯示過時名稱。
- 身為 **系統管理員（`system:admin`）**，我想要在後台維護通用系統參數（查詢、新增、編輯顯示名稱／排序／啟停／說明），並受到核心參數保護（`is_system = true` 不可刪除或更改鍵值），以便安全調整業務字典而不必重新部署程式碼。

## 二、明確不做的範圍（Non-Goals）

- **不將 `permissions` 或 `roles` 搬進 `sys_params`**：角色與權限本來就在既有 `roles`、`permissions` 表，改由輕量 Metadata API 直接同步回傳，避免雙份資料來源。
- **不允許透過參數維護頁面修改或刪除程式綁定的核心代碼**（如 `PERMISSION_CODES`、`USER_STATUS` 狀態機邏輯鍵值）。
- **不做參數歷史版本稽核查詢頁**（僅保留 `version` 樂觀鎖與 `created_at/by`、`updated_at/by` 稽核欄）。
- **不做多語系（i18n）欄位拆分**：維持單一繁體中文 `param_label` / `description`。
- **不做物理刪除系統保護參數**（`is_system = true` 僅允許調整 `param_label`、`sort_order`、`description`；若為非系統參數才允許停用或刪除）。

## 三、角色權限矩陣（必填）

> **授權鐵律**：管理端點一律於 Controller 層以 `@PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).SYSTEM_ADMIN)")` 把關；未登入回 **HTTP 401**，無 `system:admin` 權限回 **HTTP 403**。

| 動作 / 端點 | 未登入 | 一般已登入者 | `IT_ADMIN`（`system:admin`） | 說明 |
| :--- | :---: | :---: | :---: | :--- |
| `GET /api/auth/metadata` | ❌ (401) | ✅ | ✅ | 取得所有角色與權限的 `code`、`name`、`description`（不含敏感資料，供 `HomeView` 等頁面同步顯示） |
| `GET /api/params?groups=a,b` | ❌ (401) | ✅ | ✅ | 僅回傳 `enabled = true` 的字典項目，依 `sort_order ASC, id ASC` 排序，供前端下拉與標籤共用 |
| `GET /api/admin/params`（含篩選／分頁） | ❌ (401) | ❌ (403) | ✅ | 查詢全部參數（含已停用與 `is_system` 項目） |
| `GET /api/admin/params/groups` | ❌ (401) | ❌ (403) | ✅ | 取得目前既有 `group_code` 清單供管理頁篩選 |
| `POST /api/admin/params` | ❌ (401) | ❌ (403) | ✅ | 新增參數（`is_system` 由後端強制設為 `false`） |
| `PUT /api/admin/params/{id}` | ❌ (401) | ❌ (403) | ✅ | 編輯參數（必帶 `version` 樂觀鎖；`is_system = true` 不可改 `group_code`、`param_key`、`enabled`） |
| `PATCH /api/admin/params/{id}/status` | ❌ (401) | ❌ (403) | ✅ | 啟用／停用參數（必帶 `version`；`is_system = true` 禁止停用） |
| `DELETE /api/admin/params/{id}` | ❌ (401) | ❌ (403) | ✅ | 刪除參數（僅限 `is_system = false`） |

## 四、業務規則

1. **鍵值格式與唯一性**：
   - `group_code`：必填、長度 2～64，限小寫英數字、`_`、`-`（`^[a-z0-9][a-z0-9_-]{1,63}$`）。
   - `param_key`：必填、長度 1～64，限英數字、`_`、`-`、`.`（`^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$`）。
   - 同一個 `group_code` 下 `param_key` 唯一（`UNIQUE (group_code, param_key)`），重複回 `HTTP 200` ＋ `status = "03"`。
2. **系統保護規則（`is_system = true`）**：
   - Flyway `V6` 預置的系統基礎字典（如 `user_status`、`employee_status`、`department_level`、`department_status`）標記 `is_system = true`。
   - 透過 API 新增的參數後端強制 `is_system = false`（忽略前端傳入）。
   - 對 `is_system = true` 的資料：
     - 允許修改 `param_label`、`sort_order`、`description`。
     - 禁止修改 `group_code`、`param_key`、禁止停用（`enabled = false`）、禁止刪除（一律回 `"03"`）。
3. **樂觀鎖**：
   - 更新、啟停切換皆必帶 `version`，版本不符回 `HTTP 200` ＋ `status = "03"`。
4. **前端快取與同步**：
   - 新增 Pinia store（如 `src/stores/metadata.ts`）或擴充既有機制：
     - 登入後按需快取 `/api/auth/metadata`（角色／權限中文說明）與 `/api/params?groups=...`。
     - `HomeView.vue` 移除硬編碼 `ROLE_LABELS` 與 `CAPABILITY_ITEMS`，改讀後端 `/api/auth/metadata`（並保留合理 fallback：`code` 本身）。
     - 管理員在 `/admin/params` 異動後，重新整理對應字典快取，確保即時反映。
5. **SQL 與資安**：
   - MyBatis 100% 使用 `#{param}`，嚴禁 `${param}`。
   - `/api/auth/metadata` 僅回傳 `code`、`name`、`description` 非機密字典，不暴露任何帳號或內部 ID 細節。

## 五、驗收標準（Acceptance Criteria）

- [ ] **AC-1（Flyway V6 建表與種子）**：`V6__init_sys_params.sql` 成功執行，建立 `sys_params` 與索引，並預置初始 `is_system = true` 基礎字典（`user_status`、`employee_status`、`department_level`、`department_status`）。
- [ ] **AC-2（Metadata 同步與移除 `HomeView` Hardcode）**：已登入呼叫 `GET /api/auth/metadata` 回傳全部 5 角色與 7 權限碼之 `code`/`name`/`description`；`HomeView.vue` 不再寫死 `ROLE_LABELS` 與 `CAPABILITY_ITEMS`，且變更 DB 中的角色／權限名稱後重新載入頁面即同步顯示新名稱。
- [ ] **AC-3（公開字典查詢）**：已登入呼叫 `GET /api/params?groups=employee_status` 回傳僅 `enabled = true` 的項目並依 `sort_order` 排序；未登入回 `HTTP 401`。
- [ ] **AC-4（管理端 CRUD 與樂觀鎖）**：`IT_ADMIN` 可正常新增、編輯、啟停、刪除自訂參數；`group_code + param_key` 重複回 `"03"`；`version` 過期回 `"03"`。
- [ ] **AC-5（`is_system` 保護）**：對 `is_system = true` 參數嘗試改 `param_key`、停用或刪除，一律回 `"03"`；但可成功更新 `param_label` 與 `description`。
- [ ] **AC-6（權限把關）**：未登入呼叫 `/api/admin/params/**` 回 `HTTP 401`；非 `system:admin`（如 `EMPLOYEE`、`HR_MANAGER`）呼叫 `/api/admin/params/**` 一律回 `HTTP 403`。
- [ ] **AC-7（前端與驗證）**：新增 `/admin/params` 管理頁（篩選群組、關鍵字、新增／編輯／啟停／刪除，系統參數隱藏刪除與停用按鈕並顯示鎖定提示）；前後端驗證全綠（含 `spotless:check`、`type-check`、`lint`、`test:unit`、`build`）。

## 六、設計與契約摘要（實作藍圖）

### 6.1 資料表：`V6__init_sys_params.sql`
遵循 `ADR-004`（無物理 FK、必備稽核欄、`COMMENT ON TABLE/COLUMN`）：
- `sys_params`：
  - `id BIGSERIAL PRIMARY KEY`
  - `group_code VARCHAR(64) NOT NULL`
  - `param_key VARCHAR(64) NOT NULL`
  - `param_label VARCHAR(120) NOT NULL`
  - `sort_order INTEGER NOT NULL DEFAULT 0`
  - `enabled BOOLEAN NOT NULL DEFAULT TRUE`
  - `is_system BOOLEAN NOT NULL DEFAULT FALSE`
  - `description VARCHAR(255)`
  - `version INTEGER NOT NULL DEFAULT 0`
  - `created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - `created_by VARCHAR(64)`
  - `updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - `updated_by VARCHAR(64)`
- 約束與索引：
  - `UNIQUE (group_code, param_key)`（命名 `uk_sys_params_group_key`）
  - `CREATE INDEX idx_sys_params_group_enabled_sort ON sys_params (group_code, enabled, sort_order)`

### 6.2 API 契約（`ApiResponse<T>`）
- `GET /api/auth/metadata` → `{ roles: [{ code, name, description? }], permissions: [{ code, name, description }] }`
- `GET /api/params?groups=a,b` → `Map<String, List<ParamOptionResponse>>`（`{ key, label, sortOrder }`）
- `GET /api/admin/params?groupCode=&keyword=&enabled=&page=1&size=20` → `PageResponse<SysParamResponse>`
- `GET /api/admin/params/groups` → `List<String>`
- `POST /api/admin/params` → `SysParamResponse`（Body：`groupCode, paramKey, paramLabel, sortOrder, description`）
- `PUT /api/admin/params/{id}` → `SysParamResponse`（Body：`groupCode, paramKey, paramLabel, sortOrder, description, version`）
- `PATCH /api/admin/params/{id}/status` → `SysParamResponse`（Body：`enabled, version`）
- `DELETE /api/admin/params/{id}` → `null`

### 6.3 後端與前端模組建議
- **後端**：
  - 擴充 `com.staffhub.auth`：新增 `GET /api/auth/metadata`（復用 `RoleMapper`，零破壞既有 `CurrentUserResponse`）。
  - 新增 `com.staffhub.system`（或 `com.staffhub.param`）：`SysParamController`、`AdminSysParamController`、`SysParamService`、`SysParamMapper` ＋ XML、DTOs。
- **前端**：
  - `src/api/params.ts`（含 `fetchAuthMetadata`、`fetchParamOptions`、管理端 CRUD API）
  - `src/stores/metadata.ts`（快取角色／權限說明與常用參數字典）
  - 重構 `src/views/HomeView.vue` 移除 `ROLE_LABELS` 與 `CAPABILITY_ITEMS` Hardcode
  - 新增 `/admin/params` → `src/views/admin/ParamListView.vue` ＋ `ParamFormDialog.vue`
  - 暫時於 `AppLayout.vue` 補上「參數維護」連結（待 `Spec-006` MenuTree 完成後統一改由 DB 驅動）
