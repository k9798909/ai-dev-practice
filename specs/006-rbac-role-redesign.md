# Spec-006：RBAC 角色重構與職責分離（`IT_ADMIN`／`HR_STAFF`／`HR_MANAGER`）

- **狀態**：已完成實作與 Tier 2 審查（`feat/006-rbac-role-redesign`，待開 PR 合併）
- **對應分支**：`feat/006-rbac-role-redesign`
- **相關 ADR**：`docs/project/adr/002-authentication-session-jdbc.md`、`docs/project/adr/003-api-response-format.md`、`docs/project/adr/004-db-schema-and-migration.md`

---

## 一、功能目標與使用者故事（User Stories）

修正目前角色模型將「老闆」、「系統管理員（IT）」與「人資主管／專員」混在一起的問題，在不改動既有資料表結構的前提下，落實**職責分離（Separation of Duties）**與**最小權限原則**：

- 身為 **老闆／副老闆**，我只需要以 `EMPLOYEE` + `MANAGER`（掛載於 `HQ` 總公司）檢視全公司員工資料，不需要也不應持有系統管理員（`ADMIN`）帳號。
- 身為 **IT 系統管理員（`IT_ADMIN`）**，我專責系統帳號開通／啟停／重設密碼與 RBAC 角色權限設定，**不具備**人事主檔編修與組織部門異動權限。
- 身為 **人資專員（`HR_STAFF`）**，我能查詢全公司組織架構與員工主檔、並維護一般員工基本資料，但**不可**異動組織部門結構或指派／解除部門主管。
- 身為 **人資主管（`HR_MANAGER`）**，我除了具備人資專員能力，還能維護組織部門架構（新增／編輯／啟停）與指派／解除部門主管；若需管理人資處團隊成員範圍，可再疊加 `MANAGER` 角色並掛載於 `HR-DIV`。

---

## 二、明確不做的範圍（Non-Goals）

- **不新增** `IT_SUPPORT`（一線客服）或 `SUPER_ADMIN` 角色（留待未來規模擴大時擴充）。
- **不新增** `EXECUTIVE`（高階主管）專屬角色或簽核流程（老闆先單純以掛於 `HQ` 的 `MANAGER` 實現全公司唯讀）。
- **不修改** 既有 Flyway `V2__init_auth_rbac.sql`（嚴禁破壞既有 Migration checksum；一律以新增 `V5` Migration 執行資料字典重構）。
- **不變更** 認證機制（Session Cookie ＋ SPA CSRF）與 `ApiResponse` 五欄位格式。
- **不新增** 薪資、請假簽核、稽核日誌查詢頁面。
- **保留** 權限碼 `system:admin` 名稱不變（權限碼描述「能力」而非「角色名稱」）。

---

## 三、角色與權限矩陣

### 3.1 角色權限總表（5 角色 × 7 權限碼）

| 權限碼（`permissions.code`） | 說明 | `EMPLOYEE` | `MANAGER` | `HR_STAFF` | `HR_MANAGER` | `IT_ADMIN` |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: |
| `employee:self` | 個人自助查詢本人資料與在職狀態 | ✅ | ✅ | ✅ | ✅ | ✅ |
| `employee:dept` | 主管檢視管轄組織子樹員工清單與詳情 | | ✅ | | *(可疊加 `MANAGER`)* | |
| `employee:read` | 檢視全公司員工主檔（唯讀） | | | ✅ | ✅ | |
| `employee:write` | 新增／編輯全公司員工主檔與在職狀態變更（含離職／復職） | | | ✅ | ✅ | |
| `department:read` | 檢視全公司組織架構（含已停用部門選項） | | | ✅ | ✅ | |
| `department:manage` | 新增／編輯／啟停組織部門與指派／解除部門主管 | | | ❌ | ✅ | |
| `system:admin` | 帳號開通／啟停／重設密碼與 RBAC 角色權限管理 | | | ❌ | ❌ | ✅ |

> **說明**：
> - `users` ↔ `roles` 已是多對多（`user_roles`），同一位員工可同時擁有多個角色（例如：人資處長 = `EMPLOYEE` + `HR_MANAGER` + `MANAGER`；一般老闆 = `EMPLOYEE` + `MANAGER` 掛於 `HQ`）。
> - `IT_ADMIN` 開通新帳號並綁定員工時，沿用既有 `/api/admin/users/available-employees`（`system:admin` 權限），**不需要** `employee:read` 或 `employee:write`。

### 3.2 API 端點授權對照

| 動作 / 端點 | 所需權限碼 | 資料範圍 / 限制 |
| :--- | :--- | :--- |
| `GET /api/employees/me` | 已登入（`employee:self`） | 僅本人 |
| `GET /api/employees`、`GET /api/employees/{id}` | `employee:read` 或 `employee:dept` | 具 `employee:read` 看全公司；僅具 `employee:dept` 限本人＋管轄子樹（越權 403） |
| `POST /api/employees`、`PUT /api/employees/{id}`、`PATCH /api/employees/{id}/status` | `employee:write` | 全公司員工主檔與在職狀態（含 `HR_STAFF` 與 `HR_MANAGER`） |
| `GET /api/departments`、`GET /api/departments/{id}`、`GET /api/departments/{id}/managers` | 已登入 | 一般員工／主管僅可見 `ACTIVE` 部門；具 `department:read` 或 `department:manage` 可查含停用部門 |
| `POST/PUT/PATCH /api/departments/**`、`POST/DELETE /api/departments/{id}/managers/**` | `department:manage` | 僅 `HR_MANAGER` |
| `/api/admin/users/**`、`/api/admin/roles/**` | `system:admin` | 僅 `IT_ADMIN`（保護最後一位有效 `IT_ADMIN`） |

---

## 四、業務規則

### 4.1 明確業務規則
1. **職責分離（SoD）**：`IT_ADMIN` 預設僅綁定 `employee:self` 與 `system:admin`，**移除** `employee:dept`、`employee:read`、`employee:write`、`department:read`、`department:manage`。
2. **權限碼拆分（取代舊 `employee:manage`）**：
   - 新增 `employee:read`、`employee:write`、`department:read`。
   - **停用並移除** 舊權限碼 `employee:manage`（於 `V5` Migration 中清理 `role_permissions` 與 `permissions` 舊紀錄，避免字典殘留）。
   - 保留 `employee:self`、`employee:dept`、`department:manage`、`system:admin`。
3. **角色更名與拆分**：
   - `ADMIN` → **`IT_ADMIN`**（「資訊系統管理員」）：保留既有 `id` 與 `user_roles` 關聯（採 `UPDATE roles SET code = 'IT_ADMIN', ... WHERE code = 'ADMIN'`，避免既有帳號掉權限）。
   - `HR` → **`HR_STAFF`**（「人資專員」）：保留既有 `id` 與 `user_roles` 關聯（採 `UPDATE roles SET code = 'HR_STAFF', ... WHERE code = 'HR'`）。
   - 新增 **`HR_MANAGER`**（「人資主管」）：擁有 `employee:self`、`employee:read`、`employee:write`、`department:read`、`department:manage`。
4. **防系統鎖死護欄更新**：
   - `AdminUserService` 與 `AdminRoleService` 中原保護最後一位有效 `ADMIN` 的邏輯與 `FOR UPDATE` 鎖，全面改為保護 **`IT_ADMIN`**。
   - `IT_ADMIN` 角色仍強制鎖定不可移除 `system:admin` 權限碼（前後端雙重防呆）。
5. **開發環境種子資料（`dev` Profile）拆分**：
   - `DevDataSeeder` 帳號改為：`it-admin`（`IT_ADMIN`）、`boss`（`MANAGER`）、`hr-manager`（`HR_MANAGER` + `MANAGER`）、`hr-staff`（`HR_STAFF`）、`manager`（`MANAGER`）、`employee`（`EMPLOYEE`）。（皆預設疊加或依既有單一角色機制決定是否一併補上 `EMPLOYEE`）
   - `DevEmployeeDataSeeder`：
     - 「林志豪／老闆」改綁定 **`boss`** 帳號，掛載 `HQ` 總公司 `PRIMARY` 主管（**不再綁定 `admin`**）。
     - 新增「資訊管理員」範例員工（掛於資訊相關部門或 `HQ`）綁定 **`it-admin`** 帳號，**不掛載任何組織主管**。
     - 「王雅婷／處長」改綁定 **`hr-manager`** 帳號，掛載 `HR-DIV` `PRIMARY` 主管。
     - 可選新增一位「人資專員」範例員工綁定 **`hr-staff`** 帳號（不掛載主管）。
   - *註*：若本機舊 DB 已存在舊 `admin` / `hr` 測試帳號，種子初始化器應維持冪等，並在文件說明重置方式（`docker compose down -v && docker compose up -d --wait`）。

### 4.2 已拍板決策
- **Q1｜員工在職狀態變更（如離職／復職 `PATCH /api/employees/{id}/status`）**：**已定案（選項 A）** — 歸入 `employee:write`，`HR_STAFF` 與 `HR_MANAGER` 皆可操作。

---

## 五、驗收標準（Acceptance Criteria）

- [ ] **AC-1（Flyway V5 無痛升級）**：於已執行 `V1`～`V4` 的資料庫啟動後，`V5` Migration 成功執行：`roles` 包含 `EMPLOYEE`、`MANAGER`、`HR_STAFF`、`HR_MANAGER`、`IT_ADMIN`（無舊 `ADMIN`／`HR`），`permissions` 包含 7 個新權限碼（無舊 `employee:manage`），`role_permissions` 完全符合第三節矩陣，既有 `user_roles` 關聯不遺失。
- [ ] **AC-2（職責分離 — `IT_ADMIN`）**：`it-admin` 登入後可正常操作 `/api/admin/users/**` 與 `/api/admin/roles/**`（含 `/api/admin/users/available-employees`）；存取 `POST/PUT /api/employees`、`POST/PUT/PATCH /api/departments/**` 一律回傳 **HTTP 403**。
- [ ] **AC-3（老闆去 `ADMIN` 化）**：`boss`（僅 `EMPLOYEE` + `MANAGER`，掛載 `HQ`）登入後可查詢全公司所有部門員工清單與詳情；存取 `/api/admin/**`、`POST/PUT /api/employees`、`POST/PUT/PATCH /api/departments/**` 一律回傳 **HTTP 403**。
- [ ] **AC-4（HR 專員 vs HR 主管）**：
  - `HR_STAFF` 可查詢全公司員工與組織（含停用部門選項），可新增／編輯員工主檔；存取新增／編輯／啟停部門或指派／解除主管端點一律回傳 **HTTP 403**，且前端隱藏相關管理按鈕。
  - `HR_MANAGER` 除專員能力外，可正常新增／編輯／啟停部門與指派／解除主管；存取 `/api/admin/**` 一律回傳 **HTTP 403**。
- [ ] **AC-5（防鎖死護欄）**：停用或移除最後一位有效 `IT_ADMIN` 角色仍被後端拒絕；嘗試移除 `IT_ADMIN` 角色的 `system:admin` 權限碼仍被拒絕。
- [ ] **AC-6（未登入 401 與回歸測試）**：未登入呼叫任一受保護端點仍回傳 **HTTP 401**；後端 `.\mvnw.cmd verify` 與前端 `type-check` / `lint` / `test:unit` / `build` 全數通過，且 `PRD.md`、`DATABASE.md` 已同步更新。

---

## 六、設計與實作影響範圍清單（供新對話快速接手）

### 資料庫與文件
- 新增 `staffhub-backend/src/main/resources/db/migration/V5__refine_rbac_roles_and_permissions.sql`（禁止修改 `V2`）
- 同步更新 `docs/project/PRD.md`、`docs/project/DATABASE.md`、`docs/project/PROGRESS.md`

### 後端（`staffhub-backend/`）
- `auth/constant/PermissionCodes.java`：移除 `EMPLOYEE_MANAGE`，新增 `EMPLOYEE_READ`、`EMPLOYEE_WRITE`、`DEPARTMENT_READ`
- `auth/service/AdminRoleService.java`、`auth/service/AdminUserService.java`：`ADMIN_ROLE_CODE` 由 `"ADMIN"` 改為 `"IT_ADMIN"`
- `auth/seed/DevDataSeeder.java`：更新預設帳號為 `it-admin`、`boss`、`hr-manager`、`hr-staff`、`manager`、`employee`（支援一併綁定 `EMPLOYEE` 基礎角色）
- `employee/controller/EmployeeController.java`（及相關 Service）：改用 `EMPLOYEE_READ`、`EMPLOYEE_WRITE`（狀態變更依 Q1 決定）
- `department/controller/DepartmentController.java`、`DepartmentManagerController.java`（及相關 Service）：查詢是否可見停用單位改為檢查 `DEPARTMENT_READ` 或 `DEPARTMENT_MANAGE`；寫入維持 `DEPARTMENT_MANAGE`
- `employee/seed/DevEmployeeDataSeeder.java`：老闆改綁 `boss`，新增 `it-admin` 對應員工，`hr-manager` 接手 `HR-DIV` 主管
- 對應更新後端單元與整合測試

### 前端（`staffhub-frontend/`）
- `src/api/types.ts`：`PERMISSION_CODES` 移除 `EMPLOYEE_MANAGE`，新增 `EMPLOYEE_READ`、`EMPLOYEE_WRITE`、`DEPARTMENT_READ`
- `src/router/index.ts`：`/employees` 路由權限改為 `[EMPLOYEE_READ, EMPLOYEE_DEPT]`
- `src/views/HomeView.vue`、`src/views/employees/EmployeeListView.vue`、`src/views/departments/DepartmentListView.vue`：對齊新權限碼
- `src/views/admin/RolePermissionView.vue`、`src/views/admin/UserListView.vue`：角色代碼 `'ADMIN'` 改為 `'IT_ADMIN'`
- 對應更新前端單元測試（`AdminViews.spec.ts`、`DepartmentListView.spec.ts`、`employees.spec.ts`、`auth.spec.ts`、`LoginView.spec.ts` 等）
