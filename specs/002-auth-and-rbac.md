# Spec-002：認證、系統帳號與 RBAC 權限管理

- **模組狀態**：已完成並合併至 `master`（整合原 `Spec-002`、`Spec-005`、`Spec-006` 之最新現況）
- **文件定位**：Living Spec（單一功能現況真相；後續認證、帳號或 RBAC 調整直接更新本檔）
- **相關文件（Single Source of Truth）**：
  - [PRD.md](../docs/project/PRD.md)（角色權限矩陣）
  - [DATABASE.md](../docs/project/DATABASE.md)（`V1`、`V2`、`V5` 資料表欄位字典）
  - [ADR-002](../docs/project/adr/002-authentication-session-jdbc.md)（Session Cookie ＋ Spring Session JDBC ＋ SPA CSRF）
  - [ADR-003](../docs/project/adr/003-api-response-format.md)（混合分層 5 欄位 `ApiResponse`）
  - [ADR-004](../docs/project/adr/004-db-schema-and-migration.md)（Schema 規範、無物理外鍵護欄與 Flyway 策略）
  - [ADR-005](../docs/project/adr/005-frontend-ui-and-error-handling.md)（前端錯誤處理與 UI 規範）

---

## 一、功能目標與範圍

涵蓋 StaffHub 完整的**身分認證、Session 生命週期、系統帳號維護與 RBAC 角色權限管理**：
1. **認證與 Session**：登入／登出、`/api/auth/me` 即時身分查詢、SPA CSRF 防護（`XSRF-TOKEN`）、Spring Session JDBC 持久化、跨裝置強制踢除 Session（`SessionTerminationService`）。
2. **系統帳號管理（`system:admin`）**：帳號分頁查詢、開通新帳號（可選綁定未綁定員工）、啟用／停用／鎖定／解鎖、指派角色、重設密碼。
3. **RBAC 角色與職責分離（SoD）**：5 個內建角色 × 7 個細粒度功能權限碼，支援多對多角色疊加、角色權限矩陣調整與「防系統鎖死」護欄。

### 明確不做的範圍（Non-Goals）
- 不做物理刪除帳號（Hard Delete），一律採 `ACTIVE` / `DISABLED` / `LOCKED` 狀態控管。
- 不做註冊帳號、忘記密碼寄信、使用者自助修改密碼、登入失敗自動鎖定（Rate Limit）。
- 不做新增／刪除自訂角色或自訂 `permissions` 權限碼字典（維持 `V5` 既定 5 角色 × 7 權限碼）。
- 不做獨立操作稽核日誌查詢頁面（異動時更新 `updated_at` / `updated_by` 並輸出結構化日誌，嚴禁記錄明文密碼或 `passwordHash`）。

---

## 二、角色與權限矩陣（現況：`V5`）

> **授權鐵律**：後端 `@PreAuthorize` 一律透過 `PermissionCodes` 常數檢查功能權限碼，**嚴禁寫死角色名稱**。未登入回 **HTTP 401**；無對應權限回 **HTTP 403**。

| 權限碼（`permissions.code`） | 說明 | `EMPLOYEE` | `MANAGER` | `HR_STAFF` | `HR_MANAGER` | `IT_ADMIN` |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: |
| `employee:self` | 個人自助查詢本人資料與在職狀態 | ✅ | ✅ | ✅ | ✅ | ✅ |
| `employee:dept` | 主管檢視管轄組織子樹員工清單與詳情 | | ✅ | | *(可疊加 `MANAGER`)* | |
| `employee:read` | 檢視全公司員工主檔（唯讀） | | | ✅ | ✅ | |
| `employee:write` | 新增／編輯全公司員工主檔與在職狀態變更（含離職／復職） | | | ✅ | ✅ | |
| `department:read` | 檢視全公司組織架構（含已停用部門選項） | | | ✅ | ✅ | |
| `department:manage` | 新增／編輯／啟停組織部門與指派／解除部門主管 | | | ❌ | ✅ | |
| `system:admin` | 帳號開通／啟停／重設密碼與 RBAC 角色權限管理 | | | ❌ | ❌ | ✅ |

- **職責分離（SoD）**：
  - `IT_ADMIN`：專責帳號與權限管理，預設僅綁定 `employee:self` ＋ `system:admin`（不具備人事編修與部門異動權限）。
  - `HR_STAFF`：可讀寫員工主檔與檢視含停用之組織架構，不可異動部門結構或指派主管。
  - `HR_MANAGER`：具備 `HR_STAFF` 全部權限外，可異動組織部門與指派／解除部門主管；如需管理部門成員範圍可疊加 `MANAGER`。
  - 老闆／高階主管：不持有 `IT_ADMIN`，以 `EMPLOYEE` + `MANAGER`（掛載 `HQ` 總公司）達成全公司員工唯讀檢視。

---

## 三、API 端點契約（統一包裹於 `ApiResponse<T>`）

### 3.1 認證與 CSRF
| 端點 | 授權 | 說明與安全要求 |
| :--- | :--- | :--- |
| `GET /api/auth/csrf` | 公開 | 下發 `XSRF-TOKEN` Cookie（非 HttpOnly、`SameSite=Lax`） |
| `POST /api/auth/login` | 公開（需 CSRF） | 驗證帳密、防帳號枚舉（統一回 `"03"`）、防 Session Fixation（換發 Session ID）、更新 `last_login_at` |
| `POST /api/auth/logout` | 已登入（需 CSRF） | 銷毀 `SPRING_SESSION` 紀錄與清除 Cookie |
| `GET /api/auth/me` | 已登入 | 從 `SecurityContext` 即時查詢最新帳號狀態、角色與權限碼；非 `ACTIVE` 立即踢除並回 401 |

### 3.2 帳號管理（`/api/admin/users/**`，需 `system:admin`）
| 端點 | 說明 |
| :--- | :--- |
| `GET /api/admin/users?keyword=&status=&roleCode=&page=1&size=20` | 分頁查詢帳號清單（嚴禁回傳 `passwordHash`） |
| `GET /api/admin/users/{id}` | 查詢單一帳號詳情（含角色與關聯員工摘要） |
| `GET /api/admin/users/available-employees` | 查詢尚未綁定帳號之員工供開通時選擇（不需 `employee:read`） |
| `POST /api/admin/users` | 開通新帳號（`username`, `initialPassword`, `roleCodes`, `employeeId?`），同交易綁定員工 |
| `PATCH /api/admin/users/{id}/status` | 啟停／鎖定／解鎖（必帶 `version`；禁自停與停用最後一位有效 `IT_ADMIN`） |
| `PUT /api/admin/users/{id}/roles` | 指派角色（必帶 `version`；禁拔除最後一位有效 `IT_ADMIN`） |
| `PATCH /api/admin/users/{id}/password` | 重設密碼（必帶 `version`；BCrypt 雜湊；立即踢除活躍 Session） |

### 3.3 角色與權限管理（`/api/admin/roles/**`、`/api/admin/permissions`，需 `system:admin`）
| 端點 | 說明 |
| :--- | :--- |
| `GET /api/admin/roles` | 查詢所有角色與各自目前綁定之權限碼 |
| `GET /api/admin/permissions` | 查詢全部權限碼字典 |
| `PUT /api/admin/roles/{id}/permissions` | 整批更新角色權限碼（禁移除 `IT_ADMIN` 之 `system:admin`；異動後踢除持有該角色帳號之活躍 Session） |

---

## 四、核心業務規則與安全護欄

1. **登入與帳號格式**：
   - 開通帳號時 `username` 嚴格限制小寫英數字、`.`、`-`、`_`（`^[a-z0-9][a-z0-9._-]{2,63}$`），全表唯一。
   - 前端登入頁輸入時即時轉小寫顯示，後端登入統一 `trim().toLowerCase(Locale.ROOT)` 確保 `principalName` 一致。
   - 密碼長度 8～72 字元、禁全空白，一律以 `BCryptPasswordEncoder` 雜湊儲存；DTO、回應與 Log 嚴禁出現明文或雜湊值。
   - 帳號不存在或密碼錯誤一律回傳相同的 `HTTP 200` ＋ `status = "03"` ＋ `"帳號或密碼錯誤"`（防帳號枚舉）。
2. **帳號狀態機與防鎖死護欄**：
   - 支援 `ACTIVE`、`DISABLED`、`LOCKED` 狀態切換；管理員不可將自身帳號設為 `DISABLED` 或 `LOCKED`。
   - **保護最後一位有效 `IT_ADMIN`**：狀態轉為非 `ACTIVE` 或移除 `IT_ADMIN` 角色時，以 `FOR UPDATE` 併發鎖定檢查剩餘有效 `IT_ADMIN` 數不可歸零。
   - `IT_ADMIN` 角色強制鎖定不可移除 `system:admin` 權限碼（前後端雙重防呆）。
   - 狀態變更、角色指派與重設密碼皆必帶 `version`（樂觀鎖，版本不符回 `"03"`）。
3. **Session 即時失效原則**：
   - 帳號轉為 `DISABLED`/`LOCKED`、重設密碼、角色異動、或所屬角色權限矩陣異動後，統一透過 `SessionTerminationService.invalidateAllSessions(username)` 清除 `SPRING_SESSION`（嚴禁手寫 SQL 操作 `SPRING_SESSION`）。
4. **開發環境種子資料（`@Profile("dev")`）**：
   - `DevDataSeeder`（密碼由 `.env` 的 `STAFFHUB_DEV_SEED_PASSWORD` 注入）冪等建立：`it-admin`（`IT_ADMIN`）、`boss`（`MANAGER` + `EMPLOYEE`）、`hr-manager`（`HR_MANAGER` + `MANAGER` + `EMPLOYEE`）、`hr-staff`（`HR_STAFF` + `EMPLOYEE`）、`manager`（`MANAGER` + `EMPLOYEE`）、`employee`（`EMPLOYEE`）。
   - 嚴禁將測試帳號與密碼寫入正式 Flyway Migration。

---

## 五、架構與程式碼位置

- **Flyway Migrations**：
  - `V1__init_spring_session.sql`（`spring_session`、`spring_session_attributes`）
  - `V2__init_auth_rbac.sql`（`users`、`roles`、`permissions`、`user_roles`、`role_permissions`）
  - `V5__refine_rbac_roles_and_permissions.sql`（角色更名 `ADMIN`→`IT_ADMIN`、`HR`→`HR_STAFF`、新增 `HR_MANAGER`、拆分 `employee:read`/`employee:write`/`department:read`、移除 `employee:manage`）
- **後端（`com.staffhub.auth`）**：
  - `controller/`：`AuthController`、`CsrfController`、`AdminUserController`、`AdminRoleController`
  - `service/`：`AuthService`、`StaffHubUserDetailsService`、`SessionTerminationService`、`AdminUserService`、`AdminRoleService`
  - `mapper/`：`UserMapper`、`RoleMapper`（及 `resources/mapper/auth/*.xml`，100% `#{}` 參數綁定）
  - `constant/`：`PermissionCodes`、`security/`：`StaffHubUserPrincipal`、`seed/`：`DevDataSeeder`
- **前端（`staffhub-frontend/`）**：
  - API / Store：`src/api/types.ts`、`src/api/client.ts`、`src/api/admin.ts`、`src/stores/auth.ts`
  - 路由與頁面：`/login`（`LoginView.vue`）、`/`（`HomeView.vue`）、`/admin/users`（`UserListView.vue` ＋ Dialogs）、`/admin/roles`（`RolePermissionView.vue`）

---

## 六、驗收標準摘要（已全數通過）
- [x] Flyway `V1`、`V2`、`V5` 無痛建立與升級，`roles` / `permissions` / `role_permissions` 符合 5×7 矩陣。
- [x] 未登入回 401；無權限回 403；CSRF 防護與 Session Fixation 防護生效。
- [x] 帳號啟停／鎖定／重設密碼／角色與權限異動後，目標帳號活躍 Session 立即失效。
- [x] 防自停、防最後一位有效 `IT_ADMIN` 鎖死、防移除 `IT_ADMIN` 之 `system:admin`、樂觀鎖 `version` 皆驗證通過。
- [x] 職責分離驗證通過（`IT_ADMIN` 不可編修員工與部門、`HR_STAFF` 不可異動部門與主管、`boss` 無 `system:admin`）。

---

## 七、變更紀錄
- **2026-12**：整合原 `Spec-002`（認證基底）、`Spec-005`（帳號與角色權限管理）、`Spec-006`（RBAC 職責分離重構）為單一 Living Spec，移除已作廢之 `ADMIN`／`HR` 角色與 `employee:manage` 舊敘述。
