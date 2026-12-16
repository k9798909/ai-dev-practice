# ADR-003：API 回傳格式與錯誤處理規範（混合分層制）

- **日期**：2026-12-16
- **狀態**：已採納
- **決策者**：架構師

---

## 一、背景（Context）
前後端分離開發中，若沒有統一的 API 回應結構與錯誤處理邊界，AI 極易在不同 Controller 混用 `HTTP 400`、`HTTP 200`、裸資料與自訂 Map，導致前端無法統一攔截錯誤，也容易讓整合測試誤判「假綠燈」。

## 二、考慮過的方案（Options Considered）
- **方案 A：混合分層（HTTP 認證／系統層 ＋ 200 業務信封碼）**
  - 傳輸、認證、權限與未預期系統錯誤嚴守標準 HTTP 狀態碼（`401` / `403` / `404` / `500`）；業務成功與可預期業務拒絕／欄位驗證失敗統一回傳 `HTTP 200 OK` 搭配統一 JSON 信封與業務狀態碼。
  - 優點：符合台灣企業與接案系統常見實務，避免正常業務拒絕觸發監控誤報 `4xx` 警報，前端攔截器只需統一判斷 `status === "00"`。
  - 缺點：測試時不可只驗 `HTTP 200`，必須同時斷言 JSON 內的 `status` 欄位。
- **方案 B：純標準 RESTful（RFC 9457 `ProblemDetail`）**
  - 所有成功與錯誤皆以 HTTP 狀態碼（`200`/`201`/`400`/`401`/`403`/`404`/`409`/`422`/`500`）表達。
  - 優點：最貼近開放式 REST 標準。
  - 缺點：部分企業內網 WAF/Proxy 或既有前端封裝習慣不偏好大量 `4xx` 業務回應。

## 三、最終決定（Decision）
採用 **方案 A：混合分層制**，全專案所有 `/api/**` 端點強制統一使用單一 JSON 信封格式 `ApiResponse<T>`。

### 1. 統一 JSON 信封結構
```json
{
  "status": "00",
  "message": "成功",
  "data": {},
  "traceId": "c2f1a8e4-9b30-4f7e-9c12-6e8b9a1d2e3f"
}
```
- `status`（`String`，必填）：集中於共用 Enum（如 `ApiStatus`）定義，**嚴禁在 Controller 或 Service 硬寫魔法字串**。
  - `"00"`：成功
  - `"01"`：業務規則拒絕或輸入驗證失敗（搭配明確中文 `message`，欄位驗證錯誤可視需要將明細放於 `data`）
  - `"41"`：未認證（對應 `HTTP 401`）
  - `"43"`：無權限／CSRF 驗證失敗（對應 `HTTP 403`）
  - `"44"`：查無此端點或資源不存在（對應 `HTTP 404`）
  - `"99"`：系統未預期錯誤（對應 `HTTP 500`，嚴禁外洩 Stack Trace）
- `message`（`String`，必填）：對使用者友善的簡短說明。
- `data`（`T | null`）：實際回傳 DTO（無資料時為 `null`）。
- `traceId`（`String`，必填）：每次請求由 `TraceIdFilter` 產生（或沿用合法傳入的 `X-Trace-Id`），同步寫入 Logback MDC 與回應 Header `X-Trace-Id` 及 JSON `traceId`，方便前後端與後端日誌對照排錯。

### 2. HTTP 狀態碼分層紅線
| 場景 | HTTP Status | JSON `status` | 處理位置 |
| :--- | :---: | :---: | :--- |
| 請求成功（含查詢、建立、更新、刪除） | `200 OK` | `"00"` | Controller 回傳 `ApiResponse.ok(...)` |
| 業務規則拒絕（如餘額不足、狀態不符）、`@Valid` 參數檢核失敗 | `200 OK` | `"01"` | `@RestControllerAdvice` 統一攔截 `BusinessException` / `MethodArgumentNotValidException` |
| 未登入、Session 過期、登入帳密錯誤 | `401 Unauthorized` | `"41"` | `AuthenticationEntryPoint` / Auth 例外處理 |
| 已登入但角色權限不足、跨人 IDOR、CSRF 驗證失敗 | `403 Forbidden` | `"43"` | `AccessDeniedHandler` / `@RestControllerAdvice` |
| 查無 API 路徑或指定資源不存在 | `404 Not Found` | `"44"` | `@RestControllerAdvice` |
| 系統未預期例外（DB 斷線、NPE 等） | `500 Internal Server Error` | `"99"` | `@RestControllerAdvice`（僅記 Log + `traceId`，對外回固定訊息） |

## 四、影響與約束（Consequences & Guardrails）
- **單一封裝工具**：所有 Controller 一律回傳 `ApiResponse<T>`，所有錯誤統一由 `GlobalExceptionHandler` 與 Spring Security Handler 輸出；建立後須登記至 `docs/project/ARCHITECTURE.md` 共用工具索引。
- **防假綠燈鐵律**：所有後端整合測試（MockMvc / WebTestClient）與前端測試**嚴禁只斷言 HTTP `200`**，必須**同時斷言 HTTP Status 與 JSON `$.status`**（例如 `$.status == "00"` 或預期 `"01"`）。
- **日誌與錯誤脫敏**：`HTTP 500`（`status="99"`）對外回應禁止包含 Java 類別名、SQL 語句或 Stack Trace，僅回傳通用訊息與 `traceId`。
