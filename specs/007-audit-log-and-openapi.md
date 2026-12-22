# Spec-007：操作稽核日誌（Audit Log）與 OpenAPI / `sync:api`

- **狀態**：已實作完成並通過 Reviewer（`APPROVE`）（分支 `feat/007-audit-log-and-openapi`，待開 PR／合併）
- **對應分支**：`feat/007-audit-log-and-openapi`（單一 PR 完成 Audit Log ＋ OpenAPI / `sync:api`）
- **風險分級**：**Tier 1（標準）**（涉及新增 `audit:read` 權限碼、寫入稽核資料與後台敏感操作記錄，需嚴格把關脫敏與權限隔離；不變更登入驗證與 Session 機制）
- **相關 ADR**：[ADR-002](../docs/project/adr/002-authentication-session-jdbc.md)、[ADR-003](../docs/project/adr/003-api-response-format.md)、[ADR-004](../docs/project/adr/004-db-schema-and-migration.md)、[ADR-005](../docs/project/adr/005-frontend-ui-and-error-handling.md)

---

## 一、功能目標與使用者故事（User Stories）

### Part A：操作稽核日誌（Audit Log）
- 身為 **系統管理員（`system:admin`）**，我想要查詢後台關鍵異動的操作紀錄（含操作者、時間、來源 IP、`trace_id`、目標對象與改前／改後快照 Diff），以便在異常變更或資安稽核時快速追蹤「誰在什麼時候改了什麼」。
- 身為 **開發／維運人員**，我想要透過 `trace_id` 把前端錯誤訊息、後端 Log 與資料庫 `audit_logs` 串聯起來，以便縮短問題排查時間。

### Part B：OpenAPI / `sync:api`
- 身為 **前後端開發者**，我想要後端自動匯出 OpenAPI 3 規格並透過前端 `npm run sync:api` 自動生成 TypeScript 型別定義，以便減少前後端 DTO 欄位不同步與手動維護成本。

---

## 二、明確不做的範圍（Non-Goals）

- **不記錄純讀取（`GET`）操作**與一般靜態資源請求，避免稽核表無上限膨脹。
- **不提供任何修改／刪除 `audit_logs` 的 API 或後台操作**（嚴格 Append-only）。
- **不做稽核日誌冷熱分層、定期歸檔或 CSV/Excel 匯出**（留待後續有合規需求再補）。
- **不在本階段納入登入成功／登出／登入失敗鎖定紀錄**（登入安全基線屬下一階段「帳號安全基線」待辦，避免單張 Spec 過度膨脹；但 schema 保留 `actor_user_id` 可為 `null` 以利未來擴充）。
- **不在本階段強制改寫既有所有前端 `src/api/*.ts`**：`sync:api` 先建立生成管線與 `src/types/api.generated.ts`，並於新增的 `auditLogs.ts` 示範引用；既有 API 採漸進遷移。
- **不在 `prod` Profile 暴露 Swagger UI 與 `/v3/api-docs`**。

---

## 三、角色權限矩陣（必填）

| 動作 / 端點 | 未登入 | `EMPLOYEE` / `MANAGER` / `HR_STAFF` / `HR_MANAGER` | `IT_ADMIN`（預設含 `audit:read`） | 資料範圍限制（防 IDOR） |
| :--- | :---: | :---: | :---: | :--- |
| `GET /api/admin/audit-logs` | ❌ (401) | ❌ (403) | ✅ | 僅回傳摘要欄位（不一次回傳巨量 `beforeData` / `afterData`） |
| `GET /api/admin/audit-logs/{id}` | ❌ (401) | ❌ (403) | ✅ | 單筆詳情，回傳已脫敏之 `beforeData`、`afterData` 與 `changedFields` |
| `PUT / PATCH / DELETE /api/admin/audit-logs/**` | ❌ (401) | ❌ (403) | ❌ (405 / 不存在) | Append-only，無任何異動端點 |
| `/v3/api-docs`、`/swagger-ui/**` | 依 Profile | 依 Profile | 依 Profile | 僅 `dev` / `test` 開啟；`prod` 強制關閉 |

> [!NOTE]
> 已拍板新增獨立權限碼 `PermissionCodes.AUDIT_READ`（`audit:read`）：`V8` 預設授予 `IT_ADMIN` 以確保開箱可用，同時與 `system:admin` 解耦，後續若新增獨立「稽核員」角色即可只授予 `audit:read` 而無後台修改權。

---

## 四、業務規則

### Part A：稽核日誌規則
1. **實作方式與交易一致（強一致）**：
   - **採 Service 層顯式呼叫 `AuditLogService.record(...)`，不採 DAO（Mapper）層 AOP**：避免遺失業務語意（如 `RESET_PASSWORD` vs `STATUS_CHANGE`）、多表異動碎裂成無意義明細、或因反射撈舊快照導致脆弱與難維護。
   - **優先複用記憶體快照（減少額外查詢）**：`before` 直接複用既有存在性／樂觀鎖查詢結果；`after` 優先使用新建物件、更新後組裝的 DTO 或記憶體狀態變更 Map（`CREATE` / `DELETE` / 單表 `UPDATE` 原則上零額外 DB 查詢），僅在多表關聯重整且原本未撈最終結果時才補一次主鍵查詢。
   - `AuditLogService.record(...)` 使用 `Propagation.REQUIRED` 加入業務 `@Transactional` 交易；業務成功 → 稽核紀錄一定寫入，業務拋例外回滾 → 稽核紀錄一併回滾，不產生「假成功」紀錄。
2. **Trace ID 與操作者快照**：
   - `trace_id` 直接取自 `TraceIdContext.current()`（若背景任務／測試無 MDC，fallback `TraceIdContext.generate()`）。
   - `actor_username` 與 `target_label` 存快照字串，避免後續帳號改名或目標資料變動導致歷史紀錄失真。
3. **集中式敏感欄位脫敏（`AuditDataSanitizer`）**：
   - 寫入 `before_data` / `after_data` 前，一律經由 `AuditDataSanitizer` 遞迴處理 Map / List / DTO 序列化結果。
   - Key（不分大小寫）若匹配敏感關鍵字：`password`、`passwordHash`、`newPassword`、`oldPassword`、`token`、`secret`、`csrf`、`sessionId`、`cookie`，其值一律覆蓋為 `"***"`。
   - 嚴禁各業務 Service 各自手寫脫敏邏輯。
4. **快照與 Diff 規則**：
   - `CREATE`：`before_data = null`、`after_data = 新建快照`。
   - `UPDATE` / `STATUS_CHANGE` / `UPDATE_ROLES` / `UPDATE_PERMISSIONS`：`before_data = 變更前快照`、`after_data = 變更後快照`。
   - `RESET_PASSWORD`：`before_data = null`（或僅含帳號狀態）、`after_data = { "passwordReset": true, "sessionsRevoked": <count> }`（絕不記錄明文或雜湊密碼）。
   - `DELETE`：`before_data = 刪除前快照`、`after_data = null`。
   - 詳情端點 `GET /api/admin/audit-logs/{id}` 由後端計算 `changedFields`（扁平鍵值對比，回傳 `{ field, before, after }` 陣列），前端預設優先高亮有變更欄位。
5. **第一波納入稽核的既有寫入點**：
   - **帳號與 RBAC**：`AdminUserService`（開通、編輯角色、啟停狀態變更、重設密碼）、`AdminRoleService`（更新角色權限）
   - **組織與主管**：`DepartmentService`（新增、編輯、啟停）、`DepartmentManagerService`（指派主管、解除主管）
   - **員工主檔**：`EmployeeService`（新增、編輯、狀態變更）
   - **系統參數與選單**：`SysParamService`（新增、編輯、啟停、刪除）、`MenuService`（新增、編輯、啟停／顯示切換、刪除）
6. **查詢安全與分頁**：
   - `page` 預設 `1`，`size` 預設 `20`，上限 `100`。
   - 排序固定白名單：`created_at DESC, id DESC`（不接受外部任意排序欄位字串，防 SQL Injection）。

### Part B：OpenAPI / `sync:api` 規則
1. **後端 OpenAPI 匯出**：
   - 引入與 Spring Boot `4.1.x` 相容之 `springdoc-openapi` 依賴（**開工前須先確認 Maven Central 可用版本與 Java 25 相容性**）。
   - 於 `application.yml` 預設關閉，`application-dev.yml` 與 `application-test.yml` 開啟。
   - 既有 Controller 補齊基礎 `@Tag`／`@Operation`，確保 OpenAPI schema 的 operationId、路徑與 DTO 欄位完整可讀。
2. **前端 `sync:api` 自動生成**：
   - `staffhub-frontend` 導入 `openapi-typescript`（`devDependencies`）。
   - 新增腳本 `"sync:api"`，**直接讀取本機啟動中的後端 `http://localhost:8080/v3/api-docs`**，輸出目標 `src/types/api.generated.ts`。
   - 生成檔案納入 Git 版控並加上「請勿手動修改」標頭註解。

---

## 五、驗收標準（Acceptance Criteria）

- [ ] **AC-1（Flyway V8 建表、權限與選單種子）**：`V8__init_audit_logs.sql` 成功建立 `audit_logs` 資料表、索引與欄位註解，新增 `audit:read` 權限碼（預設授予 `IT_ADMIN`），並於 `sys_menus` 補上 `admin-audit-logs`（掛於 `system-group` 下，需 `audit:read`、`path = '/admin/audit-logs'`、`icon_key = 'Document'`、`sort_order = 50`）。
- [ ] **AC-2（交易一致性與 Trace ID 串接）**：透過 API 執行任一第一波關鍵異動（如新增部門、重設密碼、修改系統參數）後，`audit_logs` 確實寫入一筆紀錄，且其 `trace_id` 與該 HTTP 回應 Header `X-Trace-Id` 一致；若業務交易失敗回滾，`audit_logs` 不產生該筆紀錄。
- [ ] **AC-3（敏感欄位脫敏）**：對帳號開通或重設密碼等操作，驗證資料庫 `before_data` / `after_data` 與 API 回傳內容絕不包含密碼明文、BCrypt 雜湊、Token 或 Session ID。
- [ ] **AC-4（Diff 查詢與篩選分頁）**：`IT_ADMIN` 可依 `module`、`action`、`targetId`、`actorUsername`、`traceId` 與時間區間查詢列表；查詢詳情時回傳正確的 `beforeData`、`afterData` 與 `changedFields`。
- [ ] **AC-5（權限把關與 Append-only）**：未登入呼叫 `/api/admin/audit-logs/**` 回 `HTTP 401`；無 `audit:read` 權限呼叫回 `HTTP 403`；無任何修改／刪除端點存在。
- [ ] **AC-6（OpenAPI 與 `sync:api`）**：`dev`／`test` 環境可取得 `/v3/api-docs` JSON，`prod` 環境無法存取；執行 `npm run sync:api` 可成功產出 `src/types/api.generated.ts` 且 `npm run type-check` 通過。
- [ ] **AC-7（前端稽核頁與驗證）**：新增 `/admin/audit-logs` 查詢頁與詳情 Diff 抽屜；前後端測試、Lint、型別檢查與 Build 全綠。

---

## 六、設計與契約摘要（Gate 2 補齊／初稿藍圖）

### 6.1 資料表：`V8__init_audit_logs.sql`
遵循 `ADR-004`（無物理 FK、Append-only、完整 `COMMENT ON TABLE/COLUMN`）：
- `audit_logs`：
  - `id BIGSERIAL PRIMARY KEY`
  - `trace_id VARCHAR(64) NOT NULL`
  - `actor_user_id BIGINT NULL`
  - `actor_username VARCHAR(64) NOT NULL`
  - `module VARCHAR(32) NOT NULL`
  - `action VARCHAR(32) NOT NULL`
  - `target_type VARCHAR(64) NOT NULL`
  - `target_id VARCHAR(64) NOT NULL`
  - `target_label VARCHAR(160)`
  - `before_data JSONB`
  - `after_data JSONB`
  - `ip_address VARCHAR(64)`
  - `created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP`
- 索引：
  - `idx_audit_logs_created_at (created_at DESC, id DESC)`
  - `idx_audit_logs_trace_id (trace_id)`
  - `idx_audit_logs_module_target (module, target_type, target_id)`
  - `idx_audit_logs_actor_user_id (actor_user_id)`
- 權限與選單種子（同 `V8__init_audit_logs.sql`）：
  - `permissions` 新增 `('audit:read', '操作稽核日誌查詢', 'system')`，並於 `role_permissions` 預設綁定至 `IT_ADMIN`。
  - `sys_menus` 新增 `admin-audit-logs`（`parent = system-group`、`title = '稽核日誌'`、`menu_type = 'MENU'`、`path = '/admin/audit-logs'`、`icon_key = 'Document'`、`required_any_permissions = 'audit:read'`、`sort_order = 50`、`is_system = TRUE`）。

### 6.2 API 契約（`ApiResponse<T>`）
- `GET /api/admin/audit-logs`
  - Query：`module?`, `action?`, `targetType?`, `targetId?`, `actorUsername?`, `traceId?`, `from?`, `to?`, `page=1`, `size=20`
  - Response：`PageResponse<AuditLogListItemResponse>`（`id, traceId, actorUserId, actorUsername, module, action, targetType, targetId, targetLabel, ipAddress, createdAt`）
- `GET /api/admin/audit-logs/{id}`
  - Response：`AuditLogDetailResponse`（含摘要欄位 + `beforeData`, `afterData`, `changedFields: List<AuditFieldChange>`）
  - 查無資料回 `404`（`ApiStatus.NOT_FOUND`）

### 6.3 後端與前端模組建議
- **後端**：`com.staffhub.system.audit`（或獨立 `com.staffhub.audit`）
  - `AuditLogController`、`AuditLogService`、`AuditDataSanitizer`、`AuditDiffResolver`、`AuditLogMapper` ＋ XML、`AuditModule` / `AuditAction` enum、DTOs。
  - `config/OpenApiConfig.java`（依 Profile 控制）。
- **前端**：
  - `src/types/api.generated.ts`（自動生成，勿手改）
  - `src/api/auditLogs.ts`
  - `src/views/admin/AuditLogsView.vue`（列表篩選 + 詳情 Diff 抽屜）
  - `src/router/index.ts` 新增 `/admin/audit-logs`（`requiresAuth`）

---

## 七、Gate 1 拍板紀錄與實作前檢核

- [x] **權限設計**：新增獨立權限碼 `audit:read`（`PermissionCodes.AUDIT_READ`），`V8` 預設授予 `IT_ADMIN`。
- [x] **PR 粒度**：以**單一 PR**（`feat/007-audit-log-and-openapi`）一次完成 Audit Log ＋ OpenAPI / `sync:api`。
- [x] **OpenAPI 同步方式**：`npm run sync:api` 直接讀取本機啟動中的後端 `http://localhost:8080/v3/api-docs` 產出 `src/types/api.generated.ts`。
- [x] **選單種子**：於 `V8__init_audit_logs.sql` 一併寫入 `admin-audit-logs` 選單項目（`Document` 圖示需同步確認已納入前端 `menuIcons` 白名單）。
- [ ] **實作前風險確認**：目前後端使用 **Spring Boot `4.1.3` ＋ Java `25`**，開工 Part B 前先確認 `springdoc-openapi` 官方是否已有適配 Spring Boot 4.x 的穩定版本。
