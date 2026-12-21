package com.staffhub.auth.dto;

/**
 * 尚未綁定登入帳號的員工下拉選項 DTO（供開通帳號頁面選擇綁定員工，不含敏感個資）。
 *
 * @param id             員工主鍵 ID
 * @param employeeNo     員工編號
 * @param fullName       員工姓名
 * @param departmentName 所屬部門名稱
 */
public record AvailableEmployeeOptionResponse(Long id, String employeeNo, String fullName, String departmentName) {
}
