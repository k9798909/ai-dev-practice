# L0 規則：AI 協作流程與 Git 紀律

## 1. 規格先行與人類關卡
- **先 Spec 後寫碼**：無核准 Spec（`specs/`）不大量寫業務碼；Non-Goals 禁順手實作。
- **ADR 不可擅推翻**：變更 `docs/project/adr/` 決策須先提案並立新 ADR。
- **階段切對話**：Spec 核准後建議開新乾淨對話再實作。

## 2. 風險分級協作（細節見 `feature-delivery` Skill）
採「主對話直做 ＋ 單一唯讀 Reviewer」核心 2 角色；派工分級、模型與 SOP 一律以 `.agents/skills/feature-delivery/SKILL.md` 為準：
- **Tier 0**（純文件／小修／省額度）：主對話直做，免派子代理。
- **Tier 1**（一般功能／UI／CRUD）：主對話實作 ＋ 唯讀 `research` Reviewer（`flash`）。
- **Tier 2**（認證／RBAC／IDOR／併發／大改）：主對話實作 ＋ 唯讀 `research` Reviewer（高階模型），按需加 `browser`（`flash`）。
- **放行門檻**：Reviewer 嚴格唯讀；開 PR 前清零 `Blocking`，`Minor` 主對話順手補免重審。

## 3. 驗證、熔斷與防作弊
- **證據導向**：宣稱完成必附實際驗證結果摘要（禁貼整包 INFO Log）。
- **禁止作弊**：禁 `.skip`、`@Disabled`、`@ts-ignore`、`@SuppressWarnings`、刪斷言或放寬 AC。
- **熔斷上限**：同一錯誤自動修正上限 3 次；未解停手回報人類。

## 4. Git 與 Token 紀律
- **主線保護**：禁直接改推 `main` / `master`；**禁執行 `gh pr merge`**。
- **按需同步與窄搜**：僅讀改受影響區段；定位問題先窄搜單端精準字，改共用工具前先盤點全部呼叫端。
- **靜音分層驗證**：開發期跑定向單測，交件前按異動端跑 1 次 `verify-quiet.ps1`；派 Reviewer 前必跑 `scan-redflags.ps1`；禁止修改 `application-test.yml` 等專案設定。
- **精簡輸出**：查 Diff 先看 `git diff --stat` 排除 lock 檔；PASS 一行帶過，退回修正續用原對話（`send_message`）。
