# Step 5：Git 架構與全 AI 協作版控指南（Why & How）

> **主題**：在全 AI 開發模式中，如何從基礎的 `pull / push / merge` 升級為完整的 Git 防呆、分支保護、小步存檔與多專案／多 AI 並行版控架構。

---

## 一、為什麼全 AI 開發特別重視 Git 架構？（Why）

人工寫程式一次可能只動 3～5 個檔案，但 AI 一分鐘就能改動十幾個檔案。在全 AI 開發中，Git 不只是程式碼備份，而是三大核心安全建設：
1. **無限存檔點（安全網）**：AI 改歪或改壞舊功能時，可一秒退回乾淨狀態。
2. **隔離沙盒（防互相覆蓋）**：不同功能、不同 Agent 互不干擾，絕不污染可運作的主線。
3. **自動化守門員**：透過 Hooks 與 PR CI 保護，防止髒格式、禁用寫法與機密金鑰進入歷史紀錄。

---

## 二、起手必設的 4 個 Git 防呆設定

開專案第一天就放好以下四項，能擋掉 80% 常見版控災難：

| 設定項 | 核心作用 | 實務重點（以 Java ＋ Vue 為例） |
| :--- | :--- | :--- |
| **1. `.gitignore`** | 明確排除**永不追蹤與上傳**的檔案 | 必擋：編譯產物（`target/`、`build/`、`dist/`）、相依套件（`node_modules/`）、機密（`.env`）、Log、IDE 個人設定（`.idea/`）、Skill 轉出的二進位成品（`output/*.docx`） |
| **2. `.gitattributes`** | 統一跨作業系統換行符號（Windows `CRLF` vs. Linux/Mac `LF`） | 加入 `* text=auto eol=lf`，避免 Windows 本機與 Linux CI 之間出現整份檔案全紅的假 Diff |
| **3. Commit 訊息規範** | 讓歷史紀錄一目了然（Conventional Commits） | 統一前綴：`feat:`（新功能）、`fix:`（修 Bug）、`docs:`（文件/Spec/ADR）、`refactor:`（重構）、`test:`（測試）、`chore:`（設定/建置） |
| **4. Pre-commit Hook** | 在 `git commit` 瞬間自動檢查（1～3 秒） | 只掃本次異動檔，自動跑 Format / Lint 與機密掃描；連 AI 誤寫 API Key 或禁用語法都會在提交前直接被攔下 |

---

## 三、分支策略：最萬用的「GitHub Flow（主幹保護 ＋ 短命功能分支）」

無須一開始就引入複雜的五線 Git Flow；絕大多數現代團隊與全 AI 專案採用 **GitHub Flow** 最乾淨、風險最低：

```text
main（保護主分支：永遠保持「可編譯、測試全綠、可部署」狀態，禁止直接 push！）
  │
  ├── feat/001-employee-crud       ◄── 對應一份 Spec，切出一條短命分支
  │      ├─ commit 1: docs: 新增員工管理 Spec
  │      ├─ commit 2: feat: 實作員工 CRUD API 與單元測試
  │      ├─ commit 3: feat: 實作員工管理 Vue 頁面與整合測試
  │      └─ ► 發起 PR → CI 自動跑 `verify` 綠燈 → 人類 Gate 3 驗收 → Merge 回 main（刪分支）
  │
  └── fix/002-leave-calc           ◄── 修 Bug 同樣切短命分支，驗過再 Merge 回 main
```

### 3 條必守鐵律
1. **保護 `main` 分支（Branch Protection）**：在 GitHub / GitLab 設定禁止直接 push 到 `main`，所有改動一律透過 **PR（Pull Request）** 且通過 **CI 綠燈** 才准合併。
2. **一功能（Spec）＝ 一條短命分支**：萬一 AI 在分支裡越改越亂，**整條分支直接捨棄重來，`main` 毫髮無傷**。
3. **小步提交＝打電動存檔（Checkpoint Commits）**：每完成一個小里程碑（Spec 定案 → 後端測綠 → 前端接通）就 commit 一次，下一步改壞時隨時退回前一個乾淨存檔點。

### 三種合併方式怎麼選？（解開「小 Commit 讓 Git 樹變亂」的煩惱）

**核心心法：「功能分支裡當草稿紙（多留小存檔點），合併回 `main` 當正式出版（一律壓縮成 1 筆）。」**

| 合併方式 | `main` 歷史線變化 | 優點 | 適用時機 |
| :--- | :--- | :--- | :--- |
| **Squash and Merge（壓縮合併）★ 全 AI 開發首選** | 將分支內所有小 Commit **壓成 1 個乾淨 Commit** 接在 `main` 上，呈筆直單線（無分叉樹） | • 開發時放心狂存小存檔點<br>• `main` 歷史超乾淨（1 PR = 1 紀錄）<br>• 需整筆退版（`git revert`）只退 1 個 Commit | **90% 的功能分支與修 Bug PR**（特別適合 AI 除錯產生大量零碎 Commit 時） |
| **Create a Merge Commit（一般合併）** | 保留所有小 Commit 並新增合併節點，形成多條分叉鐵軌線 | 完整保留分支開發軌跡 | 團隊刻意留存細部過程且每個 Commit 均已整理乾淨時 |
| **Rebase and Merge（變基合併）** | 無分叉線，但將分支內所有 Commit 逐一重播至 `main` | 維持線性且保留每筆小 Commit | PR 僅含 2～3 筆高度精煉且各自可編譯的 Commit 時 |

> **實務建議**：可直接於 GitHub / GitLab 專案設定中**關閉其他合併按鈕，強制全專案僅允許 Squash and Merge** 並自動刪除已合併分支；同事公審 PR 時主要看 **`Files changed`（最終總 Diff）**，分支裡有多少小存檔點完全不影響審查體驗。

---

## 四、Agent 自動開 PR 給人類公審（Why & How）

### Why（為什麼讓 AI 開 PR，而不是直接在本機合回 `main`？）
1. **最佳人類 Gate 3 介面**：PR 頁面把總 Diff、CI 綠燈證據、對應 Spec 連結與畫面截圖彙整於同一頁，並支援逐行留言。
2. **權限硬隔離（AI 提案、人類放行）**：AI 只能推送功能分支與建立 PR，**Merge 權限透過分支保護鎖死給真人**，徹底杜絕 AI 誤改主線。
3. **完整稽核紀錄與團隊知識同步**：誰的需求、改了什麼、CI 是否通過、誰審核核准全部留存（多人公審也能提早撈出權限與架構盲點）。
4. **順暢的 PR 修正迴圈**：人類直接在某行程式碼留言 → 請 AI 讀取 PR Comment → 於同一分支推送修正 Commit → CI 重跑變綠 → 人類放行合併。

### How（4 步驟落地）
1. **設定 `main` 分支保護（Branch Protection）**：強制勾選「必須透過 PR 合併」「至少 1 位真人核准（Approvals）」「必須通過 CI `verify` 檢查（Status Checks）」。
2. **建立 PR 範本（`.github/PULL_REQUEST_TEMPLATE.md`）**：要求 AI 開 PR 時固定填入對應 Spec 連結、改動摘要、驗證輸出證據與需人類重點檢查的風險處。
3. **在 L0 Rules 明確劃定 AI 的 Git 權限紅線**：
   - ✅ **允許**：`git checkout -b`、`git commit`、`git push`（限功能分支）、以官方 CLI（如 `gh pr create` / `glab mr create`）自動開 PR（未完成可建 Draft PR）。
   - ❌ **嚴格禁止**：`git push origin main`、`gh pr merge`（合併鍵永遠由人類執行）。
4. **人類公審與放行**：檢視 AI 提供的 PR 連結、確認 `Files changed` 與 CI 狀態，無誤後由人類按下 **Squash and Merge**。

### 安全自動發 PR 的權限隔離實作（個人帳號含公司組織權限時）
若你的 GitHub 帳號同時加入公司組織，**切勿直接執行全域 `gh auth login`**（OAuth 授權預設涵蓋整個帳號與組織權限，風險過大）。標準的企業級隔離做法為「**三層防呆（Zero Trust）**」：

1. **第一層（最小權限單一 Repo Token）**：至 GitHub 建立 **Fine-grained Personal Access Token**，`Repository access` 僅勾選 **`Only select repositories` → 指定單一專案 Repo**；`Repository permissions` 僅開 `Contents: Read and write`（推送分支）與 `Pull requests: Read and write`（建立 PR），其餘權限與組織權限全設 `No access`，並設 90 天效期。
2. **第二層（專案隔離與零全域憑證污染）**：
   - Token **只寫在該專案根目錄的 `.env`**（如 `GH_PR_TOKEN=...`，已被 `.gitignore` 排除），不設成系統全域環境變數，避免影響電腦上其他公司專案的 `gh` / Git 憑證；且**嚴禁將 Token 貼進 AI 對話框或寫進 `.git/config`**。
   - 將推分支與開 PR 封裝進專案專屬 Skill 腳本（如 `.agents/skills/create-pr/`）：執行時先硬擋 `main`/`master` 與未提交工作樹，僅於**該次行程記憶體**讀入 `GH_TOKEN`（結束於 `finally` 清除），並以 `git -c credential.helper= -c "credential.helper=!gh auth git-credential" push -u origin <branch>` 暫時覆寫憑證來源、零污染本機 `~/.gitconfig` 與 IDE 公司登入，最後搭配 `.github/PULL_REQUEST_TEMPLATE.md` 呼叫 `gh pr create`。
3. **第三層（遠端分支保護 ＋ L0 紅線）**：在 GitHub Repo 的 **Branch Protection / Rulesets** 鎖死主線禁止直接 push 與強制走 PR，配合 L0 禁令嚴禁 AI 執行 `gh pr merge`，確保主線合併權 100% 掌握在人類手中。

---

## 五、進階架構：Monorepo vs. Multi-Repo 與多 AI 並行（Git Worktree）

### 1. 破除迷思：「前後端放同一個 Git Repo 會不會超大一包？」
- **不會！** 程式碼皆為純文字，即使 10 萬行 Java ＋ Vue 原始碼壓縮後也僅約幾 MB～十幾 MB。
- 真正龐大（數百 MB～GB）的是 `node_modules/`、`target/`、編譯檔與媒體檔，這些全被 `.gitignore` 擋在本機、不會進 Git。
- **「單倉管理（Monorepo）」不等於「綁成一包部署」**：CI/CD 可搭配路徑過濾（Path Filter），只改 `frontend/` 就只建置部署前端、只改 `docs/` 就不觸發後端編譯。

### 2. Monorepo vs. Multi-Repo 選擇與協作對策

| 模式 | 適用情境 | AI 協作特性與實務對策 |
| :--- | :--- | :--- |
| **Monorepo（單倉，推薦起步）** | 學習專案、中小團隊、需頻繁同步前後端與規格 | 一個 PR 同時含 Spec ＋ 後端 ＋ 前端，版本永遠對齊、AI 看見全局；CI 用 `paths` 過濾加速 |
| **Multi-Repo（多倉，大企業微服務常見）** | 團隊權限需嚴格切開（如外包僅能看前端）、服務獨立發布週期差異極大 | ① 將跨服務契約（`openapi.yaml` / Protobuf / DTO）獨立版控<br>② 本機用 **Multi-root Workspace** 同時開啟相關 2～3 個 Repo，讓 AI 跨倉唯讀參照介面、各自獨立 commit/push |

### 3. 多 AI 同時開發怎麼不互相踩檔？（Git Worktree）
- 若想同時讓兩個 AI Agent 分別開發兩個功能（例如 Agent A 做員工管理、Agent B 做請假申請），在同一資料夾切分支會互相覆蓋。
- **Git Worktree** 可將同一個 Repo 的多條分支**同時掛載成多個獨立資料夾**（共享底層 `.git` 歷史），讓多個 AI 並行修改完全隔離，完成後各自發 PR 合併。

---

## 六、日常開發 5 步循環（從 `pull / push / merge` 升級）

每次開發新功能或修 Bug，固定重複以下 5 步即可：

1. **從最新 `main` 切分支**：`git checkout -b feat/001-employee`
2. **小步存檔（Checkpoint）**：每過一個里程碑就做一次乾淨 commit
3. **推送至遠端**：`git push -u origin feat/001-employee`
4. **開 PR 走自動化與人類關卡**：等待 CI 跑完 `verify` 全綠 ＋ 完成 Gate 3 驗收
5. **Squash Merge 與清理**：合回 `main` → 刪除遠端與本機功能分支 → 切回 `main` 並 `git pull`

---

## 七、常見反模式（避坑清單）

1. **直接在 `main` 上讓 AI 狂改**：一改壞就混在一堆未提交異動裡，連原本能跑的版本都找不回來。
2. **一次改完 50 個檔案才做單一大 Commit**：中途想回退某個步驟完全無從退起，PR 也難以審查。
3. **忘記設 `.gitignore` 把 `.env` 或 `target/` 推上遠端**：不只倉庫肥大，機密外洩一旦進 Git 歷史就必須強制輪換金鑰。
4. **長期不合併的萬年分支**：分支活太久跟 `main` 嚴重分歧，最後合併爆出大量衝突。應堅持「小切片、短命分支、頻繁合併」。

---

## 八、系列手冊總覽

- 📖 [總目錄與閱讀地圖（README.md）](./README.md)
- **Step 1**：[01-AI協作角色設計.md](./01-AI協作角色設計.md)
- **Step 2**：[02-Context與檔案即記憶體架構.md](./02-Context與檔案即記憶體架構.md)
- **Step 3**：[03-開發閉環與自我驗證迴圈設計.md](./03-開發閉環與自我驗證迴圈設計.md)
- **Step 4**：[04-開發與環境架構設計.md](./04-開發與環境架構設計.md)
- **Step 5**：[05-Git架構與全AI協作版控指南.md](./05-Git架構與全AI協作版控指南.md)（本篇）
- **Step 6**：[06-資料庫設計與AI協作規範.md](./06-資料庫設計與AI協作規範.md)
- **Step 7**：[07-資安與權限架構設計.md](./07-資安與權限架構設計.md)
- **Step 8**：[08-全AI開發實戰啟動流程（新專案vs舊專案）.md](./08-全AI開發實戰啟動流程（新專案vs舊專案）.md)
- **Step 9**：[09-省Token與AI成本治理實戰.md](./09-省Token與AI成本治理實戰.md)
