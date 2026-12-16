# ADR-002：認證機制採用 Session Cookie 與 Spring Session JDBC

- **日期**：2026-12-16
- **狀態**：已採納
- **決策者**：架構師

---

## 一、背景（Context）
StaffHub 為企業內部員工系統（Web 應用），核心資安需求包含：
1. 人員離職、停權或角色異動時，登入權限須能**即時失效**。
2. 系統需具備**水平擴展（多台後端實例部署）**與重啟不遺失登入狀態的能力，但初期希望維持基礎設施極簡、不額外架設 Redis。
3. 需防範 XSS 憑證竊取、CSRF 跨站偽造與 Session Fixation 攻擊。

## 二、考慮過的方案（Options Considered）
- **方案 A：內建單機 `HttpSession`**
  - 優點：零額外依賴。
  - 缺點：無法支援多台後端共享 Session，且服務重啟會造成所有使用者掉線。
- **方案 B：Session Cookie ＋ Spring Session JDBC（存於 PostgreSQL）**
  - 優點：登出與停權即時生效；直接複用現有 PostgreSQL 實現多機共享與重啟保留，不需額外維運 Redis；未來若達高併發可零業務程式碼修改切換至 Spring Session Redis。
  - 缺點：每次請求多一次輕量級 DB Session 查詢（企業內部流量規模下可忽略），且需於前端配合 CSRF Token 與同源代理。
- **方案 C：Stateless JWT（短效 Access ＋ 可撤銷 Refresh Token）**
  - 優點：適合跨原生 App 與微服務轉發。
  - 缺點：Access Token 過期前無法自然撤銷；完整安全實作（HttpOnly Refresh、輪換、黑名單、併發 401 刷新）複雜度顯著較高。

## 三、最終決定（Decision）
採用 **方案 B：Stateful Session Cookie ＋ Spring Session JDBC（PostgreSQL）**。

具體規範如下：
1. **Session 儲存**：引入 Spring Session JDBC，將 Session 持久化於 PostgreSQL（`SPRING_SESSION`、`SPRING_SESSION_ATTRIBUTES`）。
   - *過渡期約束*：於引入 Flyway Migration 前，本機／測試環境可暫用 Spring Session 官方建表初始化；待 DB Schema 與 Flyway 定案後，須將該兩張表納入正式 Migration 並關閉自動建表（`initialize-schema: never`）。
2. **Cookie 安全屬性**：
   - Cookie 名稱自訂為 `STAFFHUB_SESSION`（不暴露預設 `JSESSIONID`）。
   - 強制 `HttpOnly=true`、`SameSite=Lax`、閒置逾時 `30m`（操作中自動續期）。
   - 正式環境（HTTPS）強制 `Secure=true`；本機 `dev` HTTP 開發環境允許 `Secure=false`。
3. **CSRF 防護**：
   - 啟用 Spring Security 官方 SPA CSRF 防護（`CookieCsrfTokenRepository.withHttpOnlyFalse()` 搭配 `SpaCsrfTokenRequestHandler`），前端透過 `XSRF-TOKEN` Cookie 讀取並於變更類請求（`POST`/`PUT`/`PATCH`/`DELETE`）攜帶 `X-XSRF-TOKEN` Header。
4. **認證與授權邊界**：
   - 採**預設拒絕（Deny by Default）**：除明確白名單（如 `POST /api/auth/login`、`GET /api/auth/csrf`）外，其餘 `/api/**` 一律須通過認證。
   - 停用傳統表單跳轉（302 `/login`），未登入回 `HTTP 401`、權限不足或 CSRF 失敗回 `HTTP 403`，回應 Body 依 `ADR-003` 統一格式輸出。
   - 登入成功強制執行 Session Fixation 防護（換發新 Session ID）；密碼雜湊一律採用 `BCrypt`。
5. **同源代理**：
   - 開發期前端由 Vite Proxy 轉發 `/api` 至後端；正式環境由反向代理（Nginx）同網域轉發，維持瀏覽器同源 Cookie 傳輸。

## 四、影響與約束（Consequences & Guardrails）
- **新增套件核准**：核准於 `staffhub-backend/pom.xml` 引入 Spring Session JDBC（對應 Spring Boot 4.1.x 官方 Starter）。
- **測試護欄**：所有受保護 API 整合測試必測「未登入 → `401`」、「越權／跨人 IDOR → `403`」、「登入後 Session 寫入並正確驗證合法請求」。
- **不可寫死底層儲存**：業務程式碼嚴禁直接操作 `SPRING_SESSION` 資料表，統一透過 Spring Security `SecurityContext` 與 `HttpSession` / `FindByIndexNameSessionRepository` 介面存取，保留日後無痛切換 Redis 的彈性。
