# ADR-004：資料庫 Schema 設計規範、無物理外鍵護欄與 Flyway Migration 策略

- **日期**：2026-12-16
- **狀態**：已採納
- **決策者**：架構師

---

## 一、背景（Context）
StaffHub 採用 **PostgreSQL ＋ MyBatis（手寫 SQL）**，在開始設計第一批業務資料表（帳號認證、RBAC、部門與員工管理、請假簽核）前，必須先統一全專案的 Schema 設計風格、主鍵策略、資料刪除模型、稽核欄位與結構版控方式，避免不同功能切片與不同 AI 角色建出風格分歧的資料表或遺漏防呆約束。

## 二、考慮過的方案（Options Considered）
- **方案 A：全現代標準風格（含物理 FK）**
  - 優點：DB 層自動攔截孤兒資料。
  - 缺點：在高併發寫入、批次資料匯入、歷史表歸檔或未來資料拆分時，物理外鍵鎖定與操作彈性受限。
- **方案 B：現代精確型別 ＋ 禁用物理外鍵（搭配 4 條應用層與索引護欄）**
  - 優點：保留 PostgreSQL 精確型別（`DATE`、`TIMESTAMP`、`DECIMAL`）、語意英文狀態與 `NOT NULL / UNIQUE / CHECK` 硬約束，同時保有中大型企業常見的無物理 FK 操作彈性；透過強制索引、ER 圖與整合測試補足關聯一致性。
  - 缺點：須嚴格執行無 FK 護欄，禁止應用層漏驗父紀錄或漏建 `*_id` 索引。
- **方案 C：全面模擬傳統企業強制規範（無 FK ＋ 數字代碼制 ＋ `CHAR(8)` 字串日期）**
  - 缺點：需額外維護大量 `TypeHandler` 與代碼表對照，對無歷史包袱的新系統會增加不必要複雜度。

## 三、最終決定（Decision）
採用 **方案 B：現代精確型別 ＋ 禁用物理外鍵（No Physical FK）＋ `BIGINT` 自增主鍵 ＋ 業務狀態優先 ＋ Flyway 不可變 Migration**。

### 1. 命名與型別規範（現代精確型別）
- **命名慣例**：資料表與欄位一律使用小寫 **`snake_case`**；表名採**複數**（如 `users`、`departments`、`employees`、`leave_requests`）。
- **主鍵（Primary Key）**：統一採用 **`BIGINT GENERATED ALWAYS AS IDENTITY`**（PostgreSQL 標準自增主鍵）。
  - 需對外顯示或人工識別的業務代碼（如員工編號 `employee_no`、假單單號 `request_no`）一律以獨立 `VARCHAR` ＋ `UNIQUE` 欄位分開管理，不混作技術主鍵。
- **狀態欄位**：採用語意英文 **`VARCHAR(32)`**（如 `ACTIVE`、`DISABLED`、`RESIGNED`、`PENDING`、`APPROVED`、`REJECTED`、`CANCELLED`），搭配 Java Enum 嚴格對映，禁止使用裸數字代碼。
- **數值與日期時間**：
  - 金額、時數、天數等精確數值一律使用 **`DECIMAL(10, 2)`**（嚴禁 `FLOAT` / `DOUBLE`）。
  - 純日期（如到職日、請假日期）使用 **`DATE`**。
  - 事件時間點（如建立時間、最後登入時間）一律使用 **`TIMESTAMP`**（`TIMESTAMP WITHOUT TIME ZONE`，全系統統一鎖定單一時區 **`Asia/Taipei`**，對應 Java **`LocalDateTime`**；2026-12-16 由架構師於 `V2` 合併前修訂）。
- **保留資料庫約束**：除了禁用物理 `FOREIGN KEY` 之外，**強制善用 `NOT NULL`、`UNIQUE` 與 `CHECK`**（例如 `CHECK (remaining_hours >= 0)`、`CHECK (end_date >= start_date)`），讓資料庫承擔最大程度的資料正確性防呆。

### 2. 禁用物理外鍵（No Physical FK）的 4 條強制防雷護欄
1. **統一邏輯關聯命名與文件化**：所有邏輯外鍵欄位一律命名為 **`<目標單數表名>_id`**（如 `department_id`、`employee_id`、`approver_id`），必須於 `docs/project/ARCHITECTURE.md` 的 Mermaid ER 圖與 Migration SQL `COMMENT ON COLUMN` 清楚註明邏輯參照目標。
2. **強制為所有 `*_id` 建立索引**：每一支建表 Migration 中，**所有邏輯關聯欄位 `*_id` 一律手動建立索引**（或納入複合索引的最左前綴），防止 JOIN 或清單查詢退化為全表掃描。
3. **應用層交易把關與禁止物理刪除**：所有寫入子紀錄的 Service 必須於 `@Transactional` 內先驗證父紀錄存在且狀態合法；主檔／交易資料一律以業務狀態取代 `DELETE`，避免產生孤兒紀錄。
4. **整合測試必驗孤兒資料攔截**：凡涉及父子關聯的寫入 API，整合測試必寫負向案例驗證「傳入不存在的父 ID 時，後端明確回傳業務錯誤（`HTTP 200` + `status = "01"` 或 `"03"`）且不寫入髒資料」。

### 3. 業務狀態優先、稽核欄位與併發控制
- **業務狀態優先（不無腦軟刪除）**：人員離職、帳號停用、單據作廢一律採明確業務狀態，**不盲目加 `deleted_at`**，從源頭避開軟刪除與 `UNIQUE` 約束衝突的地雷。
- **統一 4 個稽核欄位**：所有核心業務表必須包含：
  - `created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - `updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - `created_by BIGINT`（對應操作者 `users.id`，系統初始化／排程可為 `NULL`）
  - `updated_by BIGINT`
- **併發控制**：
  - 狀態機／主檔防覆寫（如主管簽核假單、更新員工資料）：表上加入 **`version BIGINT NOT NULL DEFAULT 0`**，於 MyBatis `UPDATE ... WHERE id = #{id} AND version = #{version}` 實作樂觀鎖（影響筆數為 `0` 即拋業務衝突例外）。
  - 高競爭額度扣抵（如特休餘額預扣）：於交易內使用 `SELECT ... FOR UPDATE` 悲觀鎖，並搭配額度快照表 ＋ 不可變異動流水帳表（Ledger）。

### 4. Flyway Migration 版控策略（下一張 PR 正式導入）
- **立即導入 Flyway**：於下一個實作分支導入 Spring Boot 4.1.3 對應的 Flyway Starter 與 PostgreSQL 模組（實作前依 Maven BOM 核對準確座標，需經人類核准相依變更）。
- **收編 `SPRING_SESSION`**：以 **`V1__init_spring_session.sql`** 正式版控 `SPRING_SESSION` 與 `SPRING_SESSION_ATTRIBUTES`（取代 `ADR-002` 過渡期的自動建表），並將 `spring.session.jdbc.initialize-schema` 正式改為 **`never`**。
- **不可變鐵律（Immutable Migrations）**：所有 Migration 檔存放於 `staffhub-backend/src/main/resources/db/migration/`，命名為 `V<版本>__<簡短英文描述>.sql`；**已合併至 `master` 的舊 Migration 永遠禁止回頭修改**，結構變更一律新增下一版號檔案。
- **MyBatis 真實測試驗證**：所有 `staffhub_test` 整合測試啟動時自動跑完最新 Flyway Migration，確保每條 MyBatis SQL 在真實 PostgreSQL Schema 上驗證欄位與型別無誤。

## 四、影響與約束（Consequences & Guardrails）
- **新增套件核准（預告）**：核准於下一個實作分支引入 Flyway（Spring Boot 4.1.3 對應 Starter 與 PostgreSQL 支援模組）。
- **同步納入 L0 紅線**：於 `.agents/rules/engineering-and-security.md` 明確補入「禁止物理 FK 時，所有 `*_id` 必建索引且應用層於交易內檢核父紀錄存在」。
- **解除 `ADR-002` 過渡期備註**：待 Flyway `V1__init_spring_session.sql` 落地後，即完成 `ADR-002` 所約定之「關閉 `initialize-schema: always`」收尾。
