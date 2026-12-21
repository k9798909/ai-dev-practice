# PROGRESS：開發進度與交接狀態（L3）

> 每次完成里程碑或跨對話交接時同步更新本檔，讓新對話或新 AI 角色能秒速接棒。

---

## 目前所處階段
- **Phase 1｜`Spec-006` RBAC 角色重構與職責分離已完成實作與審查（分支 `feat/006-rbac-role-redesign`，待開 PR 合併）**：新增 Flyway `V5__refine_rbac_roles_and_permissions.sql`（5 角色 × 7 權限碼、14 筆 `role_permissions`，未改動 `V2`），完成 `IT_ADMIN`／`HR_STAFF`／`HR_MANAGER` 職責分離、老闆去 `ADMIN` 化（`boss` 掛 `HQ`）與前後端全面對齊；後端 75 項測試（含 `spotless:check`）與前端 15 檔 70 項測試（含 `type-check` / `lint` / `build`）全綠，0-Token 紅旗預掃與獨立高階唯讀 Reviewer（`APPROVE`，Blocking: 0｜Minor: 2）皆通過。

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
- [x] 拍板資料庫 Schema 規範與 Migration 策略並立檔 `ADR-004`（已合併 `master`）
- [x] 定稿 `PRD.md`（MVP 範圍、公司→處→組組織模型、4 角色權限矩陣與 Global Non-Goals），並於 `ARCHITECTURE.md` 繪製首版邏輯 ER 圖與建立 `DATABASE.md`（完整 10 張資料表逐欄字典，已合併 `master`）
- [x] 完成 `Spec-002`（PR #3 已合併 `master`）：導入 Flyway（`V1` 收編 `SPRING_SESSION`、`V2` 認證與 RBAC 5 表 ＋ 精簡 5 功能權限碼）、MyBatis `UserMapper`／`RoleMapper`（混合折衷派）、登入／登出／`/api/auth/me`、`SessionTerminationService`、`DevDataSeeder`，並完成全系統時間型別對齊（`TIMESTAMP` ＋ Java `LocalDateTime` ＋ 鎖定 `Asia/Taipei`）與標準模組分層
- [x] 完成後端 SPA CSRF 強化（PR #4 已合併 `master`）：新增 `CsrfCookieFilter` 掛載於 `BasicAuthenticationFilter` 之後自動觸發下發 `XSRF-TOKEN` Cookie（保留 `CsrfController` 供未登入首次握手），補齊真實資料庫整合測試，`.\mvnw.cmd spotless:apply clean verify` 53 項測試 ＋ `spotless:check` 全綠
- [x] 完成 Vue 3 前端認證基底串接 `Spec-002` 並立檔 `ADR-005`（PR #5 已合併 `master`）：導入 `axios`、`element-plus`（`zh-tw`）、`@element-plus/icons-vue`、`tailwindcss`、`@vueuse/core`、`es-toolkit`、`dayjs`；封裝統一 Axios API Client（`withCredentials`、自動 `XSRF-TOKEN` 讀取與缺 Cookie 自動握手、ADR-003 五欄位信封解包、401 攔截與全域錯誤 Toast）、`useFormAction`/`useAsyncAction`、Pinia `useAuthStore`、Vue Router 守衛與防開放重導向、Element Plus 登入頁與主頁，`type-check` / `lint` / `test:unit`（8 檔 40 項）/ `build` 全綠
- [x] 完成前端風格 A 雙主題設計系統與高頻共用元件封裝（分支 `feat/frontend-design-system`，PR #7）：建立 `src/styles/tokens.css`（淺色商務藍／深色石板藍雙主題 Design Tokens 同步對齊 Element Plus `--el-*`）與 `src/styles/components.css`（4 層樣式治理、告別模板 class 接龍）；新增 `useTheme`、`useConfirmAction`、`AppLayout`（權限側邊欄、麵包屑、深淺模式切換與使用者選單）、`PageContainer`、`StatusTag`、`PermissionGuard`、`ThemeToggleButton` 並重構 `LoginView` / `HomeView`，同步更新 `ADR-005`、`ARCHITECTURE.md`、`AGENTS.md` 與 `PROGRESS.md`，前端 12 檔 56 項測試 ＋ `lint` / `type-check` / `build` 全綠

- [x] 完成 `Spec-003` 組織部門樹前後端實作（分支 `feat/003-department-tree`）：新增 `V3__init_departments.sql`（單表 `departments`，`department_managers` 延後至 `Spec-004` 後）、純 Java `DepartmentTreeResolver`、MyBatis `DepartmentMapper`、`DepartmentService`（三層階層規則、樂觀鎖、啟停狀態機）、`DepartmentController`（`PermissionCodes.DEPARTMENT_MANAGE` 授權與防停用外洩）、`DevDepartmentDataSeeder`，以及前端 `departments.ts`、`/departments` 路由與左右主從式組織樹頁面（`DepartmentListView` ＋ `DepartmentFormDialog`），後端 64 項測試與前端 13 檔 64 項測試全綠
- [x] 完成 `Spec-004` 員工主檔、多主管指派與階層資料範圍前後端實作（PR #12 已合併 `master`，`497599c`）：新增 `V4__init_employees_and_managers.sql`（`employees` ＋ `department_managers`）、`PageResponse`、`DepartmentTreeResolver.collectSelfAndDescendantIds`（BFS 防環）、`DepartmentManager` CRUD 與停用部門雙重防呆、`Employee` CRUD／狀態機／離職同交易自動解除主管／階層 Data Scope 防越權 403、`DevEmployeeDataSeeder`，以及前端 `employees.ts`、`/employees`、`/profile`、`AppLayout` 導覽與 `DepartmentListView` 單位主管區塊；後端 68 項測試（含 `spotless:check`）、前端 14 檔 67 項測試（含 `type-check`/`lint`/`build`）、0-Token 紅旗預掃與獨立唯讀 Reviewer（`APPROVE`）皆通過
- [x] 完成 `Spec-005` 系統帳號開通、啟停、重設密碼與 RBAC 角色權限管理前後端實作（分支 `feat/005-admin-users-rbac`）：擴充 `com.staffhub.auth`（`AdminUserController`、`AdminRoleController`、`AdminUserService`、`AdminRoleService`、`UserMapper`／`RoleMapper`／`EmployeeMapper` 原子綁定與 `FOR UPDATE` 併發防鎖死護欄、登入 `username` 小寫一致化、`SessionTerminationService` 即時踢除活躍 Session），以及前端 `admin.ts`、`/admin/users`（含開通／角色／重設密碼 Dialog）、`/admin/roles`（角色權限矩陣與 `ADMIN` 鎖定 `system:admin`）、`AppLayout` 啟用導覽與 `LoginView` 即時小寫化；後端 75 項測試（含 `spotless:check`）、前端 15 檔 70 項測試（含 `type-check`/`lint`/`build`）、0-Token 紅旗預掃與高階唯讀 Reviewer（`APPROVE`）皆通過
- [x] 完成 `Spec-006` RBAC 角色重構與職責分離（分支 `feat/006-rbac-role-redesign`）：新增 `V5__refine_rbac_roles_and_permissions.sql`（保留既有 `id` 與 `user_roles`，將 `ADMIN`→`IT_ADMIN`、`HR`→`HR_STAFF`、新增 `HR_MANAGER`，拆分 `employee:read`/`employee:write`/`department:read` 並移除 `employee:manage`），更新 `PermissionCodes`、`AdminUserService`/`AdminRoleService` 防鎖死護欄、`EmployeeController`/`EmployeeService`/`DepartmentController`/`DepartmentManagerController`、`DevDataSeeder`/`DevEmployeeDataSeeder`（6 組帳號：`it-admin`/`boss`/`hr-manager`/`hr-staff`/`manager`/`employee`）及前端路由守衛、側邊欄與各頁面權限控制，並同步 `PRD.md`、`DATABASE.md`、`PROGRESS.md`、`AGENTS.md`；後端 75 項測試、前端 15 檔 70 項測試、0-Token 預掃與高階唯讀 Reviewer（`APPROVE`）全通過

## 接下來待辦（Next Steps）
- [ ] 補齊 OpenAPI（`springdoc`）＋ 前端 `sync:api`、根目錄統一 `verify` 指令與 GitHub Actions CI
- [ ] 規劃 Phase 2 擴充功能（如請假申請與簽核、公司公告、帳號／角色管理等）

## 待決事項 / 備忘
- 本機環境皆已就緒：Temurin JDK `25.0.5.1 LTS`、Node.js `v26.15.0`、Docker `29.10.2`（Compose `v5.8.1`）、GitHub CLI `2.106.1`。
- 考量公司 GitHub 權限隔離，`gh` 全域維持不登入狀態，改採「**單一 Repo 最小權限 Fine-grained PAT（存於本機 `.env` 之 `GH_PR_TOKEN`）＋ `.agents/skills/create-pr/` 隔離腳本**」安全推送功能分支與自動開立 PR（嚴守 L0 紅線，合併仍由人類於 GitHub 手動執行）。
- 提醒：若在未重啟的舊終端機／IDE 視窗執行 Maven，記得設定系統 `JAVA_HOME` 指向 JDK 25 並重開終端機／IDE，避免抓到舊的 JDK 21。
