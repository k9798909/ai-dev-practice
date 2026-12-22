package com.staffhub.employee.dto;

import com.staffhub.employee.enums.EmploymentStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.apache.commons.lang3.StringUtils;

/**
 * 員工分頁查詢條件物件（供 {@code GET /api/employees} Query String 綁定使用）。
 *
 * <p>統一收斂搜尋條件、分頁參數預設值與輸入檢核，避免 Controller / Service 簽名出現過長參數列。
 *
 * @param keyword               關鍵字（比對員工編號、姓名、信箱或職稱）
 * @param departmentId          所屬部門篩選 ID（選填）
 * @param includeSubDepartments 是否包含子孫部門（預設 {@code true}）
 * @param employmentStatus      在職狀態篩選（選填）
 * @param page                  頁碼（自 1 起算，預設 1）
 * @param size                  每頁筆數（1～100，預設 20）
 */
public record EmployeeQueryRequest(
        String keyword,
        Long departmentId,
        Boolean includeSubDepartments,
        EmploymentStatus employmentStatus,
        @Min(value = 1, message = "頁碼須大於或等於 1") Integer page,
        @Min(value = 1, message = "每頁筆數須介於 1 到 100") @Max(value = 100, message = "每頁筆數須介於 1 到 100")
                Integer size) {

    /**
     * 套用查詢預設值並正規化關鍵字。
     */
    public EmployeeQueryRequest {
        keyword = StringUtils.trimToNull(keyword);
        includeSubDepartments = (includeSubDepartments == null) ? Boolean.TRUE : includeSubDepartments;
        page = (page == null) ? 1 : page;
        size = (size == null) ? 20 : size;
    }
}
