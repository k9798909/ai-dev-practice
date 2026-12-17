# Spec-002：Flyway 導入、認證登入／登出與 RBAC 權限基底

- **狀態**：已完成並合併至 `master`（PR #3；延伸安全強化 PR #4 與前端串接 PR #5 均已合併）
- **對應分支**：`feat/002-auth-and-rbac`
- **相關文件（Single Source of Truth）**：
  - [PRD.md](../docs/project/PRD.md)（角色權限矩陣）
  - [DATABASE.md](../docs/project/DATABASE.md)（`V1`、`V2` 資料表欄位字典）
  - [ADR-002](../docs/project/adr/002-authentication-session-jdbc.md)（Session Cookie ＋ Spring Session JDBC ＋ SPA CSRF）
  - [ADR-003](../docs/project/adr/003-api-response-format.md)（混合分層 5 欄位 `ApiResponse`）
  - [ADR-004](../docs/project/adr/004-db-schema-and-migration.md)（Schema 規範、無物理外鍵護欄與 Flyway 策略）

---

## 一、功能目標與使用者故事（User Stories）
建立 StaffHub 第一個完整打通 **PostgreSQL → Flyway → MyBatis → Spring Security Session JDBC → REST API** 的核心業務垂直切片：
1. 身為**內部員工（任何角色）**，我想要透過帳號與密碼登入系統並取得安全的 Session Cookie，以便存取授權範圍內的系統功能。
2. 身為**已登入員工**，我想要查詢目前自己的登入身分、角色清單與細粒度權限碼（`GET /api/auth/me`），以便前端初始化介面與選單顯示。
3. 身為**已登入員工**，我想要主動登出系統（`POST /api/auth/logout`），讓伺服器端 PostgreSQL Session 立即失效並清除 Cookie。
4. 身為**架構師／系統管理員**，我想要所有資料表結構正式由 **Flyway** 版控管理（收編 `SPRING_SESSION` 並關閉自動建表），且系統具備**依帳號即時踢除全部活躍 Session**的能力，為後續停權／離職即時生效打下基礎。

---

## 二、明確不做的範圍（Non-Goals）
- 不實作「註冊帳號」、「忘記／重設密碼」、「員工自助修改密碼」與「登入失敗次數自動鎖定（Rate Limit）」。
- 不實作「管理員建立帳號／指派角色／停用帳號 API」（僅建好底層資料庫表、RBAC 查詢與 `SessionTerminationService`，管理 API 留待 `Spec-003` / `Spec-004`）。
- 不實作 `departments`、`department_managers`、`employees` 資料表（分屬 `Spec-003` 與 `Spec-004`）。
- 不修改前端 `staffhub-frontend/`（待後端認證 API 穩定後再接 OpenAPI 與前端登入頁）。
- 不引入 `ADR-004` 已核准之 Flyway（Starter ＋ PostgreSQL 模組）以外的第三方套件。

---

## 三、角色權限矩陣與端點邊界

| 端點 | 未登入 | EMPLOYEE | MANAGER | HR | ADMIN | CSRF 要求與安全說明 |
| :--- | :---: | :---: | :---: | :---: | :---: | :--- |
| `GET /api/auth/csrf` | ✅ (`200`, `"00"`) | ✅ | ✅ | ✅ | ✅ | 既有端點，下發 `XSRF-TOKEN` Cookie（非 HttpOnly、`SameSite=Lax`） |
| `POST /api/auth/login` | ✅（白名單） | ✅（重新登入換發新 Session） | ✅ | ✅ | ✅ | **必須帶 `X-XSRF-TOKEN`**（防 Login CSRF）；登入成功強制換發新 Session ID（防 Session Fixation） |
| `POST /api/auth/logout` | ❌ (`401`, `"401"`) | ✅ (`200`, `"00"`) | ✅ | ✅ | ✅ | **必須帶 `X-XSRF-TOKEN`**；刪除 PostgreSQL `SPRING_SESSION` 並清除 Cookie |
| `GET /api/auth/me` | ❌ (`401`, `"401"`) | ✅ (`200`, `"00"`) | ✅ | ✅ | ✅ | 身分一律從後端 `SecurityContext` 取得（禁信前端傳入 ID）；即時驗證帳號仍為 `ACTIVE` |

### 預設 RBAC 角色與精簡功能權限碼（收錄於 `V2` 初始字典）
後端 `@PreAuthorize` 一律透過集中常數類別（`PermissionCodes`）檢查功能權限碼（如 `hasAuthority('employee:manage')`），不寫死角色名；採精簡功能導向命名（未來簡單模組如通知可直接設單一碼如 `notify`）：

| 角色代碼 | 角色名稱 | 內建權限碼（`permissions.code`，共 5 碼） |
| :--- | :--- | :--- |
| `EMPLOYEE` | 一般員工 | `employee:self` |
| `MANAGER` | 各級主管 | `employee:self`、`employee:dept` |
| `HR` | 人資專員 | `employee:self`、`employee:manage`、`department:manage` |
| `ADMIN` | 系統管理員 | `employee:self`、`employee:dept`、`employee:manage`、`department:manage`、`system:admin` |

權限碼職責對照：
- `employee:self`：員工自助（查詢自己基本資料與在職狀態）
- `employee:dept`：主管檢視（查詢管轄組織子樹員工）
- `employee:manage`：員工管理（查詢全公司 ＋ 新增／編輯員工主檔）
- `department:manage`：組織管理（維護公司→處→組與指派主管）
- `system:admin`：系統管理（帳號啟停、角色與權限管理）

---

## 四、業務規則與安全約束

1. **登入驗證規則（`POST /api/auth/login`）**：
   - `username` 去除前後空白後查詢；`username` 或 `password` 為空時由 `@Valid` 攔截回傳 `HTTP 200` ＋ `status = "02"` ＋ `errors` 陣列。
   - **防帳號枚舉**：帳號不存在或密碼驗證失敗（`BCrypt` 比對不符），**一律回傳相同的模糊業務錯誤** `HTTP 200` ＋ `status = "03"` ＋ `message = "帳號或密碼錯誤"`，絕不建立 Session。
   - **帳號狀態攔截**：若帳號 `status` 為 `DISABLED` 或 `LOCKED`，拒絕登入並回傳 `HTTP 200` ＋ `status = "03"`（例如 `"帳號已停用或鎖定，請聯繫系統管理員"`），絕不建立 Session。
   - **防 Session Fixation**：登入成功時必須建立／換發全新 Session ID（若請求原本已有匿名 Session，必須呼叫 `request.changeSessionId()` 或銷毀重建），將認證後之 `SecurityContext` 顯式透過 `SecurityContextRepository`（`HttpSessionSecurityContextRepository`）持久化至 PostgreSQL `SPRING_SESSION`。
   - **更新最後登入時間**：登入成功時更新 `users.last_login_at = CURRENT_TIMESTAMP`（於登入用例內完成，不可於 `password_hash` 外洩至任何 DTO 或 Log）。
2. **查詢目前使用者規則（`GET /api/auth/me`）**：
   - 操作者身分嚴格取自後端 `SecurityContext`（`StaffHubUserPrincipal`），即時向資料庫查詢最新帳號狀態、角色代碼清單與權限碼清單。
   - 若查詢發現該帳號已非 `ACTIVE`（例如剛遭停用或離職），立刻銷毀當前 Session 與清除 `SecurityContext`，並回傳 `HTTP 401` ＋ `status = "401"`。
   - 回傳 DTO 嚴格排除 `passwordHash` 等機密欄位。
3. **登出與強制踢除 Session 規則**：
   - `POST /api/auth/logout`：呼叫 `SecurityContextLogoutHandler`（銷毀 `HttpSession` 並清空 `SecurityContext`），使 PostgreSQL `SPRING_SESSION` 該列立即刪除，舊 `STAFFHUB_SESSION` Cookie 後續請求必回 `HTTP 401`。
   - 提供共用元件 `SessionTerminationService#invalidateAllSessions(String username)`：透過 Spring Session `FindByIndexNameSessionRepository` 依 `principalName` 找出並刪除該帳號所有活躍 Session（支援多機、多裝置秒級強制下線），嚴禁直接手寫 SQL 操作 `SPRING_SESSION` 資料表。
4. **開發環境測試帳號種子（`DevDataSeeder`）**：
   - **嚴禁將明文／測試密碼帳號寫入正式 Flyway `V2` SQL**！
   - `V2__init_auth_rbac.sql` 僅寫入系統固定的 `roles`（4 筆）、`permissions`（5 筆）與 `role_permissions` 對應字典。
   - 另建 `@Profile("dev")` 專屬的 `DevDataSeeder`（實作 `ApplicationRunner`），以冪等方式建立 4 組本機開發測試帳號（`admin` / `hr` / `manager` / `employee`，密碼強制由本機 `.env` 環境變數 `STAFFHUB_DEV_SEED_PASSWORD` 注入、使用 `BCryptPasswordEncoder` 雜湊，未設定時記錄警告並安全跳過，絕不在程式碼硬編碼預設密碼，且僅在帳號不存在時新增、不覆寫既有人員）。
5. **MyBatis 資安與程式碼規範**：
   - 所有 MyBatis SQL（XML 或註解）100% 使用 `#{param}` 參數綁定，**嚴禁 `${param}`**。
   - 遵循根目錄 `.editorconfig`、Lombok（不可變 DTO 維持 Java 25 `record`）、標準多行繁體中文 Javadoc 與 `.\mvnw.cmd verify`（含 `spotless:check`）。

---

## 五、設計與契約摘要（Gate 2）

### 1. Maven 依賴與組態變更（已獲 `ADR-004` 核准）
- `staffhub-backend/pom.xml`：新增 Spring Boot 4.1.3 對應之 Flyway Starter 與 PostgreSQL 支援模組（以 Maven BOM 驗證準確座標，如 `spring-boot-starter-flyway` 與 `flyway-database-postgresql`）。
- `application.yml`：
  - `spring.session.jdbc.initialize-schema: never`（正式解除 `ADR-002` 過渡期！）
  - `spring.flyway.enabled: true`（預設開啟供本機開發與測試；另於 `application-prod.yml` 範例或註解標明正式環境設為 `false`，交由 DBA / 發版流程執行）。
  - 設定 MyBatis `mapper-locations: classpath:mapper/**/*.xml`。
- *注意*：本機若沿用 `Spec-001` 曾自動建表的舊 Docker Volume，首次切換 Flyway 前執行 `docker compose down -v && docker compose up -d --wait` 以確保 Flyway 從零完整驗證 `V1` → `V2`。

### 2. Flyway Migration（存放於 `staffhub-backend/src/main/resources/db/migration/`）
- **`V1__init_spring_session.sql`**：收編 Spring Session JDBC 官方 PostgreSQL DDL（`spring_session`、`spring_session_attributes` 及其索引）。
- **`V2__init_auth_rbac.sql`**：完全對齊 [DATABASE.md](../docs/project/DATABASE.md) 與 `ADR-004`：
  - 建立 `users`、`roles`、`permissions`、`user_roles`、`role_permissions`（無物理 FK、所有 `*_id` 必建索引、語意 `CHECK` 約束、4 稽核欄、`COMMENT ON TABLE` / `COMMENT ON COLUMN` 中文註解）。
  - 寫入初始 4 個 `roles`、5 個 `permissions` 與 `role_permissions` 權限綁定種子資料。

### 3. 後端套件規劃（Package-by-Feature：`com.staffhub.auth`，依方案 A 嚴格分層）
- `auth/controller/`：`AuthController`（`POST /api/auth/login`、`POST /api/auth/logout`、`GET /api/auth/me`）、`CsrfController`（`GET /api/auth/csrf`）。
- `auth/dto/`：`LoginRequest`（record，含 `@NotBlank` 與 `@Size`）、`CurrentUserResponse`（record：`id`, `username`, `status`, `roles`, `permissions`）。
- `auth/entity/`：`UserRecord`（對應 `users` 表之不可變查詢模型，時間採 `LocalDateTime`）。
- `auth/enums/`：`UserStatus`（Enum：`ACTIVE` / `DISABLED` / `LOCKED`）。
- `auth/constant/`：`PermissionCodes`（集中管理 5 個功能權限碼常數，禁硬寫魔法字串）。
- `auth/security/`：`StaffHubUserPrincipal`（實作 `UserDetails` ＋ `CredentialsContainer` ＋ `Serializable`，確保可安全清除密碼並序列化存入 PostgreSQL `SPRING_SESSION_ATTRIBUTES`）。
- `auth/mapper/`：`UserMapper`（主表 `users` ＋ 關聯表 `user_roles` ＋ 登入角色／權限碼查詢，對應 `resources/mapper/auth/UserMapper.xml`）與 `RoleMapper`（主表 `roles`，對應 `resources/mapper/auth/RoleMapper.xml`），遵循專案「混合折衷派」Mapper 拆分規範。
- `auth/service/`：
  - `StaffHubUserDetailsService`（實作 `UserDetailsService`，移除 Spring Boot 預設的 `inMemoryUserDetailsManager` 警告！）
  - `AuthService`（編排登入認證、狀態檢查、更新 `last_login_at`、組裝 `CurrentUserResponse`）
  - `SessionTerminationService`（透過 `FindByIndexNameSessionRepository` 強制清除指定使用者所有 Session）
- `auth/seed/DevDataSeeder.java`（`@Profile("dev")` 冪等建立開發測試帳號）。
- `config/SecurityConfig.java`：確認 `AuthenticationManager` Bean 與 `SecurityContextRepository`（`HttpSessionSecurityContextRepository`）顯式配置，確保 `POST /api/auth/login` 成功後正確持久化 Session 至 PostgreSQL。

### 4. API 契約（遵循 `ADR-003` 五欄位信封）
- **`POST /api/auth/login`**：
  - Request：`{ "username": "admin", "password": "..." }`
  - Success（`HTTP 200`, `status = "00"`）：
    ```json
    {
      "status": "00",
      "message": "登入成功",
      "data": {
        "id": 1,
        "username": "admin",
        "status": "ACTIVE",
        "roles": ["ADMIN"],
        "permissions": ["department:manage", "employee:dept", "employee:manage", "employee:self", "system:admin"]
      },
      "errors": null,
      "traceId": "..."
    }
    ```
- **`GET /api/auth/me`**：
  - Success（`HTTP 200`, `status = "00"`）：`data` 結構同 `CurrentUserResponse`。
- **`POST /api/auth/logout`**：
  - Success（`HTTP 200`, `status = "00"`）：`data = null`。

---

## 六、驗收標準（Acceptance Criteria）

> **防假綠燈鐵律**：所有整合測試皆須於 `@ActiveProfiles("test")` 連真實 `staffhub_test` PostgreSQL（經 Flyway `V1`＋`V2` 建表），並**同時斷言 HTTP Status、JSON `$.status`、`$.traceId` 與 `X-Trace-Id` Header**。

- [x] **AC-1（Flyway 收編與 Schema 驗證）**：關閉 `spring.session.jdbc.initialize-schema: never` 後，Spring Boot 啟動時 Flyway 自動執行 `V1` 與 `V2` 成功，`flyway_schema_history` 記錄 2 筆成功紀錄，且初始 4 個角色與 5 個功能權限碼皆正確載入。
- [x] **AC-2（登入參數驗證 `"02"`）**：`POST /api/auth/login` 缺少或空白 `username`／`password` → 回傳 `HTTP 200`、`$.status == "02"`、`$.data == null`、`$.errors` 含對應欄位錯誤。
- [x] **AC-3（登入防帳號枚舉 `"03"`）**：帳號不存在與密碼錯誤兩者皆回傳一致之 `HTTP 200`、`$.status == "03"`、`$.message == "帳號或密碼錯誤"`，且不寫入 `SPRING_SESSION`。
- [x] **AC-4（停用／鎖定帳號拒絕登入 `"03"`）**：`status = DISABLED` 或 `LOCKED` 帳號即便密碼正確仍拒絕登入，回傳 `HTTP 200`、`$.status == "03"`，且不寫入 `SPRING_SESSION`。
- [x] **AC-5（正常登入、Session Fixation 防護與 PostgreSQL 持久化）**：先取 `XSRF-TOKEN` 再帶 `X-XSRF-TOKEN` 登入成功 → 回傳 `HTTP 200`、`$.status == "00"`、`$.data` 含正確 `roles`／`permissions` 且**絕不含 `passwordHash`**；核發 `STAFFHUB_SESSION`（`HttpOnly`、`SameSite=Lax`）；登入前後 Session ID 確實更換；PostgreSQL `SPRING_SESSION` 寫入對應 `PRINCIPAL_NAME` 且 `users.last_login_at` 已更新。
- [x] **AC-6（`/api/auth/me` 正常查詢與即時停權攔截）**：帶有效 Session Cookie 呼叫 `GET /api/auth/me` 回傳 `HTTP 200`、`$.status == "00"` 與最新角色權限；若該帳號在資料庫被改為 `DISABLED`，再次呼叫 `GET /api/auth/me` 立即回傳 `HTTP 401`、`$.status == "401"` 並銷毀該 Session。
- [x] **AC-7（主動登出立即失效）**：帶合法 CSRF Token 呼叫 `POST /api/auth/logout` 回傳 `HTTP 200`、`$.status == "00"`；PostgreSQL `SPRING_SESSION` 對應紀錄遭刪除；持原 `STAFFHUB_SESSION` Cookie 再打 `GET /api/auth/me` 必回 `HTTP 401`、`$.status == "401"`。
- [x] **AC-8（跨端強制踢除 Session）**：同一帳號建立多筆活躍 Session 後，呼叫 `SessionTerminationService.invalidateAllSessions(username)` → 所有 Session 皆從 `SPRING_SESSION` 清除，原 Cookie 後續請求全數回 `HTTP 401`。
- [x] **AC-9（權限碼授權 `@PreAuthorize` 驗證）**：透過測試探針驗證具 `employee:manage` 權限碼者（`HR` / `ADMIN`）可存取對應端點（`200` / `"00"`），未具該權限碼者（`EMPLOYEE` / `MANAGER`）遭攔截回傳 `HTTP 403`、`$.status == "403"`。
- [x] **AC-10（MyBatis 真實資料庫整合與安全檢查）**：`UserMapper` 與 `RoleMapper` 所有查詢與更新皆通過真實 `staffhub_test` 驗證，100% 使用 `#{}` 無 `${}` 拼接；全專案 `.\mvnw.cmd verify`（全數測試 ＋ JAR 打包 ＋ `spotless:check`）綠燈通過。
