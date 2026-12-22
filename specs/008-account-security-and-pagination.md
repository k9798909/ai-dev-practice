# Spec-008：帳號安全基線與統一分頁／URL 篩選規範

- **狀態**：已驗收（PR #19 已通過審閱，分支 `feat/008-account-security-and-pagination`）
- **對應分支**：`feat/008-account-security-and-pagination`
- **風險分級**：**Tier 2（高風險）**（涉及登入流程、密碼變更、帳號暫時鎖定、強制改密攔截與 `users` 表結構異動；需嚴格把關防帳號枚舉、無明文洩漏、併發計數與前後端一致性）
- **相關 ADR**：[ADR-002](../docs/project/adr/002-authentication-session-jdbc.md)、[ADR-003](../docs/project/adr/003-api-response-format.md)、[ADR-004](../docs/project/adr/004-db-schema-and-migration.md)、[ADR-005](../docs/project/adr/005-frontend-ui-and-error-handling.md)

---

## 一、功能目標與使用者故事（User Stories）

### Part A：個人修改密碼與強制改密
- 身為 **任一已登入使用者**，我想要自行修改密碼（驗證舊密碼後設定新密碼），以便維持帳號安全性。
- 身為 **系統管理員（`IT_ADMIN`）**，我想要在開通新帳號或重設他人密碼後，強制該使用者於下次登入時先修改密碼，以便避免預設／臨時密碼長期流通。
- 身為 **被強制改密的使用者**，我想要在登入後自動被引導至修改密碼頁，且在改密完成前無法存取其他業務功能，以便確保安全規範真正落地（前端 UX ＋ 後端強制攔截）。

### Part B：登入失敗鎖定／節流機制
- 身為 **系統管理員／維運人員**，我想要系統在單一帳號連續密碼錯誤達閾值時自動暫時鎖定，以便防禦暴力破解與撞庫攻擊。
- 身為 **正常使用者**，我想要在暫時鎖定期滿後自動恢復可登入，或請管理員提前解鎖，以便兼顧安全與維運彈性。

### Part C：統一分頁契約與前端 URL Query 篩選同步規範
- 身為 **前後端開發者**，我想要統一沿用既有的 `PageResponse<T>` 與標準查詢參數規範，避免再出現 `PageResult<T>`／`PageResponse<T>` 兩套結構或各頁各自實作分頁。
- 身為 **後台使用者**，我想要列表頁的搜尋條件、頁碼、每頁筆數同步至 URL query，以便重新整理（F5）、分享連結或按上一頁時能完整保留篩選狀態。

---

## 二、明確不做的範圍（Non-Goals）

- **不做「忘記密碼」自助寄信重設流程**（尚未導入 SMTP／郵件服務；目前統一由 `IT_ADMIN` 重設密碼）。
- **不做 MFA／TOTP 雙因子驗證**與 Passkey。
- **不做密碼歷史紀錄表（禁止與前 N 次密碼重複）**（僅檢查新密碼不可與目前密碼相同；有合規需求再另開 Spec）。
- **不做密碼定期強制過期（例如每 90 天強制改密）**（預留 `password_changed_at` 欄位，但不啟用過期強制攔截）。
- **不做分散式 IP 級別限流（Redis / API Gateway / WAF）**（本階段僅做以 PostgreSQL 落地的單帳號登入失敗暫時鎖定，零額外中介軟體）。
- **不做無關舊頁面的全面視覺改版**（Part C 僅導入共用 composable 並替換既有 4 張分頁列表頁的查詢狀態管理）。

---

## 三、角色權限矩陣

| 動作 / 端點 | 未登入 | 一般已登入（`mustChangePassword=false`） | 強制改密中（`mustChangePassword=true`） | `IT_ADMIN`（`system:admin`） | 說明 |
| :--- | :---: | :---: | :---: | :---: | :--- |
| `POST /api/auth/login` | ✅ | ✅ | ✅ | ✅ | 若帳密錯則累加失敗次數；達閾值暫時鎖定 |
| `GET /api/auth/me` | ❌ (401) | ✅ | ✅ | ✅ | 回傳含 `mustChangePassword` |
| `POST /api/auth/logout` | ❌ (401) | ✅ | ✅ | ✅ | 強制改密中仍允許登出 |
| `POST /api/auth/change-password` | ❌ (401) | ✅ | ✅ | ✅ | **僅限本人**（從 `SecurityContext` 取 `userId`，禁帶 `targetUserId`） |
| `GET /api/csrf` | ✅ | ✅ | ✅ | ✅ | SPA CSRF 初始化 |
| 其他所有業務 API（`/api/**`） | ❌ (401) | 依各端點 RBAC | ❌ (403) | 依各端點 RBAC | 後端攔截器強制阻擋強制改密中帳號 |
| `POST /api/admin/users/{id}/reset-password` | ❌ (401) | ❌ (403) | ❌ (403) | ✅ | 重設後自動設 `must_change_password=true` 並清零鎖定 |
| `POST /api/admin/users/{id}/unlock`（或沿用狀態 API） | ❌ (401) | ❌ (403) | ❌ (403) | ✅ | 提前解除暫時鎖定（清零 `failed_login_count`、`locked_until`） |

---

## 四、業務規則與狀態機

### Part A：個人修改密碼與強制改密
1. **密碼強度基線**（前後端同步驗證，以後端為準）：
   - 長度 `8`～`72` 字元（上限 72 避免 BCrypt 靜默截斷）。
   - 至少包含「英文字母」與「數字」（是否強制大小寫／特殊字元見第七節討論）。
   - 新密碼不可與目前密碼相同。
2. **觸發 `must_change_password = TRUE` 的時機**：
   - `IT_ADMIN` 重設使用者密碼（`resetUserPassword`）→ 強制改密（預設 `true`）。
   - `IT_ADMIN` 開通新帳號（`createUser`）→ 預設 `true`（種子帳號 `DevDataSeeder` 設為 `false` 以免影響開發／測試流程）。
   - 本人成功呼叫 `POST /api/auth/change-password` → 設為 `false`，寫入 `password_changed_at = CURRENT_TIMESTAMP`，並**順手清零** `failed_login_count`／`locked_until`。
3. **強制改密後端攔截**：
   - 由安全過濾器或 Interceptor 檢核（以 DB 或已同步的 Session 狀態為準），若 `must_change_password = true` 且請求不在白名單（`/api/auth/me`、`/api/auth/change-password`、`/api/auth/logout`、`/api/csrf`），立即拒絕存取。
   - 建議：前端在 `router.beforeEach` 若 `authStore.user?.mustChangePassword === true`，自動導向 `/change-password`。
4. **改密後 Session 處理**（見第七節討論方案 A／B）：
   - 同時清除該帳號在**其他裝置**的舊 Session；目前這個 Session 要保留或強制登出重登，待討論拍板。
5. **稽核與隱私**：
   - 嚴禁在 Log、`audit_logs`、DTO、錯誤訊息中出現舊密碼、新密碼或 `password_hash`。
   - 寫入稽核紀錄（動作 `CHANGE_PASSWORD`，只記 `passwordChanged: true` 與 `mustChangePasswordCleared`）。

### Part B：登入失敗鎖定／節流機制
1. **兩層鎖定概念清楚分離**：
   - **人工永久鎖定（既有）**：`users.status = 'LOCKED'`，由 `IT_ADMIN` 操作，非解鎖不會自動恢復。
   - **自動暫時鎖定（新增）**：`users.status = 'ACTIVE'` 但 `locked_until > CURRENT_TIMESTAMP`；時間到期自動恢復，不覆寫 `status` 欄位。
2. **失敗計數與鎖定規則**（預設值寫入 `application.yml`，可透過環境變數覆蓋）：
   - `staffhub.security.login.max-failed-attempts`：預設 `5` 次。
   - `staffhub.security.login.lock-duration-minutes`：預設 `15` 分鐘。
   - 僅當帳號存在且 `status = 'ACTIVE'` 且目前未處於暫時鎖定時，密碼錯誤才原子性遞增 `failed_login_count`（SQL `UPDATE` 單條完成，避免併發競態條件）。
   - 當 `failed_login_count >= maxFailedAttempts` 時，同條 SQL 設定 `locked_until = CURRENT_TIMESTAMP + INTERVAL`。
   - 帳號**不存在**時不寫入 DB，維持相同的模糊錯誤訊息（防帳號枚舉）。
   - **連線池保護**：維持 `AuthService.login()` 不在外層加 `@Transactional`，避免 BCrypt 運算佔用資料庫連線；計數更新與成功歸零各自走短交易／單條 SQL。
3. **登入成功重置**：
   - 驗證通過且非鎖定／停用狀態後，單條 SQL 同時更新 `last_login_at = CURRENT_TIMESTAMP`、`failed_login_count = 0`、`locked_until = NULL`。
4. **管理員提前解鎖／重設密碼**：
   - `IT_ADMIN` 重設密碼或解除暫時鎖定時，同步清零 `failed_login_count = 0`、`locked_until = NULL`。
5. **稽核紀錄**：
   - 達閾值觸發鎖定時寫入 `audit_logs`（`LOGIN_LOCKED`），管理員解鎖時寫入（`UNLOCK`）。是否記錄單次密碼錯誤留待第七節討論。

### Part C：統一分頁契約與前端 URL Query 篩選同步規範
1. **沿用既有 `PageResponse<T>`（不另建 `PageResult<T>`）**：
   - 專案既有 `com.staffhub.common.dto.PageResponse<T>` 已包含 `(items, page, size, total, totalPages)`，且已被 `AdminUserController`、`EmployeeController`、`AdminSysParamController`、`AuditLogController` 使用，避免重複造輪子。
2. **後端分頁參數統一規範**：
   - `page`：自 `1` 起算，預設 `1`，最小值 `1`。
   - `size`：預設 `20`，允許範圍 `1`～`100`（防止惡意 `size=10000` 拖垮 DB）。
   - 所有分頁列表端點維持統一回傳 `ApiResponse<PageResponse<T>>`。
3. **前端 URL Query 同步 Composable（`useUrlListQuery`）**：
   - 新增於 `staffhub-frontend/src/composables/useUrlListQuery.ts`。
   - 職責：
     - 初始化時從 `route.query` 解析 `page`、`size` 與各頁面定義的篩選欄位（防呆：`page`／`size` 非正整數時回退預設值）。
     - 查詢條件變更或按「查詢」時自動將 `page` 重置為 `1` 並呼叫 `router.replace({ query })`（不污染瀏覽器上一頁歷史）。
     - 換頁／改每頁筆數時呼叫 `router.replace({ query })` 並觸發 `load()`。
     - 空字串、`undefined`、`null` 與預設值（如 `page=1`、`size=20`）自動從 URL 省略，保持網址乾淨。
     - 支援 `reset()` 一鍵清空篩選並回到第 1 頁。
   - **首批套用頁面**：
     - `UserListView.vue`（`/admin/users`）
     - `EmployeeListView.vue`（`/employees`）
     - `ParamListView.vue`（`/admin/params`）
     - `AuditLogsView.vue`（`/admin/audit-logs`）
   - 同步將本規範寫入 `docs/project/ARCHITECTURE.md` 共用工具索引，供後續新模組（請假單等）直接套用。

---

## 五、驗收標準（Acceptance Criteria）

### Part A：個人修改密碼與強制改密
- [ ] **AC-1（正常改密）**：已登入使用者輸入正確舊密碼與合規新密碼呼叫 `POST /api/auth/change-password` 回傳 `status="00"`，`must_change_password` 改為 `false`、`password_changed_at` 已更新，舊密碼失效、新密碼可登入。
- [ ] **AC-2（舊密碼錯誤／不合規）**：舊密碼錯誤回傳 `status="03"`；新密碼與舊密碼相同或長度／格式不合規回傳 `status="02"`／`"03"`；皆不異動 DB。
- [ ] **AC-3（強制改密流程）**：管理員重設密碼或新建帳號後，該帳號登入 `GET /api/auth/me` 回傳 `mustChangePassword=true`；前端自動導向 `/change-password`；**直接呼叫其他業務 API 會被後端攔截回傳 `403`**。
- [ ] **AC-4（未登入 401）**：未登入呼叫 `POST /api/auth/change-password` 回傳 `HTTP 401`。
- [ ] **AC-5（防越權／防洩漏）**：改密端點僅更新 `SecurityContext` 對應之本人帳號；Log 與 `audit_logs` 內完全不含明文密碼或 `password_hash`。

### Part B：登入失敗鎖定／節流機制
- [ ] **AC-6（連續失敗自動鎖定）**：`ACTIVE` 帳號連續密碼錯誤達 5 次後，DB 寫入 `failed_login_count=5` 與 `locked_until`（約 15 分鐘後），並寫入 `LOGIN_LOCKED` 稽核紀錄。
- [ ] **AC-7（鎖定期間拒絕登入）**：`locked_until > NOW()` 期間，即使輸入**正確密碼**也拒絕登入。
- [ ] **AC-8（到期／成功歸零）**：`locked_until <= NOW()` 後輸入正確密碼可成功登入，且 `failed_login_count` 歸零、`locked_until` 清為 `NULL`。
- [ ] **AC-9（防帳號枚舉）**：對不存在帳號輸入錯誤密碼與對 `ACTIVE` 帳號輸入錯誤密碼，回應 HTTP 狀態與錯誤訊息完全一致。
- [ ] **AC-10（管理員解除暫時鎖定）**：`IT_ADMIN` 執行解鎖或重設密碼後，可立即恢復登入。

### Part C：統一分頁契約與 URL 篩選同步
- [ ] **AC-11（URL 同步與還原）**：於 `/admin/users`、`/employees`、`/admin/params`、`/admin/audit-logs` 調整篩選條件、頁碼或每頁筆數後，URL query 同步更新；重新整理頁面（F5）後維持相同條件與資料。
- [ ] **AC-12（無效 query 防呆）**：手動輸入 `?page=-1&size=9999` 或 `?page=abc` 時，前端回退安全預設值且不發生例外；後端拒絕或夾限超出範圍之 `size`。
- [ ] **AC-13（測試與建置）**：後端新增／更新單元與整合測試全綠；前端新增 `useUrlListQuery.spec.ts` 與改密頁面測試，`type-check`、`lint`、`test:unit`、`build` 全綠。

---

## 六、設計與契約摘要（初步草案，拍板後補齊）

### 資料表 / Migration 變動（新增 `V9__add_user_security_fields.sql`）
`users` 表新增 4 欄位（無物理外鍵、可向下相容既有機制）：
- `must_change_password BOOLEAN NOT NULL DEFAULT FALSE`
- `password_changed_at TIMESTAMP NULL`
- `failed_login_count INT NOT NULL DEFAULT 0`
- `locked_until TIMESTAMP NULL`

*(現有資料預設 `must_change_password = FALSE`、`failed_login_count = 0`，避免升級當下鎖死既有開發帳號。)*

### API 契約變動
- **新增** `POST /api/auth/change-password`
  - Request：`{ currentPassword: string, newPassword: string }`
  - Response：`ApiResponse<Void>`（或回傳更新後 `CurrentUserResponse`，視改密後是否強制重登決定）
- **擴充** `CurrentUserResponse`（`/api/auth/login`、`/api/auth/me`）
  - 新增 `mustChangePassword: boolean`
- **新增或擴充** 管理員解除暫時鎖定端點（待討論：獨立 `POST /api/admin/users/{id}/unlock` 或併入既有狀態管理）

### 併發與安全要點
- `failed_login_count` 累加採原子性 SQL：`SET failed_login_count = failed_login_count + 1, locked_until = CASE WHEN failed_login_count + 1 >= #{maxAttempts} THEN CURRENT_TIMESTAMP + make_interval(mins => #{lockMinutes}) ELSE locked_until END`，避免同時發送 10 個錯誤登入請求造成 lost update。
- 修改密碼仍採既有 `version` 樂觀鎖（`WHERE id = #{id} AND version = #{version}`）或由本人當前 DB 紀錄讀取後更新（需確認是否帶 `version`，或因本人改密可直接在交易內更新）。

---

## 七、已拍板決策紀錄

1. **改密成功後的 Session 策略（方案 A）**：保留目前裝置 Session，只踢除其他裝置的舊 Session（並即時更新目前 Session 狀態）。
2. **密碼強度規則（方案 A）**：8～72 字元、至少含英文字母與數字（不強制特殊符號；前後端同步驗證，以後端為準）。
3. **暫時鎖定時的錯誤訊息（方案 A，防枚舉優先）**：密碼錯誤一律回「帳號或密碼錯誤」；僅在**密碼正確但暫時鎖定中**回「帳號暫時鎖定，請 X 分鐘後再試或聯繫系統管理員」。
4. **登入失敗稽核策略（方案 A）**：只記「觸發鎖定 `LOGIN_LOCKED`」與「管理員解鎖 `UNLOCK`」（以及本人改密 `CHANGE_PASSWORD`），不記單次密碼錯誤，避免稽核表膨脹。
5. **統一分頁命名（同意）**：直接沿用既有 `PageResponse<T>`（`items, page, size, total, totalPages`），補齊 `size` 上限防呆（`1`～`100`），不另建 `PageResult<T>`。
6. **新建帳號／重設密碼強制改密（方案 A）**：兩者一律強制設為 `must_change_password = TRUE`（既有帳號透過 `V9` 預設 `FALSE`，開發種子帳號維持 `FALSE`）。
