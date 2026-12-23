# ADR-005：前端 UI 元件庫、工具鏈與分層錯誤處理規範

- **日期**：2026-12-17
- **狀態**：已採納
- **決策者**：架構師

---

## 一、背景（Context）
StaffHub 前端（`staffhub-frontend/`）採 Vue 3 ＋ TypeScript ＋ Vite 8 ＋ Pinia ＋ Vue Router（見 [ADR-001](./001-tech-stack.md)），並須對接後端 Stateful Session Cookie ＋ SPA CSRF（[ADR-002](./002-authentication-session-jdbc.md)）與五欄位混合分層回應格式（[ADR-003](./003-api-response-format.md)）。

隨著系統進入組織部門樹（`Spec-003`）、員工主檔管理與篩選表格（`Spec-004`）等企業後台功能，若持續由每個頁面手刻大量 CSS 與重複撰寫 `try / catch`、`loading`、`fieldErrors` 樣板碼，將造成維護成本高昂與風格不一致。因此需要正式拍板前端 UI 框架、精簡工具套件與統一錯誤處理機制，作為所有前端開發的共用規範。

---

## 二、最終決定（Decision）

### 1. 前端核心套件清單（核准白名單）
在官方 `npm create vue@latest` 骨架基礎上，正式核准導入以下套件：

| 套件 | 職責定位 | 使用原則 |
| :--- | :--- | :--- |
| `axios` | 統一 HTTP Client | 全專案僅能透過 `src/api/client.ts`（`apiClient` / `httpClient`）發送請求，**禁止於元件或 Store 直接呼叫裸 `axios` 或 `fetch`** |
| `element-plus` ＋ `@element-plus/icons-vue` | 企業後台 UI 元件庫與圖示 | 全域配置 `zh-tw` 繁體中文語系；表單、表格、組織樹（`ElTree`/`ElTreeSelect`）、抽屜、彈窗、按鈕、標籤與全域提示（`ElMessage`）一律優先使用 Element Plus |
| `tailwindcss` ＋ `@tailwindcss/vite` | Layout 與間距 Utility CSS | 專門處理 Flexbox／Grid 版面、間距、對齊與 RWD；**不重複手寫大量 `<style scoped>`**，且尊重 Element Plus 元件內部樣式（不暴力覆寫全域 reset 破壞元件） |
| `@vueuse/core` | Vue 3 常用 Composable 工具箱 | 搜尋防抖（`useDebounceFn`）、頁籤標題（`useTitle`）、響應式斷點等優先複用，不重複造輪子 |
| `es-toolkit` | 現代 TypeScript 工具函式庫 | 取代傳統 `lodash`（原生 ESM、Tree-shaking 友善、完整 TS 型別），用於物件／陣列資料轉換與函式節流防抖 |
| `dayjs` | 輕量日期時間處理 | 統一格式化日期與時間（對齊 `ADR-004` 的 `Asia/Taipei` 與 `YYYY-MM-DD` / `YYYY-MM-DD HH:mm:ss` 格式），**禁止引入 `moment.js`** |

### 2. 統一 Axios API Client 與 SPA CSRF 規範（`src/api/client.ts`）
- **憑證與超時**：共用 `httpClient` 一律啟用 `withCredentials: true` 與預設 `timeout: 15_000`（單次請求可覆寫），設定 `xsrfCookieName: 'XSRF-TOKEN'` 與 `xsrfHeaderName: 'X-XSRF-TOKEN'`。
- **CSRF 協作機制**：
  - 登入後之一般請求由後端 `CsrfCookieFilter` 自動下發最新 `XSRF-TOKEN` Cookie，前端 Request Interceptor 直接從 `document.cookie` 讀取並 `decodeURIComponent` 寫入 `X-XSRF-TOKEN`。
  - 若尚未擁有 `XSRF-TOKEN` Cookie（如全新開啟 `/login`），Request Interceptor 自動先呼叫 `GET /api/auth/csrf` 完成握手（含 `inFlightCsrfHandshake` 併發去重）。
- **五欄位信封統一解包**：Response Interceptor 嚴格驗證 `ApiResponse<T>`，僅在 `status === "00"` 時解包回傳 `data`；所有非 `"00"`、非 `2xx`、逾時或斷網皆統一轉譯為 `ApiClientError`（包含 `httpStatus`、`status`、`message`、`errors`、`traceId`）。

### 3. 前端分層錯誤處理規範（杜絕每頁手寫 `try / catch`）
將前端錯誤明確拆為三層，讓頁面與業務邏輯元件只需關注成功流程：

| 錯誤層級 | 對應 `ADR-003` 狀態 | 處理位置 | 預設行為與覆寫開關 |
| :--- | :--- | :--- | :--- |
| **未授權層** | `HTTP 401` / `"401"` | Axios Response Interceptor → `registerUnauthorizedHandler` | 清空 `useAuthStore` 並導回 `/login`（安全附帶 `redirect`）；啟動靜默探測（如 `fetchMe`）傳 `skipUnauthorizedHandler: true` |
| **全域提示層** | `403`、`404`、`500`、逾時、斷網、`"01"`（查無資料）、`"03"`（業務規則錯誤） | Axios Response Interceptor → `registerErrorNotifier`（於 `main.ts` 綁定 `ElMessage.error`） | 自動彈出友善錯誤 Toast，**一般查詢與操作頁面不需手寫 `catch` 顯示錯誤**；若特定表單想改用頁內 Alert 呈現，傳入 `silentError: true` 即可靜音全域 Toast |
| **表單欄位驗證層** | `HTTP 200` ＋ `"02"`（含 `errors: [{ field, message }]`） | 共用 Composable：`useFormAction`（`src/composables/useFormAction.ts`） | 自動將 `ApiClientError.errors` 映射為 `fieldErrors`（`Record<string, string>`）直接綁定至 `<el-form-item :error="fieldErrors.xxx">`，不觸發多餘全域 Toast；同時自動管理 `loading`、`errorMessage`、`traceId` 與清除欄位錯 |

### 4. 視覺風格、深淺雙模式與樣式治理規範（告別 Class 接龍）
- **視覺風格（風格 A：現代極簡商務藍 ＋ 深淺雙模式）**：
  - 淺色模式採冷灰白頁底（`#f5f7fa`）、純白卡片（`#ffffff`）、細邊框（`#e5e7eb`）與企業商務藍主色（`#2563eb`）；深色模式採石板深藍頁底（`#0b1120`）、深灰卡片（`#111827`）與高對比藍（`#3b82f6`）。
  - 透過 `src/styles/tokens.css` 集中定義 `--sh-*` Design Tokens 並同步覆寫 Element Plus `--el-*` 變數；引入 `element-plus/theme-chalk/dark/css-vars.css` 與 Tailwind v4 `@custom-variant dark (&:where(.dark, .dark *));`，搭配 `useTheme`（`@vueuse/core` `useDark`）於 `html.dark` 同步切換並持久化至 `localStorage`。
- **4 層樣式治理紀律（杜絕 Class Soup）**：
  1. **Design Tokens（`src/styles/tokens.css`）**：所有顏色、背景、邊框、圓角、側邊欄與頂部列尺寸集中於 CSS 變數，禁止在元件散落寫死色碼（如 `bg-slate-100`、`text-slate-900` 造成深色模式失效）。
  2. **高頻版型與 UI 元件化（`src/components/`）**：優先以 `AppLayout`、`PageContainer`、`StatusTag`、`PermissionGuard`、`ThemeToggleButton` 封裝重複結構。
  3. **語意化樣式類別（`src/styles/components.css`）**：會重複出現的小區塊以 `@layer components` 封裝為 `.sh-*` 類別。
  4. **模板精簡紅線**：`.vue` 模板單一標籤的 Tailwind utility class 原則上 **不超過 4 個**（僅負責局部排版如 `flex items-center gap-3`、`mt-4`）；超過 5 個且具重複性者一律抽為共用元件或 `.sh-*` 語意類別。

### 5. Composable 與共用元件開發規範（後續功能必遵守）
- **表單提交**：所有新增／編輯／登入表單一律使用 `useFormAction`（`src/composables/useFormAction.ts`），禁止在 `.vue` 元件中重複手寫 `submitting = ref(false)` ＋ `try / catch` ＋ `for (const err of apiError.errors)` 樣板。
- **一般非同步操作與二次確認**：一般按鈕操作使用 `useAsyncAction`（位於 `src/composables/useFormAction.ts`）；危險或重要確認操作（如停用部門、停權帳號、離職標記）一律使用 `useConfirmAction`（`src/composables/useConfirmAction.ts`），禁止每頁重複手寫 `ElMessageBox.confirm` ＋ `try / catch`。
- **頁面骨架與狀態顯示**：所有登入後業務頁一律掛載於 `AppLayout` 之下並以 `PageContainer` 包裹（副標題 prop 統一為 `description`）；所有帳號／員工／部門狀態徽章一律使用 `StatusTag`。
- **權限顯示與安全邊界**：`useAuthStore().hasPermission(code)` 與 `PermissionGuard` 僅用於 UI 顯示與互動體驗控制；**所有資料權限與防 IDOR 強制由後端驗證**（嚴守 L0 資安紅線）。

### 6. UI 互動模式與表單載體規範（Modal vs 獨立頁面）
後續新功能開發一律依欄位複雜度與流程長度採**雙軌制**選擇互動載體，避免風格分岔：

| 載體類型 | 適用情境 | 範例 |
| :--- | :--- | :--- |
| **彈窗（`FormDialog` / `el-dialog`）** | 欄位少（原則上 ≤ 6～8 欄）、單純主檔新增／編輯或單一快速操作 | 系統參數、選單節點、開通帳號、重設密碼、員工狀態變更、請假單核准／駁回／撤回 |
| **獨立頁面（獨立路由）** | 欄位多、含明細子表／附件上傳／簽核歷程，或需要獨立網址分享之詳情檢視 | 請假單新增與詳情（`/leaves/new`、`/leaves/:id`）、操作稽核日誌詳情（`/admin/audit-logs/:id`） |
| **抽屜（`el-drawer`，備選）** | 僅用於特殊輕量側欄預覽；主檔／表單／稽核詳情預設採獨立頁面 | — |

- **標準列表頁骨架**：`PageContainer`（`title` + `description` + `#actions`）→ `FilterBar`（篩選條件卡片，統一查詢／重設按鈕）→ `DataTableCard`（表格卡片＋右對齊分頁，統一 `page-sizes: [10, 20, 50, 100]`），搭配 `useUrlListQuery` 同步 URL query。
- **標準獨立新增／詳情頁骨架**：
  - `PageContainer` 的 `#actions` 右上角**僅放置導覽／輔助按鈕**（如「返回列表」）。
  - 內容區塊以分區 `<el-card shadow="never" class="sh-surface-card">` 由上而下呈現完整資訊與歷程。
  - **業務決策／提交按鈕**（如「核准／退回」、「撤回」、「取消／送出申請」）一律置於**對應區塊 `<el-card>` 的底部右側**，統一使用 `.sh-card-footer`（內含上邊線分隔與 `gap: 0.75rem`，不需額外手動加 `<el-divider />`），符合使用者由上而下閱讀完畢再做決策的動線；正向／主要確認按鈕放最右側，次要／否定按鈕放其左側（例如簽核按鈕置於「簽核紀錄」卡片內底部、申請人「撤回」置於「基本資訊」卡片內底部）。
- **表單彈窗 Props 統一**：所有 `*Dialog.vue` 一律使用 `v-model`（`modelValue` / `update:modelValue`），禁止混用 `v-model:visible`；`FormDialog` 的 `confirmType` 型別已收斂為 `'primary' | 'danger'`。
- **按鈕顏色、框線與尺寸收斂規範**：
  - **禁用 `type="success"` 與 `type="warning"` 按鈕**：綠、黃色保留給 `StatusTag` / `<el-tag>` 狀態標籤；按鈕僅用三層語意：`primary`（主操作／正向確認，每區塊原則上最多 1 顆）、預設白底灰框（一般／次要操作）、`danger`（危險／否定操作）。
  - **框線二分法（禁用 `plain` 混用）**：頁面與卡片內按鈕一律採實心（`primary` / `danger`）或預設白底灰框；表格操作欄統一採 `link` 無框純文字（頂欄純圖示工具按鈕採 `text` 無框）。
  - **尺寸統一**：一般頁面按鈕、卡片底部按鈕、Popover 操作按鈕與表格操作欄 `link` 文字按鈕一律採預設 `default`（不寫 `size="small"`），避免混用大小不一。
  - **表格操作欄與 Icon**：表格操作欄一律以 `.sh-table-actions` 包裹並補齊 `:icon`、維持平鋪顯示、預留充足欄寬避免換行跑版（避免於 `el-table` 固定欄內使用 `:teleported="false"` 下拉選單造成裁切）。全域 CSS（`components.css`）採中性低調風：`.el-table .el-button.is-link` 刻意置於 `@layer components` 外以確保優先權高於 Element Plus 樣式層，平時為沉穩灰（`--sh-text-secondary`）、字重 `500`、字級 `15px`，hover／focus 才顯現語意色（`primary` 藍／`danger` 沉穩紅 `#dc2626`），避免壓過資料本身；`tokens.css` 亦同步覆寫 `--el-color-danger` 家族以對齊現代商務藍色溫。
- **`<el-tag>` 狀態標籤規範**：允許使用 `size="small"`、`type="success"` / `"warning"` / `"info"` / `"primary"` / `"danger"` 與 `effect="plain"`（輔助分類／權限碼標籤），但業務狀態徽章優先使用 `StatusTag`。
- **`<el-table>` 與 `<el-descriptions>` 統一規範**：
  - 全站 `<el-table>` 一律使用 `border stripe` 且維持預設 `default` 尺寸（禁止 `size="small"`）；**禁止**在已套用 `.sh-muted-text` / `.sh-mono-code` 的元素（或任何表格儲存格）上疊加 Tailwind `text-xs` / `text-sm` / `text-[11px]`（以免覆蓋 `tokens.css` 放大後的基準字級）。
  - **表格欄位對齊統一**：文字／代碼／時間靠左（預設）；數值（天數、排序）靠右 `align="right"`；狀態／標籤／開關／類型置中 `align="center"`；操作欄統一靠右 `align="right"`（`fixed="right"`）。
  - 詳情頁與檢視區塊一律使用 `<el-descriptions :column="2" border>`，不再手刻 `grid` + `text-xs` 欄位標籤；JSON／原始快照區塊統一使用 `.sh-code-block`。
- **新頁面／PR 快速 Self-Check**：
  - [ ] 無 `<el-button>` 使用 `size="small"` / `plain` / `type="success"` / `type="warning"`
  - [ ] `<el-table>` 皆為 `border stripe`，數值靠右、標籤／狀態置中、操作欄 `align="right" fixed="right"` ＋ `.sh-table-actions`
  - [ ] 詳情區使用 `<el-descriptions :column="2" border>`，獨立卡片決策按鈕置於 `.sh-card-footer`
  - [ ] 無散落 `text-xs` / `text-sm` 覆蓋 `.sh-muted-text` / `.sh-mono-code` / `.sh-section-label`，且無硬編碼 `bg-slate-*` / `text-slate-*` / `bg-black/5`

---

## 三、影響與約束（Consequences & Guardrails）
1. **CSS 與元件一致性**：新開發頁面一律優先組合 Element Plus 元件 ＋ Tailwind CSS Utility Class，避免大量手寫客製 CSS；若樣式衝突，於 `src/assets/main.css` 採 `@import "tailwindcss";` 並確保不覆蓋 Element Plus 主題變數。
2. **測試隔離性**：`client.ts` 透過 `registerUnauthorizedHandler` 與 `registerErrorNotifier` 注入外部依賴（Router 與 `ElMessage`），確保單元測試可直接透過 `httpClient.defaults.adapter` 與 mock callback 隔離驗證，不耦合真實 DOM Toast 或網路。
3. **日期與權限碼集中管理**：日期格式化一律透過 `src/utils/date.ts`（封裝 `dayjs`）統一格式；權限碼常數集中於 `src/api/types.ts` 的 `PERMISSION_CODES`，禁止在頁面散落硬編碼字串。
4. **工具索引同步**：新增共用工具或 Composable 時，必須同步更新 [ARCHITECTURE.md](../ARCHITECTURE.md) 第五節「共用工具索引」。
