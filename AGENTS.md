# AGENTS.md（L0 專案入口地圖）

> 本檔案是所有 AI 角色進入專案的**第一張地圖（Map）**，保持精簡；詳細規範與設計請依下方索引按需查閱。

## 1. 專案簡介
- **性質**：全 AI 開發學習與實戰專案（包含通用學習筆記，以及實戰系統 **StaffHub**：企業內部員工系統）。
- **目前階段**：Phase 1 核心後台基建已完成（`Spec-002`～`Spec-008` 與 PR #21 `V10` `audit_log_details` 皆已合併 `master`，`3a67a04`）；Phase 2 已合併 `Spec-010` 請假單申請與主管簽核（PR #22、`f54abae`、`V11`）、`Spec-011` 站內通知層與 SSE 推播（PR #24、`2889fbf`、`V12` `notifications`、`V13` `sys_menus`）、前端共用樣式 `.sh-*` 收斂與 ADR-005 更新（PR #25、`4a8cc23`）、`Spec-012` HR 請假月報查詢與 CSV 匯出（PR #26、`7538d21`、`V14` 選單）、`Spec-013` 假別額度管理（PR #27、`7fb7b1b`、`V15`）、配套基建與 GitHub Actions CI（PR #28、`b175ebb`、`V16`），以及選單樹重構與 OpenAPI 型別同步（PR #29、`3ca670d`、`V17`）。

## 2. 專案文件與記憶索引（Single Source of Truth）

> **省 Token 讀取原則**：一律**按需精讀**——先定位目標標題或行號區段，**嚴禁一次全文載入全部 ADR、無關舊 Spec 或整份大檔**；`PROGRESS.md` 僅保留目前階段、最近 5 筆重要里程碑與待辦（舊紀錄精簡收斂，避免滾胖）。

| 層級 | 位置 | 用途 | 何時必讀 |
| :--- | :--- | :--- | :--- |
| **L0 紅線** | `.agents/rules/` | 協作流程、Git 權限、資安與工程底線 | **每次任務必遵守** |
| **L1 藍圖** | `docs/project/PRD.md`、`docs/project/ARCHITECTURE.md`、`docs/project/DATABASE.md` | 系統需求、角色權限、架構、ER 圖、資料表欄位字典與共用工具索引 | 設計、跨模組異動、建表／寫 SQL、審查前 |
| **L1 決策** | `docs/project/adr/` | 重大架構取捨與歷史原因（禁止未經討論推翻） | 改動既有設計或技術選型前 |
| **L2 規格** | `specs/` | 單一功能的業務規則、權限矩陣、AC 與 Non-Goals | 開發或驗收該功能前 |
| **L3 技能** | `.agents/skills/` | 可重用的標準作業程序（SOP）與腳本 | 執行對應重複任務時 |
| **L3 進度** | `docs/project/PROGRESS.md` | 目前做到哪裡、待辦與交接斷點 | 每次新對話接手與完工時 |
| **學習筆記** | `docs/learning-notes/` | 獨立的通用學習紀錄（非實戰系統規格） | 僅在使用者要求調整筆記時 |

## 3. 常用指令
- **資料庫（根目錄）**：
  - 啟動本機 PostgreSQL（含 `staffhub_dev` 與 `staffhub_test`）：`docker compose up -d --wait`
  - 停止容器：`docker compose down`（重置清空資料：`docker compose down -v && docker compose up -d --wait`）
- **後端（`staffhub-backend/`）**：
  - 自動排版：`./mvnw spotless:apply`（Windows：`.\mvnw.cmd spotless:apply`）
  - 編譯與測試：`./mvnw test`（Windows：`.\mvnw.cmd test`，自動啟用 `test` Profile 連 `staffhub_test`）
  - 完整驗證（測試＋打包＋格式檢查）：`./mvnw verify`（Windows：`.\mvnw.cmd verify`，回報僅附結果摘要，避免貼上百行啟動 Log）
  - 啟動開發伺服器：`./mvnw spring-boot:run`（預設啟用 `dev` Profile 連 `staffhub_dev`）
- **前端（`staffhub-frontend/`）**：
  - 開發伺服器：`npm run dev`
  - 型別檢查 / Lint / 單測 / 建置：`npm run type-check`、`npm run lint`、`npm run test:unit -- --run`、`npm run build`
- **根目錄統一驗證（前後端全量檢查，不改寫原始碼）**：
  - Windows：`.\verify.ps1`（支援 `-Scope backend` / `-Scope frontend`）
  - Linux / macOS：`./verify.sh`（支援 `backend` / `frontend`）
- **AI 省 Token 分層驗證（零影響人類本機 Debug，不動測試設定檔）**：
  - 開發迭代期定向跑單一測試：`powershell -NoProfile -ExecutionPolicy Bypass -File .agents/skills/feature-delivery/scripts/verify-quiet.ps1 -BackendTest 目標類別Test` 或 `-FrontendTest 目標.spec.ts`
  - 交件／開 PR 前按異動端跑 1 次靜音全量回歸：`powershell -NoProfile -ExecutionPolicy Bypass -File .agents/skills/feature-delivery/scripts/verify-quiet.ps1 -Scope auto`
- **跨模組腳本（`staffhub-frontend/`）**：`npm run sync:api`（讀取本機 `dev` 後端 `http://localhost:8080/v3/api-docs`，自動生成 `src/types/api.generated.ts`）
