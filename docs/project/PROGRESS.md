# PROGRESS：開發進度與交接狀態（L3）

> 每次完成里程碑或跨對話交接時同步更新本檔，讓新對話或新 AI 角色能秒速接棒。

---

## 目前所處階段
- **Phase 1｜核心基礎設施與 ADR-001～004 定案**：`Spec-001` 後端核心基礎設施已合併回 `master`（`5d9997b`），並於分支 `docs/adr-004-db-schema` 完成 `ADR-004`（現代精確型別 ＋ 無物理 FK 護欄 ＋ `BIGINT` 自增主鍵 ＋ 業務狀態優先 ＋ Flyway Migration 策略），即將進入 Flyway 導入與 `Spec-002`（認證登入與 RBAC）。

## 已完成項目
- [x] 建立通用學習筆記總目錄與第 01～08 章（`docs/learning-notes/`）
- [x] 建立 Git 基本防呆檔（`.gitignore`、`.gitattributes`）、`.github/PULL_REQUEST_TEMPLATE.md` 與根目錄 `README.md`
- [x] 建立第 2 章 L0～L3 Context 檔案骨架（`AGENTS.md`、`.agents/rules/`、`docs/project/`、`specs/`）
- [x] 拍板核心技術棧並立檔 `ADR-001`（Spring Boot 4 ＋ JDK 25 ＋ Maven ＋ MyBatis ＋ PostgreSQL ＋ Vue 3 TS，並明定採官方產生器建立骨架）
- [x] 使用 Spring Initializr（`start.spring.io`）生成 `staffhub-backend/`（Spring Boot `4.1.3`、JDK `25`、`mybatis-spring-boot-starter` `4.1.0`）
- [x] 使用 `npm create vue@latest` 生成 `staffhub-frontend/`（Vue 3 + TS + Pinia + Vue Router + Vitest + Oxlint/ESLint + Prettier），`type-check`、`lint`、`test:unit`、`build` 全數通過
- [x] 建立 `docker-compose.yml`（PostgreSQL 17 含 `staffhub_dev` 與 `staffhub_test` 雙庫）、`.env.example` 與後端 `application-dev.yml` / `application-test.yml`，並通過 `.\mvnw.cmd test` 真實連線驗證
- [x] 拍板認證機制（Session Cookie ＋ Spring Session JDBC）並立檔 `ADR-002`
- [x] 拍板 API 回傳與錯誤規範（混合分層 `HTTP 401/403/404/500` ＋ `200` 業務信封碼）並立檔 `ADR-003`
- [x] 完成 `Spec-001` 後端核心基礎設施並合併回 `master`（`5d9997b`）：Spring Session JDBC ＋ `SecurityConfig`（SPA CSRF / `SameSite=Lax`）＋ `ApiResponse` ＋ `TraceIdFilter` ＋ `GlobalExceptionHandler` ＋ Lombok 導入，經獨立 Reviewer 審查與修正，35 項單元與整合測試全綠
- [x] 建立根目錄 `.editorconfig`、導入 `spotless-maven-plugin`（對齊 IntelliJ 原生排版之基礎衛生檢查，綁定 `verify`）、寫入 L0 格式與繁體中文 Javadoc 規範，並為後端 14 支主程式補齊繁體中文 Javadoc（`.\mvnw.cmd spotless:apply verify` 全綠）
- [x] 拍板資料庫 Schema 規範與 Migration 策略並立檔 `ADR-004`（現代精確型別 ＋ 無物理外鍵 4 條護欄 ＋ `BIGINT` 自增主鍵 ＋ 業務狀態優先與 4 稽核欄位 ＋ 導入 Flyway 收編 `SPRING_SESSION`）

## 接下來待辦（Next Steps）
- [ ] 合併 `docs/adr-004-db-schema`（或一併納入下一張實作分支）
- [ ] 細化 `PRD.md` 並撰寫 `specs/002-...`（導入 Flyway 收編 `SPRING_SESSION` ＋ 認證登入／登出／`/api/auth/me` 與 RBAC 權限模型）
- [ ] 補齊 OpenAPI（`springdoc`）＋ 前端 `sync:api`、根目錄統一 `verify` 指令與 GitHub Actions CI

## 待決事項 / 備忘
- 本機環境皆已就緒：Temurin JDK `25.0.5.1 LTS`、Node.js `v26.15.0`、Docker `29.10.2`（Compose `v5.8.1`）、GitHub CLI `2.106.1`。
- 考量公司 GitHub 權限隔離，`gh` 維持不登入狀態，PR 採網頁手動建立（自動套用 `.github/PULL_REQUEST_TEMPLATE.md`）；未來若需 CLI 自動開 PR 再改用單一 Repo Fine-grained PAT。
- 提醒：若在未重啟的舊終端機／IDE 視窗執行 Maven，記得設定系統 `JAVA_HOME` 指向 JDK 25 並重開終端機／IDE，避免抓到舊的 JDK 21。
