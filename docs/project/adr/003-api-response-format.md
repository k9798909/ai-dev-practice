# ADR-003：API 回傳格式與錯誤處理規範（混合分層制）

- **日期**：2026-12-16
- **狀態**：已採納
- **決策者**：架構師

---

## 一、背景（Context）
前後端分離開發中，若沒有統一的 API 回應結構與錯誤處理邊界，AI 極易在不同 Controller 混用 `HTTP 400`、`HTTP 200`、裸資料或把驗證錯誤混塞進 `data`，導致前端 TypeScript 型別混亂、無法統一攔截錯誤，也容易讓整合測試誤判「假綠燈」。

## 二、考慮過的方案（Options Considered）
- **方案 A：混合分層 ＋ 單一統一信封 `ApiResponse<T>`（含獨立 `errors` 欄位）**
  - 安全與系統層嚴守真實 HTTP 狀態碼（`401` / `403` / `404` / `500`），且 JSON `status` 直接對齊 HTTP 狀態碼字串（`"401"` / `"403"` / `"404"` / `"500"`），零額外記憶負擔。
  - 業務層統一回傳 `HTTP 200 OK`，並細分 `"00"`（成功）、`"01"`（查無資料）、`"02"`（輸入參數錯誤）、`"03"`（業務規則錯誤）。
  - 欄位驗證錯誤獨立放於 `errors` 陣列，`data` 永遠嚴格只承載成功時的業務 DTO（失敗時必為 `null`），維持 Java 泛型與前端 TypeScript 強型別純淨。
- **方案 B：HTTP 200 與非 200 分家成兩套 Response 模型**
  - 缺點：前後端皆須維護兩套 Response DTO，Spring Security Handler 與 `@RestControllerAdvice` 無法共用單一回應模型。
- **方案 C：純標準 RESTful（RFC 9457 `ProblemDetail`）**
  - 缺點：正常業務拒絕亦回傳 `4xx`，較不符合台灣企業內網監控與前端單一攔截器習慣。

## 三、最終決定（Decision）
採用 **方案 A：混合分層制 ＋ 單一 `ApiResponse<T>`（5 欄位）**，全專案所有 `/api/**` 端點強制統一使用。

### 1. 統一 JSON 信封結構（5 個固定欄位）

**成功回應（`HTTP 200`, `status = "00"`）**：
```json
{
  "status": "00",
  "message": "成功",
  "data": { "id": 1, "name": "王小明" },
  "errors": null,
  "traceId": "c2f1a8e4-9b30-4f7e-9c12-6e8b9a1d2e3f"
}
```

**輸入參數錯誤回應（`HTTP 200`, `status = "02"`）**：
```json
{
  "status": "02",
  "message": "輸入參數驗證失敗",
  "data": null,
  "errors": [
    { "field": "email", "message": "Email 格式不正確" }
  ],
  "traceId": "c2f1a8e4-9b30-4f7e-9c12-6e8b9a1d2e3f"
}
```

欄位定義：
- `status`（`String`，必填）：集中於共用 Enum `ApiStatus` 定義，**嚴禁在 Controller 或 Service 硬寫魔法字串**。
- `message`（`String`，必填）：對使用者友善的簡短說明。
- `data`（`T | null`）：**僅放成功時的業務 DTO**；所有非 `"00"` 回應一律為 `null`。
- `errors`（`List<FieldErrorDetail> | null`）：**僅於 `"02"` 輸入參數驗證失敗時提供**，格式為 `[{ "field": "...", "message": "..." }]`（採陣列以支援單欄位多重驗證錯誤）；其他場景一律為 `null`。
- `traceId`（`String`，必填）：每次請求由 `TraceIdFilter` 產生（或沿用合法傳入的 `X-Trace-Id`），同步寫入 Logback MDC、回應 Header `X-Trace-Id` 與 JSON `traceId`。

### 2. HTTP 狀態碼與 `ApiStatus` 完整對照表

| 場景 | HTTP Status | `ApiStatus` (`status`) | `data` / `errors` | 處理位置 |
| :--- | :---: | :---: | :--- | :--- |
| 請求成功（查詢、建立、更新、刪除） | `200 OK` | `"00"` | `data = T`、`errors = null` | Controller 回傳 `ApiResponse.ok(...)` |
| 查無業務資料（如查無該員工／假單） | `200 OK` | `"01"` | 皆為 `null` | `@RestControllerAdvice` 攔截 `ResourceNotFoundException` |
| 輸入參數錯誤（`@Valid`、格式不符、缺必填） | `200 OK` | `"02"` | `data = null`、`errors = [...]` | `@RestControllerAdvice` 攔截 `MethodArgumentNotValidException` / `ConstraintViolationException` 等 |
| 業務規則錯誤（餘額不足、狀態不符、登入帳密錯誤） | `200 OK` | `"03"` | 皆為 `null` | `@RestControllerAdvice` 攔截 `BusinessException` |
| 未登入、Session 過期 | `401 Unauthorized` | `"401"` | 皆為 `null` | Spring Security `AuthenticationEntryPoint` |
| 已登入但權限不足、跨人 IDOR、CSRF 驗證失敗 | `403 Forbidden` | `"403"` | 皆為 `null` | Spring Security `AccessDeniedHandler` / `@RestControllerAdvice` |
| 查無此 API 路徑（路由不存在） | `404 Not Found` | `"404"` | 皆為 `null` | `@RestControllerAdvice` 攔截 `NoResourceFoundException` |
| 系統未預期例外（DB 斷線、NPE 等） | `500 Internal Server Error` | `"500"` | 皆為 `null` | `@RestControllerAdvice`（僅記 Log + `traceId`，對外回固定脫敏訊息） |

## 四、影響與約束（Consequences & Guardrails）
- **單一封裝工具**：所有 Controller 一律回傳 `ApiResponse<T>`，所有錯誤統一由 `GlobalExceptionHandler` 與 Spring Security Handler 輸出；建立後須登記至 `docs/project/ARCHITECTURE.md` 共用工具索引。
- **前後端攔截器職責清晰**：前端 Axios 成功攔截器（`200`）依 `00 / 01 / 02 / 03` 分流處理（`02` 讀 `errors` 綁表單紅框）；錯誤攔截器（非 `200`）依 HTTP `401 / 403 / 404 / 500` 處理並讀取同一套 JSON 的 `message` 與 `traceId`。
- **防假綠燈鐵律**：所有後端整合測試與前端測試**嚴禁只斷言 HTTP `200`**，必須**同時斷言 HTTP Status 與 JSON `$.status`**（例如 `$.status == "00"`、`"01"`、`"02"`、`"03"`）。
- **日誌與錯誤脫敏**：`HTTP 500`（`status = "500"`）對外回應禁止包含 Java 類別名、SQL 語句或 Stack Trace，僅回傳通用訊息與 `traceId`。
