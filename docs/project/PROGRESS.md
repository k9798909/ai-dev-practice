# PROGRESS：開發進度與交接狀態（L3）

> 每次完成里程碑或跨對話交接時同步更新本檔，讓新對話或新 AI 角色能秒速接棒。

---

## 目前所處階段
- **Phase 1 核心後台基建已完成（`Spec-002`～`Spec-008` 與 PR #21 已全數合併 `master`，`3a67a04`）**：
  - 既有核心：`Spec-002` 認證／帳號與 RBAC、`Spec-003` 組織部門樹、`Spec-004` 員工主檔與多主管指派、`Spec-005` 系統參數字典與 Metadata 同步、`Spec-006` 動態選單樹、`Spec-007` 操作稽核日誌與 OpenAPI / `sync:api`、`Spec-008` 帳號安全基線與統一分頁／URL 篩選規範、`V10` 稽核日誌欄位中文與 `audit_log_details` 明細表。
- **Phase 2 首張表單模組已合併（`Spec-010` 請假單申請與主管簽核，PR #22、`f54abae`）**：
  - 完成 `V11` `leave_requests`、`pg_advisory_xact_lock`、0.5 天粒度排除週末、主管子樹防 IDOR／禁自簽、HR 唯讀、`/leaves/new` 與 `/leaves/:id` 與 `/admin/audit-logs/:id` 獨立整頁化與頂欄一鍵登出；後端 104 項＋前端 80 項測試與 Reviewer（`APPROVE`）全通過。

- **Phase 2 站內通知層已合併（`Spec-011` / `ADR-006`，PR #24 已合併 `master`）**：
  - 完成 `V12` `notifications`、`V13` `sys_menus`（站內通知全員選單＋`Bell` 圖示）、`com.staffhub.notification.*`（`@Builder SendNotificationCommand`、`NotificationService`、`NotificationTargetResolver`、`NotificationPushPort` + `SseNotificationPushAdapter`、`AFTER_COMMIT` 監聽器）、`LeaveNotificationTemplates`、`LeaveRequestService` 串接、前端 `resolveNotificationRoute`、頂欄鈴鐺／登入聚合彈窗／SSE 串流與 `/notifications` 整頁列表。

- **Phase 2 假別額度管理已合併（`Spec-013`，PR #27 已合併 `master`，`7fb7b1b`）**：
  - 完成 `V15` `leave_balances` / `leave_balance_logs`（無物理外鍵、Append-only 流水、樂觀鎖）與 `leave:manage`（授予 `HR_STAFF`、`HR_MANAGER`；全系統共 12 碼 / 25 筆 `role_permissions`）、`AuditAction.ADJUST`、`LeaveBalanceService`（僅控管已建檔假別、跨年拆算、送單預佔／核准實扣／退回與撤回釋放、HR 單筆調整與批次初始化）、前端 `/leaves/balances`、`/leaves/new` 剩餘天數提示與 `/hr/leave-balances`；0-Token 預掃 PASS、Reviewer `APPROVE`（Blocking: 0）。

- **Phase 2 HR 請假月報與 CSV 匯出已合併（`Spec-012`，PR #26 已合併 `master`，`7538d21`）**：
  - 完成 `V14` `sys_menus`（`hr-leave-monthly-report` 掛載 `leave-group`、`leave:read`）、`AuditAction.EXPORT`、`LeaveDurationCalculator.calculateOverlapDays` 跨月半日拆算、`LeaveMonthlyReportService`（KPI 摘要、動態假別、離職當月有假納入、UTF-8 BOM CSV 與公式注入防護）、`HrLeaveController` 兩端點、前端 `/hr/leaves/monthly-report` 與 `HrLeavesView.vue` 部門下拉篩選、`client.ts` Blob JSON 錯誤信封解析；同步包含 PR #25（`4a8cc23`）前端共用 `.sh-*` 樣式收斂與 ADR-005 規範更新；後端整合＋單測全綠、前端 90 項測試全綠、Reviewer `APPROVE`。

## 最近 5 筆重要里程碑
> 依 `AGENTS.md` 省 Token 原則僅保留最近 5 筆；早期基礎設施與 `Spec-001`／`Spec-002`／設計系統皆已合併 `master`，詳見 `git log` 與各規格／ADR。

- [x] **`Spec-013` 假別額度管理（PR #27 已合併 `master`，`7fb7b1b`）**：Flyway `V15`（`leave_balances`、`leave_balance_logs`、`leave:manage` 授予 `HR_STAFF`／`HR_MANAGER`、`sys_menus` 新增 `/leaves/balances` 與 `/hr/leave-balances`）；`AuditAction.ADJUST("調整")`；`LeaveBalanceService` 與 `LeaveRequestService` 共用 `pg_advisory_xact_lock("leave_employee_" + employeeId)` 完成送單預佔（`RESERVE`）、核准轉實扣（`COMMIT`）、退回／撤回釋放（`RELEASE`）、跨年度拆算與 HR 單筆調整／批次初始化；前端新增 `/leaves/balances`、`/hr/leave-balances` 與 `/leaves/new` 餘額提示；`LeaveBalanceIntegrationTest`（2/2）、前端驗證（type-check／lint／90 單測／build）、0-Token 預掃與 Reviewer（`APPROVE`，Blocking: 0）全通過。
- [x] **`Spec-012` HR 請假月報查詢與 CSV 匯出（PR #26 已合併 `master`，`7538d21`；含前序 PR #25 `4a8cc23` 前端 `.sh-*` 樣式收斂）**：Flyway `V14`（`sys_menus` 新增「請假月報」`leave:read` 入口）；`AuditAction.EXPORT("匯出")`；`LeaveDurationCalculator.calculateOverlapDays` 跨月半日裁切並排除週末；`LeaveMonthlyReportService` 即時聚合（`APPROVED` 主統計＋`PENDING` 待審提醒、非離職＋當月有假離職員工、UTF-8 BOM CSV 與 `=+-@\t\r` 公式注入防護、`long` 分頁防溢位）；前端 `client.ts` 支援 Blob 內 JSON 錯誤信封解析、`/hr/leaves/monthly-report` 頁與 `HrLeavesView.vue` 部門下拉篩選；順手同步既有 `MenuIntegrationTest` 之 `V13` `notifications` 選單斷言；後端 `LeaveMonthlyReportIntegrationTest`（2/2）＋單測與前端 90 項測試、0-Token 預掃、Reviewer（`APPROVE`）全通過。
- [x] **`Spec-011` 站內通知層與 SSE 即時推播（PR #24 已合併 `master`）**：Flyway `V12`（`notifications` 無物理外鍵＋未讀與未結案部分索引）＋ `V13`（`sys_menus` 新增「站內通知」全員入口與 `Bell` 圖示白名單）；`com.staffhub.notification.*` 跨模組共用門面（`@Builder SendNotificationCommand`、`sendToRecipients(Collection<Long>, SendNotificationCommand)`）、`NotificationTargetResolver`（直屬主管優先＋沿樹向上遞補＋排除申請人＋防環）、`NotificationPushPort`／`SseNotificationPushAdapter`（30m timeout＋25s 心跳清理）、`@TransactionalEventListener(AFTER_COMMIT)` 嚴格保證 rollback 不推播；`LeaveNotificationTemplates` 集中管理請假通知範本與 `SOURCE_TYPE`；前端 `resolveNotificationRoute` 解耦 `targetRoute`、`useNotificationStore`、`useNotificationStream`、`NotificationBell`、登入右下角聚合彈窗（`sessionStorage` 防 F5 重彈）與 `/notifications` 整頁列表；後端 113 項＋前端 88 項測試與 Reviewer（`APPROVE`）全通過。
- [x] **`Spec-010` 請假單申請與主管簽核流程（PR #22 已合併 `master`，`f54abae`）**：Flyway `V11`（`leave_requests` 無物理外鍵＋樂觀鎖、`leave:self`/`leave:approve`/`leave:read` 權限碼、全系統共 11 碼／23 筆授權、`leave_type`/`leave_status` 字典與 `leave-group` 選單種子）；`LeaveDurationCalculator`（`DATE + FULL/AM/PM` 0.5 天粒度排除週末）；`pg_advisory_xact_lock` 序列化單號產生與同員工重疊檢核；主管管轄子樹防 IDOR／嚴禁自簽、HR 唯讀查詢、`@AuditField` 稽核明細；前端 `/leaves`、`/leaves/new`、`/leaves/:id`、`/leaves/approvals`、`/hr/leaves` 與 `/admin/audit-logs/:id` 全面整頁化並補上頂欄一鍵登出按鈕；後端 104 項＋前端 80 項測試與 Reviewer（`APPROVE`）全通過。
- [x] **稽核日誌欄位中文與 `audit_log_details` 明細表（PR #21 已合併 `master`，`3a67a04`）**：Flyway `V10` 建立 `audit_log_details`（無物理外鍵、嚴格 Append-only、含 `field_name` 索引）；新增 `@AuditField("中文")` 白名單註解與 `AuditFieldLabelResolver`（**移除硬編碼 `FALLBACK_LABELS`**，7 大核心快照 Entity/DTO 與 4 個 Service 之 `private record` 快照全數走 `@AuditField`）；重構 `AuditLogService.record(AuditLogCommand)` 單一 Builder 命令物件（遷移 8 個業務 Service＋測試）；`AuditModule` / `AuditAction` 補齊中文 `label`、`GET /api/admin/audit-logs` 新增 `fieldName` 篩選（`EXISTS` 走索引）；前端 `/admin/audit-logs` 新增「異動欄位」篩選並於列表與 Diff 抽屜顯示中文標籤；後端 96 項＋前端 77 項測試與 Reviewer（`APPROVE`）全通過。
- [x] **`Spec-008` 帳號安全基線與統一分頁／URL 篩選規範（PR #19／#20 已合併 `master`，`b78f0e8`）**：Flyway `V9`（`users` 新增 `must_change_password`、`password_changed_at`、`failed_login_count`、`locked_until`）、`POST /api/auth/change-password`、`MustChangePasswordFilter` 後端強制攔截、原子登入失敗計數＋防帳號枚舉暫鎖＋`POST /api/admin/users/{id}/unlock`、前端 `/change-password` 頁與路由守衛、`useUrlListQuery` 套用至帳號／員工／參數／稽核 4 列表頁。

## 接下來待辦（Next Steps）
1. [ ] **選單樹重構**：將選單調整為「表單中心（自助＋簽核） vs 人事管理（HR 查詢／額度／月報）」，為第二張表單預留清楚結構。
2. [ ] **第二張表單模組**：評估新增加班／補打卡／出差等表單（複用既有簽核、通知、稽核與月報基建）。
3. [ ] **月底排程月結快照**（進階優化，有鎖帳防回溯需求再做）。
4. [ ] （提醒）待本機啟動 `dev` 後端後，可執行一次 `npm run sync:api` 重新自動生成 `src/types/api.generated.ts`。
- [x] **配套基建與 CI（分支 `chore/ci-verify-and-tweaks`）**：根目錄統一驗證腳本（`verify.ps1`／`verify.sh`）、GitHub Actions CI（`.github/workflows/ci.yml`）、`ResetUserPasswordRequest` 英數 `@Pattern`（含前端 `UserResetPasswordDialog.vue` 規則對齊）與 `V16` `leave_requests.reviewer_employee_id` 索引；後端 121 項整合＋單元測試、前端 25 檔 90 項測試與 `spotless:check`／`oxlint`／`eslint`／`build` 全數通過。

## 待決事項 / 備忘
- 本機環境皆已就緒：Temurin JDK `25.0.5.1 LTS`、Node.js `v26.15.0`、Docker `29.10.2`（Compose `v5.8.1`）、GitHub CLI `2.106.1`。
- 考量公司 GitHub 權限隔離，`gh` 全域維持不登入狀態，改採「**單一 Repo 最小權限 Fine-grained PAT（存於本機 `.env` 之 `GH_PR_TOKEN`）＋ `.agents/skills/create-pr/` 隔離腳本**」安全推送功能分支與自動開立 PR（嚴守 L0 紅線，合併仍由人類於 GitHub 手動執行）。
- 提醒：若在未重啟的舊終端機／IDE 視窗執行 Maven，記得設定系統 `JAVA_HOME` 指向 JDK 25 並重開終端機／IDE，避免抓到舊的 JDK 21。
