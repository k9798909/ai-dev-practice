package com.staffhub.department.dto;

import com.staffhub.department.entity.Department;
import com.staffhub.department.enums.DepartmentStatus;
import com.staffhub.department.enums.DepartmentUnitType;

import java.time.LocalDateTime;

/**
 * 單一組織單位詳情回應 DTO（用於查詢單筆、新增、編輯與啟停回傳）。
 *
 * @param id         組織單位主鍵 ID
 * @param code       組織代碼
 * @param name       組織名稱
 * @param unitType   組織層級
 * @param parentId   上層組織單位 ID（公司為 {@code null}）
 * @param parentName 上層組織單位名稱（公司或查無上層時為 {@code null}）
 * @param status     業務狀態
 * @param version    樂觀鎖版本號
 * @param createdAt  建立時間（台灣時間 {@code Asia/Taipei}）
 * @param updatedAt  最後更新時間（台灣時間 {@code Asia/Taipei}）
 */
public record DepartmentResponse(
        Long id,
        String code,
        String name,
        DepartmentUnitType unitType,
        Long parentId,
        String parentName,
        DepartmentStatus status,
        Long version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    /**
     * 由資料庫模型與上層名稱組裝對外詳情 DTO。
     *
     * @param department 組織單位實體
     * @param parentName 上層組織單位名稱（無上層時為 {@code null}）
     * @return 對外回應 DTO
     */
    public static DepartmentResponse from(Department department, String parentName) {
        return new DepartmentResponse(
                department.getId(),
                department.getCode(),
                department.getName(),
                department.getUnitType(),
                department.getParentId(),
                parentName,
                department.getStatus(),
                department.getVersion(),
                department.getCreatedAt(),
                department.getUpdatedAt());
    }
}
