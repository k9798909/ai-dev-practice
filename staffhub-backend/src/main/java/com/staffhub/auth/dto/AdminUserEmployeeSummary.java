package com.staffhub.auth.dto;

/**
 * 系統帳號關聯員工摘要 DTO（僅含識別與部門顯示欄位，不含敏感個資）。
 *
 * @param id             員工主鍵 ID
 * @param employeeNo     員工編號
 * @param fullName       員工姓名
 * @param departmentName 所屬部門名稱
 */
public record AdminUserEmployeeSummary(Long id, String employeeNo, String fullName, String departmentName) {
}
