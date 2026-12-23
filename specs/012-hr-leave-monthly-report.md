# Spec-012：HR 請假月報查詢與 CSV 匯出

- **狀態**：已驗收並完成實作（待 PR 合併 `master`）
- **對應分支**：`feat/012-hr-leave-monthly-report`
- **風險分級**：**Tier 1（日常標準）**（純唯讀聚合查詢 + CSV 匯出，複用既有 `leave:read` 權限與 `AuditLogService`）
- **相關 ADR**：[ADR-002](../docs/project/adr/002-authentication-session-jdbc.md)、[ADR-003](../docs/project/adr/003-api-response-format.md)、[ADR-004](../docs/project/adr/004-db-schema-and-migration.md)、[ADR-005](../docs/project/adr/005-frontend-ui-and-error-handling.md)

---

## 一、功能目標與使用者故事

- **人資（`HR_STAFF` / `HR_MANAGER`）**：
  - 身為人資，我想要選擇月份（`YYYY-MM`）即時查看全公司（或指定部門／關鍵字）「誰有請假／誰沒請假」、各假別與已核准總天數、待審核天數彙總。
  - 身為人資，我想要將符合當前篩選條件的全量月報匯出為 **UTF-8 BOM CSV**（可用 Excel 直接開啟不亂碼），並具備 CSV Formula Injection 防護。
  - 身為人資，我想要從月報點擊某位員工跳轉至 `/hr/leaves` 檢視該員當月請假明細，並順手補上 `HrLeavesView.vue` 的部門下拉篩選。

---

## 二、明確不做的範圍（Non-Goals）

- 不做月底排程月結快照資料表（採即時聚合查詢）。
- 不做國定假日行事曆排除演算法（沿用 `LeaveDurationCalculator` 排除週六與週日）。
- 不做薪資扣薪計算與特休額度結算。
- 不做 Excel `.xlsx` 格式匯出（先提供 UTF-8 BOM CSV）。

---

## 三、權限與稽核

- 沿用既有 **`leave:read`** 權限碼（`HR_STAFF`、`HR_MANAGER` 可存取；其他角色 `403`；未登入 `401`）。
- 新增 `AuditAction.EXPORT("匯出")`，每次呼叫 CSV 匯出端點時透過 `AuditLogService.record(AuditLogCommand)` 寫入 `audit_logs`（`module = LEAVE`, `action = EXPORT`, `targetType = LEAVE_MONTHLY_REPORT`, `targetLabel = YYYY-MM`, `afterData = 查詢條件快照`）。

| 動作 / 端點 | 未登入 | `EMPLOYEE` | `MANAGER` | `HR_STAFF` | `HR_MANAGER` | `IT_ADMIN` |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| `GET /api/hr/leaves/monthly-report` | ❌ (401) | ❌ (403) | ❌ (403) | ✅ | ✅ | ❌ (403) |
| `GET /api/hr/leaves/monthly-report/export` | ❌ (401) | ❌ (403) | ❌ (403) | ✅ | ✅ | ❌ (403) |

---

## 四、已拍板業務規則（Gate 1 全部採方案 A）

1. **假單狀態口徑**：
   - 主統計（已核准總天數、各假別明細天數、「有請假 / 沒請假」分類）僅納入 **`APPROVED`** 狀態假單。
   - 另外提供 **`PENDING`** 待審中天數／筆數欄位，提醒人資月底尚有未簽核假單。
   - `REJECTED` / `CANCELLED` 不計入。
2. **員工統計口徑**：
   - 納入所有非離職員工（`employment_status != 'RESIGNED'`），以及**在當月已離職但當月區間內有有效請假紀錄（`APPROVED` / `PENDING`）**之員工（避免歷史出勤資料遺漏）。
3. **部門歸屬口徑**：
   - 顯示與部門篩選以員工目前所屬部門（`employees.department_id`）為主。
   - 支援選取任一組織節點並展開其子部門集合（複用 `DepartmentTreeResolver`）。
4. **跨月假單拆算**：
   - 於 `LeaveDurationCalculator` 新增 `calculateOverlapDays(startDate, startPeriod, endDate, endPeriod, rangeStart, rangeEnd)`。
   - 將假單區間裁切至 `[monthStart, monthEnd]` 後，以 `0.5` 天粒度排除週末計算當月實際工作日天數。
5. **CSV 匯出安全**：
   - Content-Type：`text/csv; charset=UTF-8`，檔名：`leave-monthly-report-YYYY-MM.csv`。
   - 開頭寫入 UTF-8 BOM（`\uFEFF`）。
   - 欄位值若以 `=`、`+`、`-`、`@`、`\t`、`\r` 開頭，前置 `'` 防止試算表公式注入，並依 RFC 4180 雙引號轉義。

---

## 五、資料表／Migration 與前後端規劃

- **Migration `V14__add_hr_leave_monthly_report_menu.sql`**：於 `sys_menus` 的 `leave-group` 下新增「請假月報」（`code = 'hr-leave-monthly-report'`, `path = '/hr/leaves/monthly-report'`, `icon_key = 'List'`, `required_any_permissions = 'leave:read'`, `sort_order = 40`）。
- **後端**：
  - `AuditAction.EXPORT("匯出")`
  - `LeaveDurationCalculator.calculateOverlapDays(...)`
  - `LeaveRequestMapper` 新增 `findOverlappingForReport(startDate, endDate)` 與 `EmployeeMapper` 新增 `findAllForLeaveReport(departmentIds, keyword, extraEmployeeIds)`
  - `LeaveMonthlyReportService`（聚合 KPI 摘要、分頁列表、CSV 產生與公式注入防護、稽核紀錄）
  - `HrLeaveController` 新增 `GET /api/hr/leaves/monthly-report` 與 `GET /api/hr/leaves/monthly-report/export`
- **前端**：
  - `src/api/leaves.ts` 新增月報型別與 API（含 `exportMonthlyReportCsv` blob 下載）
  - 新增 `src/views/leaves/HrLeaveMonthlyReportView.vue`（月份／部門／關鍵字／出勤分類篩選、KPI 摘要卡、各假別動態欄位、CSV 匯出按鈕、點擊檢視該員當月假單明細）
  - `src/views/leaves/HrLeavesView.vue` 順手補上部門下拉篩選
  - `src/router/index.ts` 新增 `/hr/leaves/monthly-report` 路由
