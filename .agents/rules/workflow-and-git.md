# L0 規則：AI 協作流程與 Git 紀律

## 1. 規格先行與人類關卡（3 Gates）
- **實作前必讀 Spec**：未有核准之 Feature / Change Spec（`specs/`），不得大量寫業務碼；明確標示的 Non-Goals 禁止順手實作。
- **不可推翻既有 ADR**：變更 `docs/project/adr/` 既定決策前須先向人類提案並立新 ADR。
- **階段切對話**：Gate 1/2 核准 Spec 後，建議提醒人類**開全新乾淨對話**再進實作，避免背負冗長討論歷史。

## 2. 風險分級協作（核心 2 角色：防球員兼裁判 × 省 Token）
依 `.agents/skills/feature-delivery/SKILL.md` 按風險分級，**原則採「主對話直做 ＋ 單一唯讀 Reviewer」2 角色即可，不硬拆 4 角色**：
- **Tier 0（1 角色｜單人快打）**：純文件／筆記、文案、單行修正、小設定微調，或**人類明示省額度／快速模式** → 主對話直接完成並跑 0-Token 檢查，免派子代理。
- **Tier 1（2 角色｜日常標準）**：一般功能、CRUD、UI／元件、頁面串接、測試補強 → **主對話實作** ＋ V1/V2 ＋ 0-Token 紅旗預掃 ＋ **1 位唯讀 Reviewer（`research`，指定 `flash` 模型）** 審 `git diff`。
- **Tier 2（2～3 角色｜高風險加強）**：認證／Session／CSRF、RBAC／IDOR 權限核心、併發／狀態機或跨多模組大改 → 同樣**新對話主線實作 ＋ 唯讀 Reviewer（高階模型）**；僅需真實瀏覽器操作驗證時才選派 `browser`（`flash`），僅超大型多工才拆獨立 Builder。
- **放行門檻**：Reviewer 嚴格唯讀；開 PR 前須清零所有 **`Blocking`**（資安／IDOR／防作弊／功能資料錯誤／違背 ADR）。

## 3. 自我驗證、熔斷與防作弊
- **證據導向**：宣稱完成前必附實際測試／檢查結果摘要（勿貼整包 INFO Log）。
- **禁止作弊**：嚴禁 `.skip`、`@Disabled`、`@ts-ignore`、`@SuppressWarnings`、刪減斷言或放寬 Spec AC。
- **熔斷上限**：同一錯誤自動修正上限 **3 次**；未解即停手整理線索回報人類。

## 4. Git 與文件同步紀律
- **主線保護**：嚴禁直接在 `main` / `master` 修改推送；**嚴禁執行 `gh pr merge`**（合併專屬於人類）。
- **按需同步文件**：僅針對實際受影響的區段更新 `ARCHITECTURE.md`、`DATABASE.md`、`PROGRESS.md`（先定位標題／行號再讀改，免全文載入）。

## 5. Token 成本治理但書
- **0-Token 預掃優先**：派 Reviewer 前必先跑 `scan-redflags.ps1`，AI 只審語意資安與架構。
- **分層測試與 CLI 靜音降噪**：開發除錯期只跑定向單測（`-BackendTest`／`-FrontendTest`），只跑有異動的那一端（純文件異動免跑測試），僅於交件／開 PR 前跑 **1 次**受影響端全量回歸；AI 執行時一律使用 `verify-quiet.ps1` 或 CLI 降噪參數（`-B -ntp -Dspring.main.banner-mode=off -Dlogging.level.root=WARN`、`--reporter=dot`），**禁止修改 `application-test.yml` 等專案設定**以免影響人類本機 Debug。
- **模型降級與續用**：非核心審查／研究子代理優先用 `flash`；退回修正續用原對話（`send_message`），不重開冷子代理。
- **防小瑕觸發全重跑**：Javadoc 漏字、進度檔漏登、格式微調屬 **`Minor`**，主對話直接補齊並跑快速靜態檢查即可，不重跑 Reviewer。
- **精簡輸出與 Diff 過濾**：查 Diff 先看 `git diff --stat` 並排除 lock 檔；報告中 PASS 一行帶過，只展開 `FAIL` 與 `Blocking`；同輪剛驗證過且未再改碼時，禁止重複重跑 `clean verify`。
- **窄搜優先與引用盤點**：定位問題先用精準關鍵字＋單一端（前端或後端），禁止起手跨前後端寬搜通用字（如 `traceId`、`error`）灌入數十 KB 測試雜訊；修改共用工具／Composable／DTO 前先查所有呼叫端與對應測試檔，一次改齊再驗證，減少來回回合數。
