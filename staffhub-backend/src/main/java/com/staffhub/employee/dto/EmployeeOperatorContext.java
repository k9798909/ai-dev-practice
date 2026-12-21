package com.staffhub.employee.dto;

/**
 * 員工模組操作者身分與資料範圍權限上下文（一律由後端 Controller 自安全上下文萃取）。
 *
 * @param userId              操作者帳號主鍵 ID
 * @param canReadAllEmployees 是否具備 {@code employee:read}（可查詢全公司）
 * @param canViewDept         是否具備 {@code employee:dept}（可查詢管轄子樹）
 */
public record EmployeeOperatorContext(Long userId, boolean canReadAllEmployees, boolean canViewDept) {
}
