---
name: create-pr
description: 使用本專案 .env 的單一 Repo Fine-grained PAT（GH_PR_TOKEN），安全推送目前功能分支並自動依 .github/PULL_REQUEST_TEMPLATE.md 建立 GitHub Pull Request（嚴格隔離公司帳號權限，且絕不執行合併）。
---

# Skill：安全自動推送分支並建立 GitHub PR（`create-pr`）

## 適用時機
- 功能實作、獨立審查與自動化驗證（如 `.\mvnw.cmd spotless:apply clean verify`）全數通過，且所有變更已提交至功能分支（`feat/*`、`fix/*`、`docs/*`、`chore/*`）時。
- 需要由 AI 自動 `git push` 功能分支並於 GitHub 開立 PR，將 PR 連結交由人類進行 Gate 3 審查與手動合併。

## 安全紅線（必須嚴格遵守）
1. **嚴禁動主線**：絕不可在 `master` 或 `main` 分支執行，亦嚴禁執行 `gh pr merge`。
2. **嚴禁洩漏 Token**：絕對禁止讀取並印出、記錄或於指令參數中帶入 `GH_PR_TOKEN` 明文；一律交由腳本在執行期記憶體載入 `GH_TOKEN`，並於 `finally` 清除。
3. **零全域憑證污染**：不執行 `gh auth login`，不修改 `~/.gitconfig` 與 Windows 憑證管理員；透過 `git -c credential.helper= -c "credential.helper=!gh auth git-credential"` 僅在當次推送套用單一 Repo Fine-grained PAT，完全隔離其他組織／公司帳號權限。

## 標準作業程序（SOP）

### 1. 事前確認
1. 確認工作樹乾淨且位於功能分支（不可為 `master` / `main`）。
2. 確認已完成必要驗證（後端 `.\mvnw.cmd spotless:apply clean verify`、前端 `type-check` / `lint` / `test:unit` / `build`）並已同步 `AGENTS.md`、`docs/project/ARCHITECTURE.md`、`docs/project/PROGRESS.md`。

### 2. 產生符合模板的 PR 內文檔
依據 `.github/PULL_REQUEST_TEMPLATE.md` 撰寫完整繁體中文 PR 說明，存成 UTF-8 暫存檔（例如寫在對話 scratch 目錄或 `target/pr-body.md`，**勿提交進 Git**）：
- 對應文件（Feature Spec / ADR）
- 改動摘要
- 自我驗證與測試證據（含實際執行指令與測試通過數據）
- 人類審查重點（Gate 3：防 IDOR、Migration／交易邊界、安全邊界）

### 3. 執行安全發 PR 腳本
在專案根目錄執行（因需存取本機 `.env` 與對外連線 GitHub，若沙盒阻擋網路則改以非沙盒模式單獨執行此腳本）：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .agents/skills/create-pr/scripts/create-pr.ps1 `
    -Title "<Conventional Commit 風格標題>" `
    -BodyFile "<UTF-8 PR 內文檔案路徑>" `
    -Base "master"
```

### 4. 回報人類（Gate 3）
- 取得腳本輸出的 GitHub PR 網址，回報給使用者檢視與手動合併。
- **提醒**：PR 建立後刪除暫存的 PR 內文檔（若放於專案目錄內），保持工作樹完全乾淨。
