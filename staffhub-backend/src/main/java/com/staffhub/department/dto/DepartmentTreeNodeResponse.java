package com.staffhub.department.dto;

import com.staffhub.department.entity.Department;
import com.staffhub.department.enums.DepartmentStatus;
import com.staffhub.department.enums.DepartmentUnitType;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 組織部門樹節點回應 DTO（對應 {@code GET /api/departments/tree}）。
 *
 * @param id        組織單位主鍵 ID
 * @param code      組織代碼
 * @param name      組織名稱
 * @param unitType  組織層級
 * @param parentId  上層組織單位 ID（公司為 {@code null}）
 * @param status    業務狀態
 * @param version   樂觀鎖版本號
 * @param createdAt 建立時間（台灣時間 {@code Asia/Taipei}）
 * @param updatedAt 最後更新時間（台灣時間 {@code Asia/Taipei}）
 * @param children  下層子單位清單（已依 {@code code ASC, id ASC} 穩定排序，無子節點時為空清單）
 */
public record DepartmentTreeNodeResponse(
        Long id,
        String code,
        String name,
        DepartmentUnitType unitType,
        Long parentId,
        DepartmentStatus status,
        Long version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<DepartmentTreeNodeResponse> children) {

    /**
     * 由資料庫模型與已排序之子節點清單建立不可變樹節點 DTO。
     *
     * @param department 組織單位實體
     * @param children   已組裝完成之子節點清單
     * @return 樹狀節點回應 DTO
     */
    public static DepartmentTreeNodeResponse from(Department department, List<DepartmentTreeNodeResponse> children) {
        return new DepartmentTreeNodeResponse(
                department.getId(),
                department.getCode(),
                department.getName(),
                department.getUnitType(),
                department.getParentId(),
                department.getStatus(),
                department.getVersion(),
                department.getCreatedAt(),
                department.getUpdatedAt(),
                children == null ? List.of() : List.copyOf(children));
    }
}
