---
name: feature-delivery
description: 規範 StaffHub 新功能實作與跨模組改造的四角色 AI 協作閉環（Tech Lead → Builder → QA → 唯讀 Reviewer → Gate 3），透過上下文隔離、最小權限、V1～V4 自我驗證與結構化交接杜絕球員兼裁判；凡新 Feature Spec 實作、跨模組重構或涉及認證／權限／資料模型／API 契約變更時必觸發。
---

# Skill：四角色功能交付閉環（`feature-delivery`）

> 本 Skill 將專案學習筆記中的四角色協作模型與四層自我驗證（V1～V4）落地為可執行的標準作業程序，強制落實 `.agents/rules/workflow-and-git.md` 之「嚴禁球員兼裁判」紅線。

## 一、適用時機與規模分級（避免過度流程）

派工前先由 Tech Lead 判斷任務規模，依風險與範圍選擇對應閉環，避免殺雞用牛刀或漏檢高風險改動：

| 分級 | 適用情境 | 協作流程 | 必過驗證 |
| :--- | :--- | :--- | :--- |
| **標準 4 角色全閉環** | 新 Feature Spec 實作、跨模組重構、涉及認證／權限（RBAC／IDOR）／資料模型（Flyway）／API 契約變更 | `Tech Lead → Builder → QA → 唯讀 Reviewer（research）→ Gate 3` | V1 + V2 + V3 + V4 |
| **輕量 2 角色閉環** | 中型非核心優化、單模組樣式／元件改造、獨立測試補強（不碰核心認證、權限與資料模型） | `Tech Lead → Builder → 唯讀 Reviewer（research）→ Gate 3` | V1 + V2 + V4（視需要 V3） |
| **直接處理免重型派工** | 純文案修正、單行 typo、純單檔進度同步或微小文件勘誤 | 主對話直接完成並自驗 | 基本格式／Lint 檢查 |

> **升級原則**：執行過程中若發現改動擴大（例如原估單模組改造卻需調整 API 契約、權限檢查或共用工具），須立即升級至「標準 4 角色全閉環」，不得沿用輕量流程帶過。

---

## 二、4 角色定義、工具權限與嚴格禁令

| 角色 | 執行身分／子代理類型 | 工具權限 | 上下文邊界 | 嚴格禁令 |
| :--- | :--- | :--- | :--- | :--- |
| **1. Tech Lead / 協調者** | 主對話（協調者） | 讀寫規格與專案文件、開分支、派工子代理、執行 `create-pr` Skill | 掌握完整需求、Spec、ADR、分支狀態與各角色回報摘要 | **禁止包辦大量業務實作**；**禁止自我驗收／自我審查**；禁止私自放寬 Spec 或合併主線（`gh pr merge`） |
| **2. Builder（開發者）** | 獨立子代理（`self`） | 讀寫程式碼與測試、執行建置／排版／V1～V2 驗證指令 | 僅載入核准 Spec、相關 ADR 與受影響模組，專注垂直切片實作 | **禁止修改 Spec 驗收標準（AC）或 Non-Goals**；**禁止未經核准新增套件（`pom.xml` / `package.json`）**；禁止任何防作弊寫法；**禁止私自 `git push` 或 merge** |
| **3. QA（獨立驗收官）** | 獨立驗收子代理（`self`，受角色禁令約束） | 讀 Spec、撰寫／執行驗收測試、API 實打與瀏覽器實測（V3） | **隔離上下文**：僅讀 Feature Spec 與執行環境，刻意不繼承 Builder 除錯過程 | **禁止直接修改 `src/` 業務程式碼**；發現缺陷只回報重現步驟與客觀證據，交由 Tech Lead 退回 Builder 修正 |
| **4. Reviewer（架構與安全審查者）** | **強制唯讀子代理（`research` 類型）** | **嚴格唯讀**（僅檢視檔案、Spec、ADR 與 Git Diff） | 獨立唯讀上下文，對照 L0 紅線、`ARCHITECTURE.md`、`DATABASE.md`、`ADR` 審查完整 Diff（V4） | **嚴格唯讀，絕不修改任何檔案**；不得放行含未清零 `Blocking` 或防作弊紅旗的變更 |

### Reviewer 必掃紅旗清單（V4 防作弊與資安檢查）
Reviewer 審查完整 Diff 時，必須主動檢核以下項目，任一違規一律列為 **`Blocking`**：
1. **測試與靜態檢查作弊**：`.skip`、`@Disabled`、`@ts-ignore`、`@ts-expect-error`、`@SuppressWarnings`、無故刪減關鍵斷言、以 `any` 規避型別檢查、偷偷放寬 Spec 條件。
2. **資安與資料紅線**（對照 `.agents/rules/engineering-and-security.md`）：
   - `src/main` 或 `src/test` 硬編碼密碼／機密字面量（測試密碼須以 `UUID.randomUUID()` 動態產生）。
   - SQL 使用 `${}` 或字串拼接（須 100% 參數綁定）。
   - 未於後端驗證角色權限與資料歸屬（IDOR）、信任前端傳入的 `userId` / `employeeId`。
   - Controller 直接接收或回傳資料庫 Entity、錯誤回應洩漏 Stack Trace、日誌印出機密個資。
   - 檔案處理使用 `byte[]` / `readAllBytes` 未走串流（Stream）、`@Transactional` 內呼叫外部慢速服務。
   - 修改已合併的舊 Flyway Migration、擅自加入物理外鍵（違反 `ADR-004`）或漏建邏輯關聯鍵 `*_id` 索引。
3. **規範與文件同步**：
   - 未經核准修改 `pom.xml` / `package.json` 新增套件、推翻既有 `docs/project/adr/` 決策。
   - 後端未遵守繁體中文多行 Javadoc 與測試檔繁中說明規範。
   - 異動架構、資料表、共用工具或完成里程碑時漏更新同步文件。

---

## 三、標準執行步驟（SOP）

```text
[Gate 1 & Gate 2：人類核准 Spec / ADR]
                │
                ▼
[Step 1-2] Tech Lead 確認核准 → 建立短命功能分支 → 派工 Builder（實作 + V1/V2 全綠）
                │
                ▼
[Step 3]   Tech Lead 派工獨立 QA（隔離上下文：逐條 AC 驗收 + V3 真實執行）
                │ ── 若有 FAIL → 退回 Builder 修正重驗（同一錯誤上限 3 次即熔斷回報人類）
                ▼
[Step 4]   Tech Lead 派工唯讀 Reviewer（research：V4 完整 Diff 審查 + 紅旗掃描）
                │ ── 若有 Blocking → 退回 Builder 修正重跑並複審，直到 Blocking 清零
                ▼
[Step 5]   Tech Lead 核對文件同步清單並完成本地小步提交（Conventional Commits）
                │
                ▼
[Step 6]   銜接 .agents/skills/create-pr/SKILL.md 建立 PR → 交付人類 Gate 3 審查與手動合併
```

### Step 1：確認 Gate 1（需求／Spec）與 Gate 2（設計／ADR）核准
1. 確認 `specs/` 內已有明確且獲人類核准的 Feature Spec / Change Spec（含業務規則、權限矩陣、AC 與 Non-Goals）。
2. 若涉及資料表結構、權限邊界、跨模組架構或重大技術取捨，確認已對齊 `docs/project/ARCHITECTURE.md`、`docs/project/DATABASE.md` 與 `docs/project/adr/`，必要時先補齊 ADR 並取得 Gate 2 核准。
3. 確認本次任務所屬規模分級（標準 4 角色 / 輕量 2 角色）。

### Step 2：建立短命功能分支並派工 Builder 實作（V1 / V2）
1. 確認從最新 `master`（或明確指定之基準分支）開立短命功能分支（`feat/*`、`fix/*`、`chore/*`）；**嚴禁直接在 `main` / `master` 上修改**。
2. Tech Lead 派工 Builder（`self`），明確交付：Spec 路徑、相關 ADR、異動邊界、嚴格禁令與必跑驗證指令。
3. Builder 依 Spec 完成垂直切片實作、繁體中文 Javadoc 與自動化測試，並執行全量 **V1（靜態檢查／排版／型別檢查）與 V2（單元／整合測試）**：
   - **後端（`staffhub-backend/`）**：`.\mvnw.cmd spotless:apply` 與 `.\mvnw.cmd verify`（含 `spotless:check` 與連真實 `staffhub_test` DB 測試）。
   - **前端（`staffhub-frontend/`）**：`npm run type-check`、`npm run lint`、`npm run test:unit -- --run`、`npm run build`。
4. Builder 回報異動清單與實際驗證輸出證據（禁止私自 `git push` 或合併）。

### Step 3：派工獨立 QA 跑 AC 逐條驗收與 V3 驗證
> 若屬「輕量 2 角色閉環」可跳過此步，但 Tech Lead 須於 Gate 3 交付報告註明原因。

1. Tech Lead 以**全新隔離上下文**派工 QA，僅提供 Feature Spec 路徑、測試環境啟動方式與驗收範圍（不灌入 Builder 的實作推理或除錯紀錄）。
2. QA 依 Spec 逐條驗證：
   - 正常流程與核心業務規則。
   - 邊界條件（空值、上限、重複提交、時區／日期邊界）。
   - 負向與資安案例（未登入 `401`、越權 `403`、IDOR 資料歸屬阻擋、非法狀態轉換、錯誤脫敏）。
   - **V3 真實執行**：實際啟動服務或以真實測試環境驗證 API 回應與瀏覽器畫面互動（涉及 UI 時須檢視實際渲染與 Console 無錯誤）。
3. QA 依下方範本輸出逐條 AC `PASS / FAIL` 報告，嚴禁直接修改 `src/` 業務程式碼。
4. **退回與熔斷機制**：
   - 任一 AC 為 `FAIL` 時，Tech Lead 將失敗重現步驟與證據退回 Builder 修正，修正後須重跑 V1/V2 再交 QA 複驗。
   - **同一錯誤自動修正最多嘗試 3 次**；達上限仍未解即強制熔斷停手，彙整已試方向與完整錯誤日誌升級回報人類。

### Step 4：派工唯讀 Reviewer（`research`）審查完整 Diff（V4）
1. QA 全數 `PASS`（或輕量流程完成 V1/V2）後，Tech Lead 強制以 **`research` 類型子代理**派工 Reviewer，提供審查基準（如 `master...HEAD` 變更清單）、對應 Spec 與相關 ADR。
2. Reviewer 以嚴格唯讀模式執行 **V4 完整 Diff 審查**，對照 L0 紅線、`ARCHITECTURE.md`、`DATABASE.md`、`ADR` 與上述「必掃紅旗清單」，依下方範本輸出分級審查報告。
3. **放行門檻**：所有 **`Blocking` 項目必須清零**（退回 Builder 修正、重跑 V1～V3 驗證並由 Reviewer 複審確認）才可進入 Step 5；`Non-blocking` 項目由 Tech Lead 評估是否當次順手收斂或記錄至後續待辦。

### Step 5：開 PR 前文件同步核對表
進入開 PR 前，Tech Lead 必須逐項確認以下專案記憶文件是否已同步更新（若該項不適用須明確標註原因），確認後以 Conventional Commits 完成本地提交：

- [ ] `docs/project/ARCHITECTURE.md`：新增或調整模組、分層邊界、API 契約或共用工具索引
- [ ] `docs/project/DATABASE.md`：新增或異動資料表、欄位字典、邏輯關聯與索引、Flyway 版本紀錄
- [ ] `docs/project/PROGRESS.md`：更新目前進度、測試通過數量與下一步交接斷點
- [ ] `AGENTS.md`：若目前階段摘要、測試總數或常用指令有實質更新時同步維護
- [ ] 對應 `specs/<spec-name>.md`：更新實作狀態與交付註記（嚴禁回頭篡改原 AC 以遷就實作）

### Step 6：銜接 `create-pr` Skill 建立 PR 並交付 Gate 3
1. 確認工作樹乾淨、位於短命功能分支、Reviewer `Blocking` 已清零且所有驗證證據完整。
2. 依 `.agents/skills/create-pr/SKILL.md` 的 SOP 與 `.github/PULL_REQUEST_TEMPLATE.md` 撰寫繁體中文 PR 內文，附上結構化交付報告：
   - 對應 Feature Spec / ADR 與規模分級
   - 改動摘要
   - V1～V4 實際執行指令與測試通過證據
   - QA 逐條 AC 驗收摘要與 Reviewer 審查清零紀錄
   - 人類 Gate 3 審查重點（防 IDOR、Migration／交易邊界、安全邊界與 3 分鐘測試審查重點）
3. 呼叫 `.agents/skills/create-pr/scripts/create-pr.ps1` 安全推送並開立 PR，將 PR 連結回報人類進行 **Gate 3 審查與手動合併**（嚴禁 AI 執行 `gh pr merge`）。

---

## 四、結構化交接輸出範本

### 範本 1：QA 逐條 AC 驗收報告

```markdown
## QA 獨立驗收報告
- **對應規格**：`specs/<spec-name>.md`
- **驗收分支 / Commit**：`<branch-name>`（`<commit-sha>`）
- **整體結論**：`PASS` / `FAIL`（通過 X / 總計 Y 條）
- **V3 實測環境與指令**：
  - 啟動／執行指令：`<實際指令>`
  - 實測摘要：`<API 實打 / 瀏覽器互動 / Console 狀態>`

### 1. 逐條 AC 驗收結果
| AC 編號 | 驗收條件摘要 | 測試情境（正常／邊界／負向） | 結果 | 客觀證據（測試名／HTTP 狀態／實測紀錄） |
| :--- | :--- | :--- | :--- | :--- |
| AC-1 | ... | 正常流 | PASS | ... |
| AC-2 | ... | 越權 403 / IDOR | PASS / FAIL | ... |

### 2. 失敗項目與重現步驟（僅 FAIL 時必填，禁止修改 `src/`）
- **失敗項目**：`AC-X`
- **重現步驟**：1. ... 2. ... 3. ...
- **預期結果**：...
- **實際結果與錯誤證據**：`<貼上實際回應／堆疊／截圖路徑>`
```

### 範本 2：Reviewer 唯讀審查報告（`research`）

```markdown
## Reviewer 唯讀審查報告（V4）
- **審查範圍**：`<base-ref>...<head-ref>`（共 N 支異動檔案）
- **對照依據**：`specs/<spec-name>.md`、`docs/project/ARCHITECTURE.md`、`docs/project/DATABASE.md`、`.agents/rules/*`
- **審查結論**：`APPROVE（Blocking = 0）` / `REQUEST CHANGES（Blocking = K）`

### 1. L0 防作弊與資安紅旗掃描
| 檢查項目 | 結果 | 備註／發現位置 |
| :--- | :--- | :--- |
| 零 `.skip` / `@Disabled` / `@ts-ignore` / `@SuppressWarnings` 作弊 | PASS / FAIL | ... |
| 零硬編碼密碼與機密字面量（含 `src/test`） | PASS / FAIL | ... |
| SQL 100% 參數綁定（無 `${}` 或字串拼接） | PASS / FAIL | ... |
| 後端鑑權與防 IDOR、DTO 隔離、錯誤／日誌脫敏 | PASS / FAIL | ... |
| Stream 串流處理、交易邊界、無物理外鍵／Flyway 規範 | PASS / FAIL | ... |
| 未擅自新增套件或推翻既有 ADR | PASS / FAIL | ... |
| 繁體中文多行 Javadoc 與測試檔繁中說明 | PASS / FAIL | ... |

### 2. 文件同步核對
- `ARCHITECTURE.md` / `DATABASE.md` / `PROGRESS.md` / `AGENTS.md` / Spec 狀態：`已同步` / `缺漏：<清單>`

### 3. Blocking 項目（必改，須清零才可開 PR）
1. **[檔案路徑:行號]**（分類：資安／架構／防作弊／規格落差）
   - 問題說明：...
   - 建議修正方向：...

### 4. Non-blocking 建議（可選優化）
1. **[檔案路徑:行號]** ...
```
