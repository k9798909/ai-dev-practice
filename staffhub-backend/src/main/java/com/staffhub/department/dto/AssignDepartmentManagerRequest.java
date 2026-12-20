package com.staffhub.department.dto;

import com.staffhub.department.enums.ManagerType;
import jakarta.validation.constraints.NotNull;

/**
 * 指派組織單位主管請求 DTO。
 *
 * @param employeeId  目標員工主鍵 ID
 * @param managerType 主管性質（PRIMARY 正主管／DEPUTY 副主管）
 */
public record AssignDepartmentManagerRequest(
        @NotNull(message = "請選擇要指派的員工") Long employeeId,
        @NotNull(message = "請選擇主管性質") ManagerType managerType) {
}
