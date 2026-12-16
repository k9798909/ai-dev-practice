# ADR-001：核心技術棧與官方骨架生成原則

- **日期**：2026-12-16
- **狀態**：已採納
- **決策者**：架構師

---

## 一、背景（Context）
本專案目標為透過全 AI 開發流程打造企業內部員工系統，需要一套強型別、貼近企業實務且具備完整 CLI 驗證工具鏈的前後端與資料庫技術棧；同時避免 AI 手工拼湊設定檔導致版本或專案結構不標準。

## 二、最終決定（Decision）

### 1. 核心技術棧與專案命名
- **系統名稱**：**StaffHub**（企業內部員工系統）
  - 後端 Maven 座標：`Group = com.staffhub`、`Artifact = staffhub-backend`、`Package = com.staffhub`
  - 前端專案名：`staffhub-frontend`
- **後端**：**Java 25（JDK 25）** ＋ **Spring Boot 4.x** ＋ **Maven（使用 Maven Wrapper `./mvnw`）**
- **資料庫**：**PostgreSQL**（初期先不導入 Flyway 與 Testcontainers，待 SQL Schema 設計定案與 CI 階段再依序補上）
- **資料存取層**：**MyBatis**（`mybatis-spring-boot-starter` 4.0.x，對齊 Spring Boot 4 / Spring Framework 7）
- **前端**：**Vue 3** ＋ **TypeScript** ＋ **Vite**

### 2. 官方骨架生成鐵律（嚴禁 AI 手刻假骨架）
- **後端初始化**：一律透過 **Spring Initializr（`start.spring.io`）** 官方產生器建立 `staffhub-backend/` 基礎專案（含官方 `mvnw`、`pom.xml` 與標準目錄結構）。
- **前端初始化**：一律透過 **Vue 官方腳手架（`npm create vue@latest`）** 建立 `staffhub-frontend/` 基礎專案（含 TypeScript、Pinia、Vue Router、ESLint、Vitest 等官方配置）。

## 三、影響與約束（Consequences & Guardrails）
1. **Spring Boot 4 × MyBatis 版本對齊**：必須使用相容 Spring Boot 4 / Spring Framework 7 的 `mybatis-spring-boot-starter` 4.x 版本，禁止誤引舊版 3.x Starter。
2. **MyBatis 專屬 AI 防雷護欄（對應筆記 06）**：
   - 100% 強制參數綁定（`#{param}`），**嚴禁使用 `${param}`** 與 SQL 字串拼接（後續納入靜態掃描攔截）。
   - 因手寫 SQL 無 JPA `ddl-auto=validate`，**每支 Mapper 皆須具備接獨立 PostgreSQL 測試 DB（如 `hr_test`）的整合測試**，確保 `mvn verify` 能抓出欄位拼錯或型別不符（未來接 CI 再導入 Testcontainers）。
   - 複雜 SQL 集中管理於 Mapper XML，禁止在 Service 拼接長段 SQL。
3. **本機環境需求**：開發機須配置 JDK 25、Node.js（LTS）與 PostgreSQL（開發庫與測試庫分開）。
4. **Spring Initializr 初期最小依賴（5 個）**：`Spring Web`、`Validation`、`Spring Security`、`MyBatis Framework`、`PostgreSQL Driver`（`Flyway`、`Actuator`、`Testcontainers` 視後續階段再引入）。
   - *後續核准新增依賴／建置插件*：`Spring Session JDBC`（見 `ADR-002`）、`Lombok`（2026-12-16 核准，採 Spring Boot BOM 託管版本，與 Java 25 `record` 併用減少樣板碼；不可變 DTO 優先維持 `record`）、`spotless-maven-plugin`（2026-12-16 核准，對齊 IntelliJ 原生 `.editorconfig` 執行 4 空白縮排、移除未使用 import、import 排序與尾端空白檢查，綁定於 `verify` 階段）。
5. **待後續 ADR 補齊項目**：認證機制（Session vs. JWT）、API 回傳格式（HTTP 狀態碼 vs. 200 業務信封碼）、DB Schema 規範風格（現代標準 vs. 企業強制規範）。
