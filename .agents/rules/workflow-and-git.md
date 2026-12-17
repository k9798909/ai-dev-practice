# L0 規則：AI 協作流程與 Git 紀律

## 1. 規格先行與人類關卡（3 Gates）
- **實作前必讀 Spec**：未有明確核准的 Feature Spec（`specs/`）或 Change Spec，不得擅自開始大量撰寫業務程式碼。
- **尊重 Non-Goals**：Spec 中明確列出「本次不做」的項目不得擅自順手實作。
- **不可推翻既有 ADR**：若認為 `docs/project/adr/` 中的既定決策需要變更，須先向人類提案並建立新 ADR，不得自行重構推翻。

## 2. 角色分工與獨立審查（嚴禁球員兼裁判）
- **強制獨立閉環**：凡新功能實作或跨模組架構改造，主對話僅擔任 **Tech Lead（協調者）**，強制依 `.agents/skills/feature-delivery/SKILL.md` 執行獨立 **Builder → QA → 唯讀 Reviewer（`research`）** 閉環後才可交付 Gate 3（純文案／單行 typo 等微幅修正不在此限）。
- **職責與權限隔離**：Builder 禁止修改 Spec 驗收標準，QA 禁止直接修改業務程式碼，Reviewer 強制採唯讀上下文審查完整 Diff。
- **PR 前置放行門檻**：開立 PR 前必經獨立唯讀 Reviewer 確認所有 `Blocking` 項目清零，且無防作弊寫法與文件同步缺漏。

## 3. 自我驗證、熔斷與防作弊
- **證據導向交付**：宣稱任務完成前，必須附上實際執行的檢查與測試結果證據。
- **禁止作弊**：嚴禁透過 `.skip`、刪減斷言、`@ts-ignore`、`@SuppressWarnings`、或放寬 Spec 驗收條件來讓測試假通過。
- **熔斷上限**：同一錯誤自動修正最多嘗試 **3 次**；超過即強制停手，整理已試方向與完整錯誤日誌回報人類。

## 4. Git 權限與操作紅線
- **禁止直接動 `main`**：嚴禁在 `main` 分支直接修改與 `git push origin main`。
- **禁止 AI 自行合併 PR**：允許建立短命功能分支、小步提交（Conventional Commits）、推送功能分支與建立 PR；**嚴禁執行 `gh pr merge` 或任何合併主線操作**，合併權限專屬於人類。
- **維護文件同步**：改動架構、資料庫結構、共用工具或完成功能時，須同步更新 `docs/project/ARCHITECTURE.md`、`docs/project/DATABASE.md` 與 `docs/project/PROGRESS.md`。
