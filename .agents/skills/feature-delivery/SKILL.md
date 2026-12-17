---
name: feature-delivery
description: StaffHub 風險與成本分級的精簡交付閉環（核心 2 角色：主對話直做＋唯讀 Reviewer，結合 0-Token 紅旗預掃、模型分級與逃生閥，避免強制 4 角色狂燒 Token）。
---

# Skill：精簡風險分級交付閉環（`feature-delivery`）

> 落實 `.agents/rules/workflow-and-git.md`：**新對話主線實作 ＋ 單一唯讀 Reviewer** 即可打破球員兼裁判，無需常態硬拆 4 角色。

## 一、風險分級（派工前必判級）

| 分級 | 適用情境 | 協作角色 | Reviewer 模型 | 必過驗證 |
| :--- | :--- | :--- | :--- | :--- |
| **Tier 0｜單人快打** | 純文件／筆記、文案、單行修正、**或人類明示省額度模式** | **1 角色**（主對話直做，0 子代理） | 免派 | 基本 Lint／格式 ＋ 預掃 |
| **Tier 1｜日常標準（預設）** | 一般 Feature Spec、CRUD、UI／設計系統、頁面串接、測試補強 | **2 角色**（主對話實作 ＋ 唯讀 `research` Reviewer） | **`flash`** | V1 + V2 + 預掃 + V4 |
| **Tier 2｜高風險加強** | 認證／Session／CSRF、RBAC／IDOR 權限核心、併發／狀態機、跨多模組大改 | **2～3 角色**（主對話實作 ＋ 唯讀 `research` Reviewer；需要真實瀏覽器實測才加派 `browser`） | **`inherit`**（高階把關） | V1 + V2 + 預掃 + V4（視需 V3） |

> **何時才額外拆獨立 Builder？** 僅當單一任務過大、主對話已逼近上下文上限或需平行多工時才拆；一般從新對話開工，主對話直接實作最省 Token。

---

## 二、執行步驟（SOP）

1. **對齊規格與開分支**：確認 Spec（與必要 ADR）已獲 Gate 1/2 核准，從最新 `master` 開短命分支（`feat/*`、`fix/*`、`chore/*`）。若前段討論已很長，先提醒人類開新對話再實作。
2. **實作與分層 V1 / V2 驗證**：
   - 按需精讀相關檔案與 ADR（先讀 `DATABASE.md`／`ARCHITECTURE.md` 開頭目錄索引再定位區段，**禁一口氣全文載入全部 ADR／舊 Spec**），完成垂直切片實作與測試。
   - **開發迭代期（定向跑，省時省 Token）**：只跑正在改的單一測試，不每輪重跑全專案；失敗需看細節時再移除降噪參數單跑該用例。
     ```powershell
     powershell -NoProfile -ExecutionPolicy Bypass -File .agents/skills/feature-delivery/scripts/verify-quiet.ps1 -BackendTest 目標類別Test
     powershell -NoProfile -ExecutionPolicy Bypass -File .agents/skills/feature-delivery/scripts/verify-quiet.ps1 -FrontendTest 目標.spec.ts
     ```
   - **交件／開 PR 前（只跑 1 次受影響端全量回歸）**：自動依 `git diff` 僅驗證有異動的端（純文件異動自動略過），不動 `application-test.yml` 與既有 `npm` 指令：
     ```powershell
     powershell -NoProfile -ExecutionPolicy Bypass -File .agents/skills/feature-delivery/scripts/verify-quiet.ps1 -Scope auto -Base "master"
     ```
3. **0-Token 紅旗預掃（必跑，0.2 秒）**：
   ```powershell
   powershell -NoProfile -ExecutionPolicy Bypass -File .agents/skills/feature-delivery/scripts/scan-redflags.ps1 -Base "master"
   ```
   有命中直接修到 PASS 再進下一步。
4. **獨立把關（僅 Tier 1 / Tier 2）**：
   - **（僅 Tier 2 且需實測瀏覽器 UI 時）** 派 `browser`（`flash`）跑關鍵畫面 V3 實測。
   - **派唯讀 Reviewer（`research`）**：只傳「Spec 路徑、`git diff --stat master`、0-Token 預掃結果、相關 ADR 編號」，聚焦審查**後端鑑權／防 IDOR、DTO 隔離、交易與無物理外鍵規範、規格落差與未核准加套件**。
   - **分級處置**：
     - **`Blocking`**（資安／IDOR／防作弊／功能資料錯／違背 ADR）→ 修正重驗後以 `send_message` 續用原 Reviewer 複審（上限 3 次即熔斷）。
     - **`Minor`**（Javadoc 細節、文件漏登、小命名）→ 主對話直接順手補齊即可，**免重跑 Reviewer**。
5. **精準文件同步與提交**：僅針對受影響章節更新 `ARCHITECTURE.md`、`DATABASE.md`、`PROGRESS.md`、`AGENTS.md` 或 Spec 狀態，以 Conventional Commits 本地提交。
6. **銜接 `create-pr` 開 PR**：沿用本輪驗證證據（未再改碼不重跑 `clean verify`），產出 PR 交人類 Gate 3 手動合併（**嚴禁 `gh pr merge`**）。

---

## 三、極簡 Reviewer 回報格式（省 Output Token）

```markdown
## Reviewer 審查：`APPROVE / REQUEST CHANGES`（Blocking: N｜Minor: M）
- **範圍**：<異動檔數>｜**0-Token 預掃**：PASS
- **語意與資安**：鑑權/IDOR、DTO、交易/DB、ADR 一致性（PASS 或列異常）
- **Blocking（無則寫「無」）**：`[檔:行]`（分類）問題與建議
- **Minor（主對話順手補，無則略）**：`[檔:行]` 簡述
```
