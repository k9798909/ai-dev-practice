# L0 規則：工程品質、資料庫與資安紅線

## 1. 共用工具與相依治理
- **禁重複造輪子**：寫日期、權限、檔案、回應前先查 `docs/project/ARCHITECTURE.md` 共用工具索引。
- **加套件必核准**：未經人類同意，禁改 `pom.xml`、`package.json` 引入新第三方套件。
- **第三方隔離**：寄信、通知、外部 API 一律透過介面與 `infra/` 配接層隔離。

## 2. 效能、資料庫與 MyBatis
- **檔案串流**：上傳、下載、轉檔禁整檔讀入記憶體（`byte[]`、`readAllBytes`），必用 Stream 並限大小。
- **交易與 Migration**：`@Transactional` 內禁呼叫外部慢速服務；禁 `ddl-auto=update`；結構變更走 Flyway `db/migration/V<N>__<snake_case>.sql`（附 `COMMENT ON TABLE/COLUMN`），禁改已合併舊檔。
- **無物理外鍵（`ADR-004`）**：所有邏輯關聯鍵 `*_id` 必建索引並註明來源，交易內驗證父紀錄存在，業務狀態取代物理刪除。
- **MyBatis 參數與 Entity**：Entity 用 Lombok `@Data @Builder @NoArgsConstructor @AllArgsConstructor`（機密欄位加 `@ToString(exclude = ...)`），DTO 用不可變 `record`；`insert`/`update` 達 3 參數以上傳 Entity（`useGeneratedKeys="true" keyProperty="id"`），1～2 參數維持 `@Param`。
- **查詢參數物件化**：Controller / Service 參數逾 3～4 個時收斂為 Query / Context 物件。
- **避免濫用 `List.copyOf` / `Set.copyOf`**：一般 DTO／單次查詢用 `list == null ? List.of() : list`；僅跨執行緒共享、安全主體、全域快取或常數集合用不可變拷貝。

## 3. 資安與權限紅線
- **後端強制鑑權與防 IDOR**：所有受保護 API 必在後端驗權限與資料歸屬；操作者身分從安全上下文取得，禁信前端傳入的 `userId` / `employeeId`。
- **DTO 隔離**：Controller 禁直接收發資料庫 Entity。
- **防注入與脫敏**：SQL 100% 參數綁定（禁 `${}` 與拼接）；Log 禁印密碼、Token、身分證字號；錯誤回應禁洩漏 Stack Trace。
- **零硬編碼密碼**：`src/main` 與 `src/test` 皆禁硬編碼密碼字面量；測試密碼一律用 `UUID.randomUUID()` 動態產生，環境機密由 `.env`／環境變數注入。

## 4. 格式與繁體中文 Javadoc
- **格式**：依 `.editorconfig`（Java 4 空白、單行 120 字元、禁 `*` import、UTF-8、LF）；改完 Java 必跑 `./mvnw spotless:apply` 並通過 `spotless:check`。
- **繁中多行 Javadoc**：一律繁體中文、`/**` 與 `*/` 獨立成行。
  - `public` 類別／介面／Enum／`record` 與業務方法必寫用途與關鍵規則（自明 DTO 欄位／簡單 getter 免廢話）。
  - 測試類必寫類別說明；`@Test` 採 `@DisplayName` 或繁中 Javadoc 二擇一，長流程加行內註解說明 Why。
