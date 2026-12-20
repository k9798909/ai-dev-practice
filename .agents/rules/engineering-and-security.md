# L0 規則：工程品質、資料庫與資安紅線

## 1. 共用工具與相依治理
- **禁止重複造輪子**：撰寫日期、權限、檔案處理或統一回應前，必先查閱 `docs/project/ARCHITECTURE.md` 中的共用工具索引。
- **新增套件必經人類核准**：未經人類同意，禁止擅自修改相依清單（如 `pom.xml`、`package.json`）引入新的第三方套件。
- **第三方隔離**：外部服務（寄信、通知、外部 API）一律透過介面與 `infra/` 配接層隔離，禁止業務 Service 直接耦合第三方 SDK。

## 2. 效能與資源防呆
- **檔案處理強制使用串流（Stream）**：禁止將檔案完整讀入記憶體（如 `byte[]`、`Buffer`、`readAllBytes`），所有上傳、下載、轉檔皆須以 Stream 串流處理並限制大小上限。
- **資料庫交易與無物理外鍵紅線**：`@Transactional` 內嚴禁呼叫外部慢速服務（寄信、外部 HTTP API）；禁止使用 `ddl-auto=update`，結構變更一律走 Flyway Migration（存放於 `db/migration/`，命名強制採 `V<遞增整數>__<snake_case英文描述>.sql` 雙底線格式，並附 `COMMENT ON TABLE/COLUMN` 中文註解，且禁止回頭修改已合併的舊 Migration）；全專案不設物理外鍵（見 `ADR-004`），但所有邏輯關聯鍵 `*_id` 必建索引、必註明邏輯關聯，並於應用層交易內驗證父紀錄存在且以業務狀態取代物理刪除。
- **MyBatis 實體與 Mapper 參數約定**：持久化 Entity 採 Lombok `@Data @Builder @NoArgsConstructor @AllArgsConstructor`（含機密欄位者必加 `@ToString(exclude = ...)`），對外 DTO 維持不可變 `record`；Mapper 之 `insert` / `update` 若參數達 **3 個以上**，一律改傳 Entity 物件並於 `<insert>` 啟用 `useGeneratedKeys="true" keyProperty="id"` 回填主鍵，1～2 個輕量操作（如 `findById`、`updateLastLoginAt`、`insertUserRole`）維持 `@Param`。
- **查詢參數物件化（Query / Parameter Object）**：Controller 與 Service 方法參數超過 3～4 個時，一律收斂為專屬查詢物件（`GET` 端點使用 Spring MVC 物件綁定＋Bean Validation，如 `EmployeeQueryRequest`），操作者身分與權限旗標亦收斂成上下文 `record`（如 `EmployeeOperatorContext`），禁止排出冗長參數列。
- **避免濫用 `List.copyOf` / `Set.copyOf`**：一般查詢／分頁 DTO、API 回應與單次請求計算結果不強制防禦性不可變拷貝（改用 `list == null ? List.of() : list` 即可，避免額外陣列配置與集合含 `null` 元素拋出 NPE）；僅於跨執行緒共享、安全主體（如 `StaffHubUserPrincipal`）、全域快取或常數設定集合時使用不可變拷貝。

## 3. 資安與權限紅線
- **後端強制鑑權與防 IDOR**：前端隱藏元件絕非安全防線；所有受保護 API 必在後端驗證角色權限與資料歸屬，操作者身分一律從後端安全上下文取得，嚴禁信任前端傳入的 `userId` / `employeeId`。
- **DTO 隔離**：Controller 禁止直接接收或回傳資料庫 Entity。
- **防注入與日誌脫敏**：SQL 100% 參數綁定（嚴禁 `${}` 與字串拼接）；Log 禁止印出密碼、Token、身分證字號等機密個資；錯誤回應禁止對外洩漏 Stack Trace。
- **零硬編碼機密與測試密碼**：嚴禁於 `src/main` 或 `src/test` 任何程式碼中硬編碼真實或模擬強密碼字面量（如 `PASSWORD = "Abc!123"`），避免觸發 Git Secret Guard／SonarQube 告警；環境機密一律由 `.env`／環境變數注入，單元與整合測試所需密碼一律於執行期以 `UUID.randomUUID()` 動態產生。

## 4. 程式碼格式與繁體中文 Javadoc 規範
- **格式對齊與自動化檢查**：遵循根目錄 `.editorconfig`（Java 採 4 空白縮排、單行上限 120 字元、禁止 `*` wildcard import、UTF-8 與 LF 換行）；修改後端 Java 程式碼後須執行 `./mvnw spotless:apply`（Windows：`.\mvnw.cmd spotless:apply`）並確保 `spotless:check` 通過。
- **繁體中文 Javadoc**：所有 Javadoc 與說明註解一律使用**繁體中文**，且 Javadoc 一律採用**標準多行格式**（`/**` 與 `*/` 獨立成行，不使用單行 `/** ... */`），與 IntelliJ 原生排版對齊。
  - **必寫範圍**：所有 `public` 類別／介面／Enum／`record` 必寫簡明類別說明（職責與設計目的）；所有 `public` 業務方法（Controller 端點、Service 方法、共用工具、自訂例外）必寫用途、關鍵業務規則與必要之 `@param`／`@return`／`@throws`（DTO 欄位或名稱已自明之簡單參數免寫冗長廢話，避免浪費 Output Token）。
  - **測試檔繁中說明**：所有單元與整合測試類別必寫繁體中文類別說明；每個 `@Test` 方法採 **`@DisplayName("...")` 與繁中多行 Javadoc 二擇一**即可（寫清 Given / When / Then，勿兩者重複抄寫同一段話），長整合測試關鍵步驟以繁中行內註解標註。
  - **解釋 Why 而非翻譯語法**：安全防呆或特殊實作（如正則邊界、Filter 順序）應補註解說明「為何這樣寫」；嚴禁為顯而易見的簡單 getter 或 Lombok 欄位撰寫重複名稱的廢話註解。
