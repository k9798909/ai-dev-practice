# ARCHITECTURE：StaffHub 系統架構藍圖（L1）

> **狀態**：技術棧（[ADR-001](./adr/001-tech-stack.md)）、認證機制（[ADR-002](./adr/002-authentication-session-jdbc.md)）與 API 回傳規範（[ADR-003](./adr/003-api-response-format.md)）已拍板；DB Schema 設計風格待後續討論補齊。

---

## 一、技術棧與專案識別（已定案，詳見 `ADR-001`）
- **系統名稱**：StaffHub（後端 `com.staffhub` / `staffhub-backend`；前端 `staffhub-frontend`）
- **後端**：Java 25（JDK 25）＋ Spring Boot 4.1.3 ＋ Maven（`./mvnw`，Maven 3.10.2）
  - 專案骨架：**強制由 Spring Initializr（`start.spring.io`）官方生成**至 `staffhub-backend/`
- **資料存取層**：MyBatis（`mybatis-spring-boot-starter` 4.1.0）
- **資料庫**：PostgreSQL（初期維持極簡；Flyway Migration 待 SQL Schema 定案後再加入）
- **前端**：Vue 3（3.5）＋ TypeScript（6.0）＋ Vite（8.4）＋ Pinia ＋ Vue Router ＋ Vitest ＋ Oxlint / ESLint ＋ Prettier
  - 專案骨架：**強制由 `npm create vue@latest` 官方生成**至 `staffhub-frontend/`
- **契約同步與驗證**：OpenAPI（後端匯出）→ 前端自動生成 TypeScript 型別（細項待補）

## 二、系統分層與模組邊界
- 採單一倉庫（Monorepo：`staffhub-backend/` ＋ `staffhub-frontend/`）。
- 後端採按業務功能分包（Package-by-Feature：`auth/`、`employee/`、`leave/`、`common/`、`config/`、`infra/`），業務邏輯放 `service/`（複雜純計算規則抽純計算類別以便毫秒級 JUnit 單測）。

## 三、資料模型與邏輯關聯（ER 圖）
- *（待後續討論：決定採現代標準或模擬企業強制規範，再建立 ER 圖與首版 Flyway Migration）*

## 四、認證、API 回傳與錯誤規範
- **認證機制（AuthN，詳見 `ADR-002`）**：Stateful Session Cookie（`STAFFHUB_SESSION`、`HttpOnly`、`SameSite=Lax`）＋ **Spring Session JDBC（PostgreSQL）**，支援多機共享與重啟保留；搭配 Spring Security SPA CSRF 防護（`XSRF-TOKEN` / `X-XSRF-TOKEN`）。
- **API 回傳格式（詳見 `ADR-003`）**：**混合分層制** — `401/403/404/500` 守住真實 HTTP 狀態碼；業務成功與業務拒絕／參數驗證統一回 `HTTP 200` ＋ 統一 JSON 信封 `{ status, message, data, traceId }`（`"00"` 成功、`"01"` 業務失敗）。
- **追蹤碼**：每次請求透過 `TraceIdFilter` 產生 UUID，同步注入 Logback MDC、`X-Trace-Id` Header 與回應 JSON `traceId`。

## 五、共用工具索引（Shared Utilities）
> 新增通用工具前請先查閱此表，避免重複造輪子；詳細簽名與用法以程式碼型別定義為準。

| 模組路徑 | 用途 | 適用情境 |
| :--- | :--- | :--- |
| *（尚無，隨開發逐步補齊）* | — | — |
