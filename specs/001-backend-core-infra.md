# Spec-001：後端核心基礎設施（Session JDBC / Security / ApiResponse / TraceId / GlobalExceptionHandler）

- **狀態**：已完成並合併至 `master`（Living Spec）
- **對應分支**：`feat/backend-core-infra`（已合併）
- **相關 ADR**：
  - [ADR-001：核心技術棧](../docs/project/adr/001-tech-stack.md)
  - [ADR-002：認證機制採用 Session Cookie 與 Spring Session JDBC](../docs/project/adr/002-authentication-session-jdbc.md)
  - [ADR-003：API 回傳格式與錯誤處理規範](../docs/project/adr/003-api-response-format.md)

---

## 一、功能目標與交付範圍
建立 StaffHub 後端所有業務功能共用的五大橫切基礎設施，並以真實 PostgreSQL（`staffhub_test`）驗證整合測試全綠：
1. **Spring Session JDBC**：以 PostgreSQL 持久化 Session，自訂安全 Cookie 屬性（`STAFFHUB_SESSION`、`HttpOnly`、`SameSite=Lax`、`30m`）。
2. **`SecurityConfig`**：預設拒絕（Deny by Default）、SPA CSRF 防護（`XSRF-TOKEN` / `X-XSRF-TOKEN`）、`BCrypt` `PasswordEncoder`、自訂 JSON `401` / `403` 處理器（禁止 302 跳轉 `/login`），並提供 `GET /api/auth/csrf` 端點供 SPA 取得 CSRF Token。
3. **`ApiResponse<T>` 與 `ApiStatus`**：嚴格落實 `ADR-003` 五欄位信封（`status` / `message` / `data` / `errors` / `traceId`）與 Enum 集中管理，零魔法字串。
4. **`TraceIdFilter` 與 `TraceIdContext`**：採 `ThreadLocal`（以 SLF4J `MDC` 作為單一底層儲存封裝），註冊於 Spring Security Filter Chain 之前，負責生成／白名單校驗 `X-Trace-Id`、寫入回應 Header 與 Logback MDC，並於 `finally` 強制清除。
5. **`GlobalExceptionHandler`**：統一攔截業務例外、驗證例外、路由不存在與系統未預期例外，依 `ADR-003` 對應輸出並確保 500 錯誤完整脫敏。

---

## 二、明確不做的範圍（Non-Goals）
- 不實作使用者帳號資料表、Flyway Migration、`UserDetailsService`、`POST /api/auth/login`、`POST /api/auth/logout`（待 `ADR-004` DB Schema 規範與後續 Auth Spec 定案）。
- 不新增任何經人類核准清單（`ADR-002` Spring Session JDBC、Lombok、`spotless-maven-plugin`）以外的第三方 Maven 套件。
- 不實作前端 Axios 攔截器、Vite Proxy 或任何 Vue 頁面。
- 不在 `src/main` 殘留任何測試用假 Controller（測試探針 Controller 僅允許存在於 `src/test/java`）。

---

## 三、端點與安全邊界

| 端點 / 路徑 | 未登入 | 已登入（一般角色） | 已登入（指定角色） | 說明 |
| :--- | :---: | :---: | :---: | :--- |
| `GET /api/auth/csrf` | ✅ (`200`, `"00"`) | ✅ (`200`, `"00"`) | ✅ (`200`, `"00"`) | 白名單端點：強制載入 `CsrfToken` 下發 `XSRF-TOKEN` Cookie，回傳 `ApiResponse.ok(null)` |
| `POST /api/auth/login` | 白名單保留 | — | — | 本次僅於 `SecurityConfig` 預留白名單路徑，不實作端點 |
| 其他 `/api/**` | ❌ (`401`, `"401"`) | 依端點權限（預設需認證；角色不符回 `403`, `"403"`） | ✅ | 變更類請求（`POST`/`PUT`/`PATCH`/`DELETE`）須帶合法 `X-XSRF-TOKEN`，缺漏或錯誤回 `403` / `"403"` |
| 不存在的路徑（已認證） | ❌ (`401`, `"401"`) | ❌ (`404`, `"404"`) | ❌ (`404`, `"404"`) | 由 `GlobalExceptionHandler` 攔截 `NoResourceFoundException` |

---

## 四、設計與規格細節

### 1. 套件與目錄規劃（`com.staffhub`）
- `common/api/`
  - `ApiStatus`（Enum）：`SUCCESS("00", "成功")`、`NOT_FOUND("01", "查無資料")`、`VALIDATION_ERROR("02", "輸入參數驗證失敗")`、`BUSINESS_ERROR("03", "業務規則錯誤")`、`UNAUTHORIZED("401", "未登入或登入已逾時")`、`FORBIDDEN("403", "權限不足或安全驗證失敗")`、`ENDPOINT_NOT_FOUND("404", "查無此 API 路徑")`、`INTERNAL_ERROR("500", "系統發生未預期錯誤，請稍後再試")`
  - `FieldErrorDetail`（record）：`field`、`message`
  - `ApiResponse<T>`（record）：固定 5 欄位 `status`、`message`、`data`、`errors`、`traceId`（JSON 序列化一律保留 5 個欄位，不省略 `null`），提供工廠方法（如 `ok(T data)`、`ok(String message, T data)`、`error(ApiStatus status, String message)`、`validationError(String message, List<FieldErrorDetail> errors)`），自動從 `TraceIdContext.current()` 填入 `traceId`。
- `common/web/`
  - `TraceIdContext`：封裝 SLF4J `MDC`（`ThreadLocal`）讀寫與清除，統一常數 `HEADER_NAME = "X-Trace-Id"`、`MDC_KEY = "traceId"`，提供白名單驗證（正則 `^[a-zA-Z0-9-]{8,64}$`，防止 Log Injection）。
  - `TraceIdFilter`（繼承 `OncePerRequestFilter`）：以最高優先級（`Ordered.HIGHEST_PRECEDENCE`）排在 Spring Security Filter Chain 之前；讀取並驗證請求 Header `X-Trace-Id`（合法則沿用，否則產生 UUID）；寫入 `TraceIdContext` 與回應 Header `X-Trace-Id`；於 `finally` 強制 `TraceIdContext.clear()`。
- `common/exception/`
  - `ResourceNotFoundException`（`RuntimeException`）→ `HTTP 200` + `status = "01"`
  - `BusinessException`（`RuntimeException`）→ `HTTP 200` + `status = "03"`
  - `GlobalExceptionHandler`（`@RestControllerAdvice`）：
    - `ResourceNotFoundException` → `200` / `"01"`
    - `BindException`（含 `MethodArgumentNotValidException`）、`ConstraintViolationException`、`HandlerMethodValidationException` → `200` / `"02"` + `errors` 陣列
    - `HttpMessageNotReadableException`、`MethodArgumentTypeMismatchException`、`MissingServletRequestParameterException`、`HttpRequestMethodNotSupportedException`、`HttpMediaTypeNotSupportedException` → `200` / `"02"` + `errors` 陣列
    - `BusinessException` → `200` / `"03"`
    - `AccessDeniedException` / `AuthorizationDeniedException`（方法級 `@PreAuthorize` 權限不足）→ `403` / `"403"`
    - `NoResourceFoundException` → `404` / `"404"`
    - `Exception`（兜底）→ `500` / `"500"`，後端 `log.error` 記錄完整例外與 `traceId`，對外僅回固定脫敏訊息（嚴禁包含例外類別名、原始訊息、SQL 或 Stack Trace）。
- `config/`
  - `SecurityConfig`：
    - 啟用 `@EnableWebSecurity` 與 `@EnableMethodSecurity`
    - `PasswordEncoder` Bean 採用 `BCryptPasswordEncoder`
    - 停用 `formLogin` 與 `httpBasic`
    - 啟用 SPA CSRF：`CookieCsrfTokenRepository.withHttpOnlyFalse()`（顯式設定 `SameSite=Lax`）搭配官方 `SpaCsrfTokenRequestHandler`（相容 BREACH XOR token 與明文 header token）
    - Session 管理：`sessionFixation().changeSessionId()`
    - `exceptionHandling` 掛載 `ApiAuthenticationEntryPoint`（`401` / `"401"`）與 `ApiAccessDeniedHandler`（`403` / `"403"`），直接序列化 `ApiResponse`（`application/json;charset=UTF-8`）且帶入當前 `traceId`
  - `CsrfController`（位於 `auth/` 或 `config/`）：提供 `GET /api/auth/csrf`，注入 `CsrfToken` 並觸發 `csrfToken.getToken()` 以確保 Cookie 寫出，回傳 `ApiResponse.ok(null)`。

### 2. 設定檔與依賴
- `pom.xml`：新增 Spring Boot 4.1.3 對應的 Spring Session JDBC Starter（`spring-boot-starter-session-jdbc`）、經人類核准的 **Lombok**（BOM 託管、`optional=true`、`annotationProcessorPaths` 及打包排除，與 Java 25 `record` 併用精簡樣板碼），以及 **`spotless-maven-plugin`**（對齊 IntelliJ 原生 `.editorconfig` 執行 4 空白縮排、清未使用 import、import 排序與行尾空白檢查，綁定於 `verify` 階段），不引入其他未核准依賴。
- `application.yml`：
  - `server.servlet.session.timeout: 30m`
  - `server.servlet.session.cookie.name: STAFFHUB_SESSION`
  - `server.servlet.session.cookie.http-only: true`
  - `server.servlet.session.cookie.same-site: lax`
  - `server.servlet.session.cookie.secure: true`（預設安全；`dev` / `test` 覆寫為 `false`）
  - Spring Session JDBC 由 Flyway `V1__init_spring_session.sql` 正式接管（`initialize-schema: never`）
  - `CsrfCookieFilter` 掛載於 `BasicAuthenticationFilter` 之後自動下發 `XSRF-TOKEN` Cookie（保留 `GET /api/auth/csrf` 供未登入首次握手）
  - `logging.pattern.console` 包含 `[%X{traceId:-}]`
- `application-dev.yml`、`application-test.yml`：覆寫 `cookie.secure: false`（因本機 HTTP 開發與 MockMvc 測試）。

---

## 五、驗收標準（Acceptance Criteria）

> **防假綠燈鐵律**：所有整合測試均須**同時斷言 HTTP Status 與 JSON `$.status`**，並驗證 `$.traceId` 非空且與回應 Header `X-Trace-Id` 一致。

- [x] **AC-1（成功回應與 TraceId 傳遞）**：正常請求回傳 `HTTP 200`、`$.status == "00"`、`$.data` 為 DTO、`$.errors == null`、`$.traceId` 與 `X-Trace-Id` Header 一致；傳入合法 `X-Trace-Id` 時原樣沿用，傳入含換行／非法字元或過短／過長的 `X-Trace-Id` 時會被捨棄並重新產生 UUID。
- [x] **AC-2（查無業務資料 `"01"`）**：拋出 `ResourceNotFoundException` 回傳 `HTTP 200`、`$.status == "01"`、`$.data == null`、`$.errors == null`。
- [x] **AC-3（輸入參數驗證 `"02"`）**：`@Valid` 檢核失敗與格式／方法／媒體型別不符回傳 `HTTP 200`、`$.status == "02"`、`$.data == null`、`$.errors` 為非空陣列且含對應 `field` 與 `message`。
- [x] **AC-4（業務規則錯誤 `"03"`）**：拋出 `BusinessException` 回傳 `HTTP 200`、`$.status == "03"`、`$.data == null`、`$.errors == null`。
- [x] **AC-5（未登入攔截 `"401"`）**：未登入存取受保護 `/api/**` 回傳 `HTTP 401`（不可為 302）、`$.status == "401"`、`$.data == null`、且帶有有效 `$.traceId` 與 `X-Trace-Id` Header。
- [x] **AC-6（越權與方法級權限攔截 `"403"`）**：已登入但角色不足（例如 `@PreAuthorize("hasRole('ADMIN')")`）回傳 `HTTP 403`、`$.status == "403"`、`$.traceId` 有效。
- [x] **AC-7（SPA CSRF 防護 `"403"` 與正常放行）**：
  - 未登入可呼叫 `GET /api/auth/csrf` 回傳 `HTTP 200`、`$.status == "00"`，並收到 `XSRF-TOKEN` Cookie（非 `HttpOnly`、`SameSite=Lax`）。
  - 已登入呼叫 `POST` 受保護端點若未帶 `X-XSRF-TOKEN` → 回傳 `HTTP 403`、`$.status == "403"`。
  - 攜帶正確 CSRF Token 時正常放行回傳 `HTTP 200`、`$.status == "00"`。
- [x] **AC-8（查無 API 路徑 `"404"`）**：已登入存取不存在路徑回傳 `HTTP 404`、`$.status == "404"`、`$.traceId` 有效。
- [x] **AC-9（系統例外脫敏 `"500"`）**：拋出未預期 `RuntimeException`（含敏感假訊息如 SQL / 內部細節）回傳 `HTTP 500`、`$.status == "500"`、`$.message` 為固定通用訊息，回應 Body **不包含**原始例外訊息、Java 類別名或 Stack Trace。
- [x] **AC-10（Spring Session JDBC 真實持久化）**：在 `@SpringBootTest` 連真實 `staffhub_test` PostgreSQL 環境下，觸發建立 Session 後，回應 Cookie 名稱為 `STAFFHUB_SESSION`（具 `HttpOnly` 與 `SameSite=Lax`），且查詢資料庫 `SPRING_SESSION` 資料表可驗證確實寫入該筆 Session 紀錄。

---

## 六、協作分工與完工收尾
- **`builder`**：依本 Spec 完成 `pom.xml`、`src/main` 基礎設施與核心單元測試（`TraceIdContext`、`TraceIdFilter`、`ApiResponse`），並確保 `.\mvnw.cmd test` 綠燈。
- **`qa`**（獨立上下文、禁改 `src/main`）：於 `src/test/java` 撰寫測試探針 Controller 與完整整合測試，逐條驗證 AC-1～AC-10 並輸出 `PASS / FAIL` 報告。
- **`reviewer`**（硬性唯讀）：對照本 Spec、`ADR-002`、`ADR-003` 與 `.agents/rules/` 審查 Diff，輸出 `Blocking / Non-blocking` 清單。
- **收尾同步**：全數通過後，更新 `docs/project/ARCHITECTURE.md` 共用工具索引與 `docs/project/PROGRESS.md`。
