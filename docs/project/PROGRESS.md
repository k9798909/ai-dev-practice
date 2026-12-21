# PROGRESS：開發進度與交接狀態（L3）

> 每次完成里程碑或跨對話交接時同步更新本檔，讓新對話或新 AI 角色能秒速接棒。

---

## 目前所處階段
- **Phase 1｜`Spec-005`（系統參數維護與 Metadata 同步）已完成實作與審查（分支 `feat/005-system-params`，待開 PR 合併）**：
  - 新增 Flyway `V6__init_sys_params.sql`、`GET /api/auth/metadata`、`/api/params` 與 `/api/admin/params/**`（含 URL 層＋`@PreAuthorize` 雙層 `system:admin` 授權、`is_system` 防護、樂觀鎖），以及前端 `metadata` store、`HomeView.vue` 移除硬編碼、`/admin/params` 管理頁與登出／401 清快取。
  - 目前驗證基準：後端 80 項測試（含 `spotless:check`）與前端 16 檔 71 項測試（含 `type-check` / `lint` / `build`）全綠，0-Token 紅旗預掃與唯讀 Reviewer（`APPROVE`，Blocking: 0｜Minor: 0）皆通過。

## 最近 5 筆重要里程碑
> 依 `AGENTS.md` 省 Token 原則僅保留最近 5 筆；早期基礎設施與 `Spec-001`／`Spec-002`／設計系統皆已合併 `master`，詳見 `git log` 與各規格／ADR。

- [x] **`Spec-005` 系統參數維護與 Metadata 同步（分支 `feat/005-system-params`，待開 PR）**：Flyway `V6`（`sys_params` 與 11 筆系統核心字典）、`GET /api/auth/metadata`、`/api/params`、`/api/admin/params/**`、`metadata` store、`HomeView` 移除硬編碼與 `/admin/params`；後端 80 項＋前端 71 項測試與 Reviewer（`APPROVE`）全通過。
- [x] **規格整併與新草稿立檔（`00ac174`）**：整併系統帳號與 RBAC 重構規格至 `Spec-002`，新增 `Spec-005`（系統參數與 Metadata 同步）與 `Spec-006`（動態選單樹）草稿。
- [x] **RBAC 角色重構與職責分離（PR #14、#15 已合併 `master`）**：新增 Flyway `V5__refine_rbac_roles_and_permissions.sql`（5 角色 × 7 權限碼、14 筆 `role_permissions`），完成 `IT_ADMIN`／`HR_STAFF`／`HR_MANAGER` 職責分離、老闆去 `ADMIN` 化與種子資料調整；後端 75 項＋前端 70 項測試全綠。
- [x] **系統帳號與 RBAC 管理（PR #13 已合併 `master`）**：完成帳號開通、啟停、重設密碼、`FOR UPDATE` 防鎖死護欄、即時踢除活躍 Session 與前端 `/admin/users`、`/admin/roles` 頁面。
- [x] **`Spec-004` 員工主檔與多主管指派（PR #12 已合併 `master`，`497599c`）**：新增 Flyway `V4`（`employees` ＋ `department_managers`）、`PageResponse`、離職同交易解除主管、階層 Data Scope 防越權 403 與 `/employees`、`/profile` 頁面。

## 接下來待辦（Next Steps）
- [ ] 實作 `Spec-006`：[006-menu-tree.md](../../specs/006-menu-tree.md)（動態選單樹，權限碼驅動，Tier 1）
- [ ] 補齊 OpenAPI（`springdoc`）＋ 前端 `sync:api`、根目錄統一 `verify` 指令與 GitHub Actions CI
- [ ] 規劃 Phase 2 擴充功能（如請假申請與簽核、公司公告等）

## 待決事項 / 備忘
- 本機環境皆已就緒：Temurin JDK `25.0.5.1 LTS`、Node.js `v26.15.0`、Docker `29.10.2`（Compose `v5.8.1`）、GitHub CLI `2.106.1`。
- 考量公司 GitHub 權限隔離，`gh` 全域維持不登入狀態，改採「**單一 Repo 最小權限 Fine-grained PAT（存於本機 `.env` 之 `GH_PR_TOKEN`）＋ `.agents/skills/create-pr/` 隔離腳本**」安全推送功能分支與自動開立 PR（嚴守 L0 紅線，合併仍由人類於 GitHub 手動執行）。
- 提醒：若在未重啟的舊終端機／IDE 視窗執行 Maven，記得設定系統 `JAVA_HOME` 指向 JDK 25 並重開終端機／IDE，避免抓到舊的 JDK 21。
