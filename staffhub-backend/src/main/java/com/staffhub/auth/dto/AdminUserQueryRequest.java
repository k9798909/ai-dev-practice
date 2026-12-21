package com.staffhub.auth.dto;

import com.staffhub.auth.enums.UserStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 系統管理帳號分頁查詢條件物件（供 {@code GET /api/admin/users} Query String 綁定使用）。
 *
 * <p>統一收斂關鍵字、狀態、角色篩選與分頁預設值，避免 Controller 與 Service 簽名出現冗長參數列。
 *
 * @param keyword  關鍵字（比對登入帳號、員工編號或員工姓名，選填）
 * @param status   帳號狀態篩選（選填）
 * @param roleCode 角色代碼篩選（選填）
 * @param page     頁碼（自 1 起算，預設 1）
 * @param size     每頁筆數（1～100，預設 20）
 */
public record AdminUserQueryRequest(
        String keyword,
        UserStatus status,
        String roleCode,
        @Min(value = 1, message = "頁碼須大於或等於 1") Integer page,
        @Min(value = 1, message = "每頁筆數須介於 1 到 100") @Max(value = 100, message = "每頁筆數須介於 1 到 100")
                Integer size) {

    /**
     * 套用分頁預設值並正規化空白篩選條件。
     */
    public AdminUserQueryRequest {
        keyword = (keyword == null || keyword.isBlank()) ? null : keyword.trim();
        roleCode = (roleCode == null || roleCode.isBlank()) ? null : roleCode.trim();
        page = (page == null) ? 1 : page;
        size = (size == null) ? 20 : size;
    }
}
