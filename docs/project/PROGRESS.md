# PROGRESS：開發進度與交接狀態（L3）

> 每次完成里程碑或跨對話交接時同步更新本檔，讓新對話或新 AI 角色能秒速接棒。

---

## 目前所處階段
- **Phase 1 核心後台基建已完成（`Spec-002`～`Spec-007` 已合併 `master`，PR #18／`3a6b623`；`Spec-008` 已實作並通過 Reviewer `APPROVE`）**：
  - 既有核心：`Spec-002` 認證／帳號與 RBAC、`Spec-003` 組織部門樹、`Spec-004` 員工主檔與多主管指派、`Spec-005` 系統參數字典與 Metadata 同步、`Spec-006` 動態選單樹、`Spec-007` 操作稽核日誌與 OpenAPI / `sync:api`、`Spec-008` 帳號安全基線與統一分頁／URL 篩選規範。
  - 目前驗證基準：後端 95 項測試（含 `spotless:apply`、`V9` 遷移與 `AccountSecurityIntegrationTest`）與前端 19 檔 77 項測試（含 `type-check` / `lint` / `build`）全綠，0-Token 預掃與 Tier 2 唯讀 Reviewer（`APPROVE`）皆已通過。

## 最近 5 筆重要里程碑
> 依 `AGENTS.md` 省 Token 原則僅保留最近 5 筆；早期基礎設施與 `Spec-001`／`Spec-002`／設計系統皆已合併 `master`，詳見 `git log` 與各規格／ADR。

- [x] **`Spec-008` 帳號安全基線與統一分頁／URL 篩選規範（實作與審查完成，`feat/008-account-security-and-pagination`）**：Flyway `V9`（`users` 新增 `must_change_password`、`password_changed_at`、`failed_login_count`、`locked_until`）、`POST /api/auth/change-password`（8～72 英數、保留當前 Session 踢除其他裝置、零明文稽核）、`MustChangePasswordFilter` 後端強制攔截（白名單外回 403）、原子登入失敗計數＋防帳號枚舉暫鎖＋`POST /api/admin/users/{id}/unlock`、前端 `/change-password` 頁與路由守衛、`useUrlListQuery` 套用至帳號／員工／參數／稽核 4 列表頁；後端 95 項＋前端 77 項測試與 Tier 2 Reviewer（`APPROVE`）全通過。
- [x] **`Spec-007` 操作稽核日誌與 OpenAPI / `sync:api`（PR #18 已合併 `master`，`3a6b623`）**：Flyway `V8`（`audit_logs` 無物理外鍵＋`audit:read` 權限碼＋`admin-audit-logs` 選單種子）、`com.staffhub.audit.*`（`AuditDataSanitizer` 集中脫敏、`AuditDiffResolver` 忽略技術欄位、`Propagation.REQUIRED` 強一致寫入、嚴格 Append-only）、7 個業務 Service 直接傳物件記錄稽核、12 支 Controller `@Tag`、`springdoc-openapi-starter-webmvc-ui:3.2.0`（`prod` 關閉）、`npm run sync:api` 生成完整 `src/types/api.generated.ts`、前端 `/admin/audit-logs` 查詢頁與 Diff 抽屜；後端 93 項＋前端 74 項測試與 Reviewer（`APPROVE`）全通過。
- [x] **`Spec-006` 動態選單樹（PR #17 已合併 `master`，`e5841b2`）**：Flyway `V7`（`sys_menus` 與 10 筆預設樹狀選單）、`GET /api/auth/menus`、`/api/admin/menus/**`、`MenuTreeResolver`（權限過濾、空目錄裁剪、BFS 防環、安全路徑檢查）、`is_system`／`admin-menus`／`system-group` 防鎖死護欄、前端 `menuIcons` 白名單、`menusApi`、`useMenuStore`、`SidebarMenuItem.vue` 遞迴 `el-menu`、`AppLayout` 動態選單與麵包屑、`/admin/menus` 樹狀管理頁；後端 87 項＋前端 73 項測試與 Reviewer（`APPROVE`）全通過。
- [x] **`Spec-005` 系統參數維護與 Metadata 同步（PR #16 已合併 `master`，`3a5aea6`）**：Flyway `V6`（`sys_params` 與 11 筆系統核心字典）、`GET /api/auth/metadata`、`/api/params`、`/api/admin/params/**`、`metadata` store、`HomeView` 移除硬編碼、`/admin/params` 與 `StatusTag`／列表接上字典快取，並同步 `DATABASE.md` 與 `ARCHITECTURE.md` 規則；後端 80 項＋前端 71 項測試與 Reviewer（`APPROVE`）全通過。
- [x] **規格整併與新草稿立檔（`00ac174`）**：整併系統帳號與 RBAC 重構規格至 `Spec-002`，新增 `Spec-005`（系統參數與 Metadata 同步）與 `Spec-006`（動態選單樹）草稿。

## 接下來待辦（Next Steps）
1. [ ] **啟動首張真實表單模組（如請假單）與後續前端表單底層收斂**：於表單開發時按需導入附件服務抽象與站內通知介面；待第一版跑順後，依實戰痛點整理並收斂前端表單底層元件與驗證規則。
2. [ ] **稽核日誌欄位中文與明細表優化（作法待討論）**：評估於現有 `audit_logs` JSONB 單表基礎上，採「輕量版（保留 JSONB＋欄位中文標籤對照）」或「完整版（`@AuditField("中文")` 白名單反射＋`audit_log_details` 明細表一欄一列）」，讓 Diff 畫面直接顯示欄位中文與便於查詢特定欄位異動。
- [ ] （配套待補）根目錄統一 `verify` 指令與 GitHub Actions CI
- [ ] （可選微調）`ResetUserPasswordRequest` 補齊英數 `@Pattern`（對齊 `ChangePasswordRequest`）

## 待決事項 / 備忘
- 本機環境皆已就緒：Temurin JDK `25.0.5.1 LTS`、Node.js `v26.15.0`、Docker `29.10.2`（Compose `v5.8.1`）、GitHub CLI `2.106.1`。
- 考量公司 GitHub 權限隔離，`gh` 全域維持不登入狀態，改採「**單一 Repo 最小權限 Fine-grained PAT（存於本機 `.env` 之 `GH_PR_TOKEN`）＋ `.agents/skills/create-pr/` 隔離腳本**」安全推送功能分支與自動開立 PR（嚴守 L0 紅線，合併仍由人類於 GitHub 手動執行）。
- 提醒：若在未重啟的舊終端機／IDE 視窗執行 Maven，記得設定系統 `JAVA_HOME` 指向 JDK 25 並重開終端機／IDE，避免抓到舊的 JDK 21。
