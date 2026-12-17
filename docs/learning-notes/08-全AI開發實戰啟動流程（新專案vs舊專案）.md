# Step 8：全 AI 開發實戰啟動流程（新專案 vs. 舊專案）

> **主題**：把前面 01～07 章的所有架構原則串成一份「照表就能開工」的操作手冊——明確回答：**拿到一個專案開始用 AI 開發時，第一步到底該做什麼？新專案與舊專案的啟動、日常開發與維護流程分別該怎麼跑？**

---

## 一、開工前 10 分鐘：先確認這 3 件事（通用起手式）

無論是全新開發還是接手維護舊系統，在叫 AI 寫第一行程式碼前，先釐清三個邊界：

1. **判斷專案類型**：這是從 0 開始的**新專案（Greenfield）**，還是已上線運作中的**舊專案（Brownfield / Legacy）**？（兩者的起手順序完全不同！）
2. **盤點不可動紅線**：有沒有公司／甲方／DBA 的強制規範？（例如：固定語言與版本、代碼制狀態 `01/10/20`、字串日期 `yyyyMMdd`、禁用物理外鍵、強制手寫 SQL、既有 Oracle `PKG`）。
3. **盤點回饋手段**：目前能不能一鍵編譯與跑測試？**建立自動化驗證回饋永遠比急著寫功能更優先**（詳見 [03-開發閉環與自我驗證迴圈設計.md](./03-開發閉環與自我驗證迴圈設計.md)）。

---

## 二、工具與環境配置：IDE 與 CLI 怎麼配？（含跨語言工具鏈速查）

從手動開發轉型全 AI 開發時，**完全不用丟掉原本慣用的 IDE**（如 IntelliJ IDEA / Rider / GoLand / RustRover / VS Code），而是改變分工方式：

### 1. 工具搭配 4 種模式
- **模式 A｜AI 工作台 ＋ 慣用 IDE 雙開（推薦）**：兩邊開同一個專案資料夾——AI 工作台（如 Antigravity / Cursor）負責跨檔寫碼、跑測試與開 PR；慣用 IDE 負責看呼叫鏈（`Ctrl+點擊`）、查 DB、視覺化看 Git Diff，以及 AI 觸發熔斷時下中斷點（Breakpoint）除錯。
- **模式 B｜IDE 原生串接 ACP（Agent Client Protocol）★ 跨工具開放標準**：
  - **ACP 是什麼？** 由 JetBrains 與 Zed 共同推動的開放協定，相當於 **「AI Coding Agent 界的 LSP」**（本機透過 JSON-RPC over `stdio`、遠端走 HTTP/WebSocket 通訊）。任何支援 ACP 的 IDE（IntelliJ IDEA、Rider、GoLand、RustRover、Zed、Neovim 等）都可直接原生嵌入任何支援 ACP 的外部 Agent（如 Gemini CLI、Claude Code、Codex CLI 等），**無須離開慣用 IDE，即可原生審 Diff、管權限並隨時切換 Agent**。
  - **JetBrains / IntelliJ 串接方式**：於 AI Chat 面板選擇 **Install From ACP Registry**（或 `Settings → Tools → AI Assistant → Agents`），亦可用本機 `~/.jetbrains/acp.json` 掛載自訂 Agent（不需額外訂閱 JetBrains AI，只需該 Agent 自身帳號／金鑰即可）。
  - **一句話分清 ACP vs. MCP**：**ACP** 是「**IDE ↔ AI Agent**」的標準介面；**MCP** 是「**AI Agent ↔ 外部工具／資料源**（如 DB、瀏覽器、GitHub）」的標準介面，兩者互補。
- **模式 C｜慣用 IDE ＋ 內建終端機 AI CLI**：直接在 IDE 底部 Terminal 跑 AI CLI（如 Claude Code / Gemini CLI / Codex CLI），單一視窗內完成審查與指揮。
- **模式 D｜純 IDE 專屬 AI 外掛**：適合仍以手寫為主、或受限公司內網僅核准單一外掛的環境。

### 2. 關鍵觀念轉換：改靠 CLI，不靠 IDE 綠色按鈕
AI 無法去點 IDE 裡的「執行 ▶」按鈕，因此本機必須裝好 **CLI 工具鏈**（加 Git 與 `gh` CLI，以及選配 Docker）。**底層全 AI 開發架構（01～08）跨語言完全通用，換語言只是換對應的 CLI 工具鏈：**

| 語言 / 生態 | 慣用輔助 IDE | 版本與相依鎖定 | 靜態 / 型別 / 架構檢查（V1） | 單元與整合測試（V2） | DB Migration |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Java（Spring Boot）** | IntelliJ IDEA | `./mvnw`（`pom.xml`）或 `./gradlew` | `javac`、Checkstyle / SpotBugs、**ArchUnit**、Semgrep | JUnit 5、`@SpringBootTest` ＋ Testcontainers | Flyway / Liquibase |
| **TypeScript / Vue / React** | VS Code / WebStorm | `package-lock.json` / `pnpm-lock.yaml` | `tsc` / `vue-tsc`、ESLint / Biome、Dependency-Cruiser | Vitest / Jest、Playwright（E2E） | Prisma Migrate / Drizzle Kit |
| **C#（.NET）** | Rider / Visual Studio | `global.json`、`Directory.Packages.props` | `dotnet build`、Roslyn Analyzers、**NetArchTest** | xUnit / NUnit、`WebApplicationFactory` ＋ Testcontainers | EF Core Migrations / DbUp |
| **Go** | GoLand / VS Code | `go.mod`、`go.sum` | `go vet`、`golangci-lint` | `go test ./...`、`testcontainers-go` | golang-migrate / goose / Atlas |
| **Rust** | RustRover / VS Code | `Cargo.toml`、`Cargo.lock`、`rust-toolchain.toml` | `cargo check`、`cargo clippy -- -D warnings`、`cargo fmt --check` | `cargo test`、`sqlx::test` / Testcontainers | sqlx-cli / refinery / Diesel |
| **Python（FastAPI / Django）** | PyCharm / VS Code | `uv.lock` / `poetry.lock` | `ruff`（Lint + Format）、`mypy` / `pyright` | `pytest`、FastAPI `TestClient` ＋ Testcontainers | Alembic / Django Migrations |

---

## 三、新專案（Greenfield）實戰啟動流程：從 0 到 1

> **核心鐵律**：**還沒寫任何業務功能之前，先把「地基＋護欄＋空殼驗證產線」跑成綠燈！**

### Phase 0｜搭建 AI 開發地基（開工第 1 天）

| 順序 | 要做什麼 | 產出檔案 / 設定 | 對應參考 |
| :--- | :--- | :--- | :--- |
| **1. Git 安全網** | 初始化 Repo、設好排除檔與換行規則、遠端開啟 `main` 分支保護與 Squash Merge | `.gitignore`、`.gitattributes`、`.github/PULL_REQUEST_TEMPLATE.md` | [05-Git架構](./05-Git架構與全AI協作版控指南.md) |
| **2. L0 憲法與地圖** | 寫出極簡入口地圖與核心紅線（如：必先看 Spec、禁擅自加套件、禁 AI 自行 `merge`、禁 `byte[]` 改 Stream、防作弊條款） | `AGENTS.md`、`.agents/rules/` | [02-Context架構](./02-Context與檔案即記憶體架構.md) |
| **3. L1 全局藍圖與 ADR** | 定義系統範圍、角色權限矩陣、目錄分包與資料模型原則；把技術選型、主鍵／刪除策略、認證方案寫成首批 ADR | `docs/PRD.md`、`docs/ARCHITECTURE.md`、`docs/adr/001~003` | [02-Context架構](./02-Context與檔案即記憶體架構.md)、[06-DB規範](./06-資料庫設計與AI協作規範.md)、[07-資安架構](./07-資安與權限架構設計.md) |
| **4. 跑通空殼與 `verify` 產線** | 建立前後端骨架、Flyway Migration（`ddl-auto=validate`）、Seed 腳本、OpenAPI 契約同步、Linter/ArchUnit、1 支健康檢查整合測試、根目錄 `verify` 指令與 CI | 專案骨架、`db/migration/V1__init.sql`、CI 設定 | [03-驗證閉環](./03-開發閉環與自我驗證迴圈設計.md)、[04-環境架構](./04-開發與環境架構設計.md) |

### Phase 1｜功能垂直切片循環（從第一個功能重複跑到上線）

挑最小、最基礎的垂直切片起步（例如：`001 認證與權限` → `002 基礎資料 CRUD` → `003 核心業務與簽核流程`），每個功能重複走完這 7 步：

```text
① 開分支      從最新 main 切短命功能分支（feat/001-xxx）
     │
② 寫 Spec     人類用白話講需求 → AI 反問邊界問題 → 起草 specs/001-xxx.md（含 AC、Non-Goals、角色權限矩陣）
     │        ★ Gate 1：人類審核「要做對的事」
     ▼
③ 定契約設計  AI 產出 ER 圖、Migration 草案、API DTO 契約、鎖與索引策略（必要時補 ADR）
     │        ★ Gate 2：人類審核「資料與系統結構」
     ▼
④ AI 自治開發 Builder 寫 Migration ＋ 後端 ＋ 前端 ＋ 單元/整合測試 → 本地跑通 `verify`（分小 Commit 存檔）
     │
⑤ 獨立驗收    QA 依 AC 驗正常流程、401/403 越權、Playwright E2E 與畫面截圖
     │        Reviewer 唯讀審查 Diff（資安、架構規則、有無偷加 skip/ignore、文件是否同步）
     │        （任一未過 → 退回 Builder 修正，最多重試 3 次超限升級人類）
     ▼
⑥ 開 PR 放行  AI 推分支並開 PR（附驗證證據與截圖）→ CI 自動跑 `verify` 全綠
     │        ★ Gate 3：人類公審 Diff ＋ 實測核心操作 → 按 Squash and Merge（刪分支）
     ▼
⑦ 經驗沉澱    更新 `docs/PROGRESS.md`；把這輪 AI 踩的坑固化成新 Rule / Linter / Semgrep / Skill / ADR
```

---

## 四、舊專案（Brownfield / Legacy）導入與維護流程

> **最高原則**：**絕對不要停工一兩個月重寫或補完所有文件！** 採 **「先止血建極簡地圖 → 動到哪裡補到哪裡（Touch-and-Document）→ 新舊隔離漸進演化」**。

### Stage 1｜止血與極簡地圖（開工前 1～2 小時，零風險）
1. **建立極簡 `AGENTS.md`**：讓 AI 讀設定檔與目錄結構，記下怎麼啟動、怎麼跑測試、各目錄用途、**公司強制規範**（如代碼制／字串日期／禁外鍵／手寫 SQL）與**歷史地雷禁區**。
2. **立下舊專案第一條 L0 紅線**：
   > **「嚴格最小改動（Minimal Diff）：禁止順手重構、格式化或修改與本次任務無關的任何舊檔案！」**
3. **讓隱藏邏輯可見**：若專案有祖傳資料庫 `PKG / Function / View`，優先匯出放進 Git（或專用參考目錄），避免 AI 盲改應用程式。

### Stage 2｜唯讀考古畫現況粗稿（半天內）
- 派唯讀角色掃描主入口與核心模組，產出 1～2 頁「現況版 `docs/ARCHITECTURE.md`」，標出**乾淨區 vs. 歷史債區域（Legacy Zone）**；人類花 10 分鐘修正誤差即可，不求 100% 精準。

### Stage 3｜日常維護循環（修 Bug／改既有功能）

```text
① 切短命分支   從 main 切 fix/xxx 或 feat/xxx
     │
② 局部考古     只叫 AI 讀「本次相關」的舊程式碼與 SQL/PKG（不掃全專案）
     │         → 產出精簡的「變更規格（Change Spec）」：現況怎麼跑 → 要改什麼 → 驗收標準 → 人類確認
     ▼
③ 先鋪保護網 ★ 動舊程式前，先寫「行為鎖定整合測試（Characterization Test）」鎖住既有正確行為，防修 A 壞 B！
     │
④ 最小改動     AI 依 Minimal Diff 原則修改並補上這次新需求的測試 → 跑通受影響測試與靜態檢查
     │
⑤ 開 PR 公審   AI 開 PR 附修改前後驗證證據 → CI 綠燈 → 人類審核 Diff（確認沒亂動無關檔案）→ Squash Merge
     │
⑥ 順手沉澱     把這次考古挖到的隱藏地雷（例如某個歷史奇葩規則）補進 ADR、CODE_TABLE 或 Rules
```

> **20/80 複利效應**：跑完 1～2 個月後，系統裡最常變動、最核心的 20% 程式碼會自然長出完整規格、測試保護網與 ADR；另外 80% 沒人動的老古董零成本浪費。

### Stage 4｜舊專案加新功能與技術債維護
- **新增全新功能（新舊隔離／絞殺者策略）**：在 `AGENTS.md` 劃清界線——舊目錄維持最小改動；**全新業務模組一律放在新目錄並走完整新專案規範**（Spec、權限矩陣、自動化測試、不繼續往胖 Service 或胖 PKG 塞新業務）。
- **框架／套件升版與結構重構**：**永遠獨立開分支與獨立 PR**（只升版或只重構、絕不混業務功能），先確認測試保護網到位再小步推進（詳見 [04-開發與環境架構設計.md](./04-開發與環境架構設計.md)）。

---

## 五、新專案 vs. 舊專案啟動總對照（一頁速查）

| 比較項目 | 新專案（Greenfield） | 舊專案（Brownfield / Legacy） |
| :--- | :--- | :--- |
| **第一步先做什麼？** | 建 Git 保護 ＋ L0/L1 藍圖 ＋ **跑通空殼 `verify` 與 CI** | 建極簡 `AGENTS.md` ＋ **立下 Minimal Diff 紅線** ＋ 1 頁現況粗稿地圖 |
| **Spec 怎麼寫？** | 每個功能寫完整 **Feature Spec**（從 0 定義規則與權限矩陣） | 不補不動的舊功能；只針對當次任務寫 **Change Spec**（現況 → 變更） |
| **測試起手式** | 隨每個垂直切片同步寫單元／整合／E2E 測試 | **動舊碼前先補「行為鎖定測試」**，鎖住原行為防修 A 壞 B |
| **最關鍵防呆紅線** | 守架構分層、權限必測 401/403、禁擅自加套件、禁作弊 | **嚴禁順手重構或格式化無關舊檔**；先讓祖傳 SQL/PKG 進版控可見 |
| **ADR 主要來源** | 主動拍板技術與架構取捨時記錄 | 考古挖出歷史奇葩規則、公司強制規範或隱藏地雷時補記 |
| **最致命地雷** | 還沒建好 `verify` 與 DB Migration 就叫 AI 狂寫 50 個檔案 | 想停工一個月先把所有舊碼重寫或補滿文件 |

---

## 六、日常 AI 開發「開工 6 步速查卡」

每次準備開啟一個新任務時，照這 6 行檢查就不會跑偏：
1. **分清任務**：這是新功能、修 Bug，還是純升版／重構？（不同類型不混在同一個 PR）
2. **先切分支**：從最新 `main` 切出短命分支，絕不在 `main` 上直接讓 AI 改檔。
3. **先定規格再寫碼**：複雜任務先過 **Gate 1（Spec + 權限）** 與 **Gate 2（Schema/契約）**；改舊碼先補保護測試。
4. **小步存檔、機器把關**：AI 每過小里程碑留 Commit，交付前必跑 `verify`（靜態＋測試＋權限 401/403）。
5. **獨立驗收、PR 公審**：QA / Reviewer 隔離檢核後由 AI 開 PR 附證據；人類看 Diff 與結果後按 **Squash and Merge**。
6. **2 分鐘覆盤**：今天 AI 有踩到以後可能再犯的坑嗎？立刻收斂成 1 條 Rule / Linter / Skill / ADR！

---

## 七、系列手冊總覽

- 📖 [總目錄與閱讀地圖（README.md）](./README.md)
- **Step 1**：[01-AI協作角色設計.md](./01-AI協作角色設計.md)
- **Step 2**：[02-Context與檔案即記憶體架構.md](./02-Context與檔案即記憶體架構.md)
- **Step 3**：[03-開發閉環與自我驗證迴圈設計.md](./03-開發閉環與自我驗證迴圈設計.md)
- **Step 4**：[04-開發與環境架構設計.md](./04-開發與環境架構設計.md)
- **Step 5**：[05-Git架構與全AI協作版控指南.md](./05-Git架構與全AI協作版控指南.md)
- **Step 6**：[06-資料庫設計與AI協作規範.md](./06-資料庫設計與AI協作規範.md)
- **Step 7**：[07-資安與權限架構設計.md](./07-資安與權限架構設計.md)
- **Step 8**：[08-全AI開發實戰啟動流程（新專案vs舊專案）.md](./08-全AI開發實戰啟動流程（新專案vs舊專案）.md)（本篇）
- **Step 9**：[09-省Token與AI成本治理實戰.md](./09-省Token與AI成本治理實戰.md)
