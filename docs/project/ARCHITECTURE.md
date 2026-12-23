# ARCHITECTURE：StaffHub 系統架構藍圖（L1）

> **狀態**：核心技術棧（[ADR-001](./adr/001-tech-stack.md)）、認證機制（[ADR-002](./adr/002-authentication-session-jdbc.md)）、API 回傳規範（[ADR-003](./adr/003-api-response-format.md)）、資料庫 Schema／Migration 規範（[ADR-004](./adr/004-db-schema-and-migration.md)）、前端 UI／工具鏈／分層錯誤處理規範（[ADR-005](./adr/005-frontend-ui-and-error-handling.md)）與站內通知／SSE 推播規範（[ADR-006](./adr/006-in-app-notification-sse.md)）皆已拍板。

> **快速索引（省 Token 按需精讀）**：一、技術棧與專案識別｜二、系統分層與模組邊界（Package-by-Feature、Mapper 拆分）｜三、資料模型與邏輯關聯（ER 圖）｜四、認證、API 回傳與錯誤規範｜五、共用工具索引（Shared Utilities）

---

## 一、技術棧與專案識別（已定案，詳見 `ADR-001`）
- **系統名稱**：StaffHub（後端 `com.staffhub` / `staffhub-backend`；前端 `staffhub-frontend`）
- **後端**：Java 25（JDK 25）＋ Spring Boot 4.1.3 ＋ Maven（`./mvnw`，Maven 3.10.2）＋ Lombok（BOM 託管，與 Java `record` 併用精簡樣板碼）＋ Apache Commons Lang 3（`3.22.0`，字串／通用工具如 `StringUtils`）＋ MapStruct（`1.6.3`，搭配 `lombok-mapstruct-binding` `0.2.0` 與 `-Amapstruct.defaultComponentModel=spring` 預設產生 Spring Bean 供建構子注入）＋ Spotless（對齊 IntelliJ 原生 `.editorconfig`：4 spaces、清未使用 import、import 順序與行尾衛生檢查）
  - 專案骨架：**強制由 Spring Initializr（`start.spring.io`）官方生成**至 `staffhub-backend/`
- **資料存取層**：MyBatis（`mybatis-spring-boot-starter` 4.1.0）
- **資料庫**：PostgreSQL 17 ＋ Flyway Migration（已於 `Spec-002` 導入：`V1` 收編 `SPRING_SESSION` 並關閉 `initialize-schema: never`，`V2` 建立認證與 RBAC 5 表；`application-prod.yml` 預設 `spring.flyway.enabled: false` 交由 DBA／獨立發版執行）
- **前端**：Vue 3（3.5）＋ TypeScript（6.0）＋ Vite（8.4）＋ Pinia ＋ Vue Router ＋ **Element Plus（`zh-tw`）＋ Tailwind CSS ＋ Axios ＋ `@vueuse/core` ＋ `es-toolkit` ＋ `dayjs`**（詳見 `ADR-005`）＋ Vitest ＋ Oxlint / ESLint ＋ Prettier
  - 專案骨架：**強制由 `npm create vue@latest` 官方生成**至 `staffhub-frontend/`
- **契約同步與驗證**：OpenAPI（`springdoc-openapi-starter-webmvc-ui:3.2.0`）→ 前端 `npm run sync:api` 自動生成 `src/types/api.generated.ts`（已於 `Spec-007` 完成）

## 二、系統分層與模組邊界
- 採單一倉庫（Monorepo：`staffhub-backend/` ＋ `staffhub-frontend/`）。
- 後端採按業務功能分包（Package-by-Feature：`auth/`、`department/`、`employee/`、`system/`、`audit/`、`leave/`、`notification/`、`common/`、`config/`、`infra/`），業務邏輯放 `service/`（複雜純計算規則抽純計算類別以便毫秒級 JUnit 單測）。
- **功能模組內部標準分層慣例（全模組統一遵守）**：
  - `controller/`（REST API 入口）、`service/`（業務邏輯與交易邊界）、`converter/`（MapStruct 物件轉換介面，命名 `XxxConverter` 以區隔 MyBatis `@Mapper`）、`mapper/`（MyBatis 介面）、`dto/`（對外 Request/Response record）、`entity/`（對應資料表模型）、`enums/`（列舉）、`constant/`（常數，如權限碼）、`security/`（安全主體與安全擴充）、`seed/`（開發環境種子資料）。
- **MyBatis Mapper 拆分規範（純原生手寫 XML，採業界混合折衷派；不導入 MyBatis Generator / MyBatis-Plus）**：
  - **核心主檔／交易表（具獨立生命週期）**：嚴格 **一表一 Mapper**（例如 `users` → `UserMapper`、`roles` → `RoleMapper`、`departments` → `DepartmentMapper`、`employees` → `EmployeeMapper`）。
  - **純多對多關聯表（無獨立生命週期）**：掛載於「擁有該關聯之主表 Mapper」，不單獨開 Mapper（例如 `user_roles` 掛 `UserMapper`、`role_permissions` 掛 `RoleMapper`、`department_managers` 掛 `DepartmentMapper`）。
  - **跨多表唯讀複雜查詢／報表**：單純查詢可放主查表 Mapper；若跨多張核心表且回傳專用 DTO/VO 之查詢增多，獨立拆出 `XxxQueryMapper`（輕量 CQRS）。

## 三、資料模型與邏輯關聯（ER 圖，規範詳見 `ADR-004`）
- **核心設計規則**：小寫 `snake_case`（表名複數）、`BIGINT GENERATED ALWAYS AS IDENTITY` 自增主鍵（對外業務編號另欄 `UNIQUE`）、語意英文狀態 `VARCHAR(32)`、`DECIMAL(10,2)`、`DATE` / `TIMESTAMP`（全系統統一台灣時間 `Asia/Taipei`，對應 Java `LocalDateTime`）、業務狀態優先不盲加 `deleted_at`、統一 4 稽核欄位（`created_at` / `updated_at` / `created_by` / `updated_by`）與必要之 `version` 樂觀鎖。
- **無物理外鍵（No Physical FK）護欄**：不建立 DB 物理外鍵；所有邏輯關聯欄位統一命名 `*_id`、強制建索引、於 Migration 註解與本節 ER 圖標明關聯，並由 Service `@Transactional` 檢核父紀錄存在與整合測試把關。
- **組織樹查詢與快取擴充策略**：`departments` 僅以 `parent_id` 作為唯一階層真相（不存冗餘 `path`/`level`），查詢時單次載入輕量部門清單交由純 Java `DepartmentTreeResolver` 展開子樹並以 `visited` 防環（杜絕 N+1 查詢）；讀取入口獨立封裝，保留後續導入共享快取（Spring Cache ＋ Redis）之零重構彈性。
- **邏輯 ER 圖（對應 `V1` ～ `V12`，虛線代表無物理 FK 之邏輯關聯；完整逐欄說明、型別、約束與索引詳見 [DATABASE.md](./DATABASE.md)）**：

```mermaid
erDiagram
    users ||..o{ user_roles : "邏輯關聯 user_id"
    roles ||..o{ user_roles : "邏輯關聯 role_id"
    roles ||..o{ role_permissions : "邏輯關聯 role_id"
    permissions ||..o{ role_permissions : "邏輯關聯 permission_id"
    users ||..o| employees : "邏輯關聯 user_id (1:1)"
    departments ||..o{ departments : "邏輯關聯 parent_id (樹狀)"
    departments ||..o{ employees : "邏輯關聯 department_id"
    departments ||..o{ department_managers : "邏輯關聯 department_id"
    employees ||..o{ department_managers : "邏輯關聯 employee_id"
    sys_menus ||..o{ sys_menus : "邏輯關聯 parent_id (樹狀)"
    users ||..o{ audit_logs : "邏輯關聯 actor_user_id"
    audit_logs ||..o{ audit_log_details : "邏輯關聯 audit_log_id"
    employees ||..o{ leave_requests : "邏輯關聯 employee_id"
    departments ||..o{ leave_requests : "邏輯關聯 department_id"
    users ||..o{ notifications : "邏輯關聯 recipient_user_id"

    users {
        bigint id PK
        varchar username UK
        varchar password_hash
        varchar status "ACTIVE/DISABLED/LOCKED"
        timestamp last_login_at
        bigint version
    }

    roles {
        bigint id PK
        varchar code UK "EMPLOYEE/MANAGER/HR/ADMIN"
        varchar name
    }

    permissions {
        bigint id PK
        varchar code UK "如 employee:self"
        varchar name
        varchar module
    }

    user_roles {
        bigint id PK
        bigint user_id "IDX"
        bigint role_id "IDX"
    }

    role_permissions {
        bigint id PK
        bigint role_id "IDX"
        bigint permission_id "IDX"
    }

    departments {
        bigint id PK
        varchar code UK
        varchar name
        varchar unit_type "COMPANY/DIVISION/TEAM"
        bigint parent_id "IDX"
        varchar status "ACTIVE/INACTIVE"
        bigint version
    }

    department_managers {
        bigint id PK
        bigint department_id "IDX"
        bigint employee_id "IDX"
        varchar manager_type "PRIMARY/DEPUTY"
    }

    employees {
        bigint id PK
        varchar employee_no UK
        bigint user_id UK "IDX"
        bigint department_id "IDX"
        varchar full_name
        varchar email UK
        varchar phone
        varchar job_title "老闆/副老闆/處長/組長/組員"
        varchar employment_status "ACTIVE/ON_LEAVE/RESIGNED"
        date hire_date
        date resign_date
        bigint version
    }

    sys_params {
        bigint id PK
        varchar group_code UK
        varchar param_key UK
        varchar param_label
        int sort_order
        boolean enabled
        boolean is_system
    }

    sys_menus {
        bigint id PK
        bigint parent_id "IDX"
        varchar code UK
        varchar title
        varchar menu_type "DIR/MENU"
        varchar path
        boolean visible
        boolean enabled
    }

    audit_logs {
        bigint id PK
        varchar trace_id "IDX"
        bigint actor_user_id "IDX"
        varchar actor_username
        varchar module "IDX"
        varchar action
        varchar target_type
        varchar target_id
        jsonb before_data
        jsonb after_data
        timestamp created_at "IDX"
    }

    audit_log_details {
        bigint id PK
        bigint audit_log_id "IDX"
        varchar field_name "IDX"
        varchar field_label
        text before_value
        text after_value
    }

    leave_requests {
        bigint id PK
        varchar leave_no UK
        bigint employee_id "IDX"
        bigint department_id "IDX"
        varchar leave_type
        date start_date
        varchar start_period "FULL/AM/PM"
        date end_date
        varchar end_period "FULL/AM/PM"
        decimal total_days
        varchar status "PENDING/APPROVED/REJECTED/CANCELLED"
        bigint reviewer_employee_id
        int version
    }

    notifications {
        bigint id PK
        bigint recipient_user_id "IDX"
        varchar category "LEAVE/SYSTEM"
        varchar level "ACTION/INFO"
        varchar title
        varchar source_type
        bigint source_id
        timestamp read_at
        timestamp resolved_at
    }
```

## 四、認證、API 回傳與錯誤規範
- **認證機制（AuthN，詳見 `ADR-002`）**：Stateful Session Cookie（`STAFFHUB_SESSION`、`HttpOnly`、`SameSite=Lax`）＋ **Spring Session JDBC（PostgreSQL）**，支援多機共享與重啟保留；搭配 Spring Security SPA CSRF 防護（`XSRF-TOKEN` / `X-XSRF-TOKEN`）。
- **API 回傳格式（詳見 `ADR-003`）**：**混合分層制 ＋ 單一 `ApiResponse<T>`（`{ status, message, data, errors, traceId }`）** — 安全與系統層守住真實 HTTP `401/403/404/500`（`status` 直接對齊 `"401"/"403"/"404"/"500"`）；業務層統一回 `HTTP 200` 並細分 `"00"` 成功、`"01"` 查無資料、`"02"` 輸入參數錯誤（明細放 `errors` 陣列）、`"03"` 業務規則錯誤（`data` 永遠僅承載成功 DTO）。
- **追蹤碼**：每次請求透過 `TraceIdFilter` 產生 UUID，同步注入 Logback MDC、`X-Trace-Id` Header 與回應 JSON `traceId`。

## 五、共用工具索引（Shared Utilities）
> 新增通用工具前請先查閱此表，避免重複造輪子；詳細簽名與用法以程式碼型別定義為準。

| 模組路徑 | 用途 | 適用情境 |
| :--- | :--- | :--- |
| `com.staffhub.common.api.ApiResponse`、`ApiStatus`、`FieldErrorDetail` | 統一 5 欄位 API 回應信封（`status`/`message`/`data`/`errors`/`traceId`）與狀態碼 Enum | 所有 REST Controller 回應與安全／例外處理器（禁硬寫魔法字串） |
| `com.staffhub.common.exception.BusinessException`、`ResourceNotFoundException` | 業務規則拒絕（`"03"`）與查無資料（`"01"`）標準例外 | Service 層業務防呆，由 `GlobalExceptionHandler` 統一轉成 `HTTP 200` 信封 |
| `com.staffhub.common.exception.GlobalExceptionHandler` | 全域例外攔截與 500 脫敏輸出 | 自動攔截業務例外、`@Valid` 參數錯誤、403、404 與未預期例外 |
| `com.staffhub.common.web.TraceIdContext`、`TraceIdFilter` | 請求追蹤碼（`X-Trace-Id`）白名單驗證、SLF4J MDC 綁定與清理 | 全請求追蹤、日誌關聯與 `ApiResponse` 自動帶入 `traceId` |
| `com.staffhub.auth.constant.PermissionCodes` | 集中定義精簡功能權限碼常數（`employee:self` 等 11 碼） | Controller `@PreAuthorize("hasAuthority(...)")` 授權檢查（禁硬寫魔法字串） |
| `com.staffhub.auth.service.SessionTerminationService` | 透過 Spring Session `FindByIndexNameSessionRepository` 依帳號強制清除所有活躍 Session | 員工離職、停權或強制踢除跨裝置／多機 Session（禁手寫 SQL 刪 `SPRING_SESSION`） |
| `staffhub-frontend/src/api/client.ts`（`apiClient`、`httpClient`、`ApiClientError`、`registerErrorNotifier`、`registerUnauthorizedHandler`） | 共用 Axios 實例：自動帶 Cookie 憑證、SPA CSRF 自動讀取／握手、五欄位信封解包、401 攔截與全域錯誤 Toast 通知（支援 `silentError`） | 全前端所有 API 呼叫（禁止元件或 Store 直接使用裸 `axios`／`fetch`） |
| `staffhub-frontend/src/composables/useFormAction.ts`（`useFormAction`、`useAsyncAction`） | 統一管理非同步 `loading`、後端 `"02"` 欄位驗證錯誤自動映射至 `fieldErrors` 與錯誤摘要狀態 | 所有前端表單提交與非同步按鈕操作（禁止每頁重複手寫 `try/catch` 與欄位錯誤迴圈） |
| `staffhub-frontend/src/composables/useConfirmAction.ts`（`useConfirmAction`） | 封裝 `ElMessageBox.confirm` 二次確認彈窗 ＋ `useAsyncAction` loading 與成功 Toast | 停用部門、停權帳號、刪除或重要狀態變更等二次確認操作 |
| `staffhub-frontend/src/composables/useTheme.ts`（`useTheme`） | 基於 `@vueuse/core` `useDark` 同步 `html.dark` 深淺主題並持久化至 `localStorage` | 全站深淺色模式切換（配合 `src/styles/tokens.css` 與 Element Plus 深色變數） |
| `staffhub-frontend/src/components/layout/AppLayout.vue`、`common/PageContainer.vue`、`common/StatusTag.vue`、`common/PermissionGuard.vue`、`common/ThemeToggleButton.vue`、`common/FilterBar.vue`、`common/DataTableCard.vue`、`common/FormDialog.vue` | 風格 A 企業後台主框架（權限側邊欄、麵包屑、主題切換）、標準頁框、業務狀態徽章、權限顯隱、列表篩選列、表格＋分頁卡片與標準表單彈窗外殼 | 所有登入後業務頁面（避免重寫版型、分頁與彈窗外殼，詳見 `ADR-005`） |
| `staffhub-frontend/src/styles/tokens.css`、`src/styles/components.css` | 全站 Design Tokens（`--sh-*` 與 `--el-*` 對齊、放大繁中字級、深淺雙模式）與語意化共用樣式類別（`.sh-surface-card`、`.sh-muted-text`、`.sh-mono-code`、`.sh-section-label`、`.sh-code-block`、`.sh-table-actions`、`.sh-card-footer`、`.sh-select-card`、`.sh-perm-group`、`.sh-master-detail`） | 所有前端頁面與共用元件（禁止散落 `text-xs` / `text-sm` 覆蓋字級或硬編碼色碼） |
| `staffhub-frontend/src/router/redirect.ts`（`sanitizeRedirectPath`） | 驗證站內安全重導向路徑，阻擋外站 URL 與 `/login` 迴圈 | 登入導回與 401 未授權跳轉 |
| `staffhub-frontend/src/utils/date.ts`（`formatDate`、`formatDateTime`） | 封裝 `dayjs` 統一日期與時間顯示格式（對齊 `ADR-004` `Asia/Taipei`） | 全前端日期／時間顯示（禁止引入 `moment.js`） |
| `staffhub-frontend/src/api/params.ts`、`src/stores/metadata.ts`（`useMetadataStore`） | 統一取得並快取 `/api/auth/metadata`（角色／權限中文）與 `/api/params?groups=...`（系統字典選項），支援登出／401 自動 `reset()` | 所有頁面顯示角色名稱、狀態標籤（`StatusTag` 傳 `group` prop）與業務下拉選項 |
| `com.staffhub.system.service.MenuTreeResolver`、`staffhub-frontend/src/api/menus.ts`、`src/stores/menu.ts`（`useMenuStore`）、`src/constants/menuIcons.ts` | 後端純 Java 選單組樹／權限過濾／空目錄裁剪／BFS 防環工具；前端圖示白名單與選單樹快取（含麵包屑路徑推導與登出 `reset()`） | 側邊欄多層動態選單渲染與 `/admin/menus` 樹狀維護（`Spec-006`） |
| `com.staffhub.common.dto.PageResponse<T>`、`staffhub-frontend/src/composables/useUrlListQuery.ts` | 後端統一分頁回應 DTO（`items`/`page`/`size`/`total`/`totalPages`，`page>=1`、`size` 1～100）；前端列表篩選條件與分頁 URL query 同步 composable（`router.replace`、省略空值與預設值） | 所有分頁列表 API 與前端列表頁（`/admin/users`、`/employees`、`/admin/params`、`/admin/audit-logs` 等） |
| `com.staffhub.config.MustChangePasswordFilter`、`com.staffhub.auth.config.LoginSecurityProperties` | 強制改密後端護欄（`mustChangePassword=true` 時除白名單外一律回 `403`）與登入失敗暫時鎖定組態（`staffhub.security.login.*`） | 認證安全基線（`Spec-008`） |
| `com.staffhub.audit.*`（`AuditLogService`、`AuditLogCommand`、`@AuditField`、`AuditFieldLabelResolver`） | 嚴格 Append-only 操作稽核紀錄（集中脫敏、`Propagation.REQUIRED` 強一致寫入、白名單反射產出欄位中文 Diff 並寫入 `audit_log_details`） | 所有關鍵異動業務 Service（`Spec-007`、`V10`） |
| `com.staffhub.notification.*`（`NotificationService`、`NotificationTargetResolver`、`NotificationPushPort`、`SseNotificationPushAdapter`）、`src/stores/notification.ts`、`src/composables/useNotificationStream.ts` | 跨模組站內通知門面（`REQUIRED` 強一致寫入＋`AFTER_COMMIT` SSE 即時推播、`ACTION` 自動結案同步、直屬優先向上遞補解析）；前端鈴鐺紅點、登入聚合彈窗（`sessionStorage` 防 F5 重複）、`/notifications` 整頁列表 | 所有表單／簽核模組通知接入（`Spec-011`、`ADR-006`、`V12`） |

### 系統參數與 Metadata 使用規則（`Spec-005`）
1. **單一資料來源**：角色與權限中文說明一律透過 `GET /api/auth/metadata` 同步自 `roles`／`permissions` 表，**嚴禁**在 `sys_params` 複製一份，也禁止在前端頁面新寫硬編碼 `ROLE_LABELS`。
2. **新增業務下拉／狀態字典**：新功能若需要可維護的下拉選項或顯示名稱，一律於 Flyway Migration 預置 `sys_params`（核心狀態碼標記 `is_system = TRUE`），前端透過 `useMetadataStore().fetchParamGroups([...])` 讀取，並保留合理 fallback。
3. **快取一致性**：後台 `/admin/params` 異動後自動重刷對應群組快取；使用者登出或 401 失效時由 `authStore` 同步呼叫 `useMetadataStore().reset()`，避免跨帳號殘留快取。
4. **API 路徑慣例**：`client.ts` 未設 `baseURL: '/api'`，所有前端 `api/*.ts` 呼叫一律以完整 `/api/...` 開頭以利 Vite dev proxy 正確轉發。
