package com.staffhub.auth.converter;

import com.staffhub.auth.dto.AdminUserDetailResponse;
import com.staffhub.auth.dto.AdminUserEmployeeSummary;
import com.staffhub.auth.mapper.AdminUserRow;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

/**
 * 後台帳號管理領域物件轉換器（透過 {@code -Amapstruct.defaultComponentModel=spring} 自動註冊為 Spring Bean）。
 */
@Mapper
public interface AdminUserConverter {

    /**
     * 由查詢列資料與角色／權限清單組裝後台帳號詳情回應 DTO。
     *
     * @param row         帳號查詢列資料
     * @param roles       角色代碼清單
     * @param permissions 權限代碼清單
     * @return 後台帳號詳情回應 DTO
     */
    @Mapping(target = "roles", source = "roles")
    @Mapping(target = "permissions", source = "permissions")
    @Mapping(target = "employee", source = "row")
    @Mapping(
            target = "mustChangePassword",
            expression = "java(Boolean.TRUE.equals(row.mustChangePassword()))")
    @Mapping(
            target = "failedLoginCount",
            expression = "java(row.failedLoginCount() == null ? 0 : row.failedLoginCount())")
    AdminUserDetailResponse toDetailResponse(AdminUserRow row, List<String> roles, List<String> permissions);

    /**
     * 將帳號查詢列中的綁定員工欄位轉換為員工摘要 DTO；未綁定員工時回傳 {@code null}。
     *
     * @param row 帳號查詢列資料
     * @return 員工摘要 DTO 或 {@code null}
     */
    default AdminUserEmployeeSummary toEmployeeSummary(AdminUserRow row) {
        if (row == null || row.employeeId() == null) {
            return null;
        }
        return new AdminUserEmployeeSummary(
                row.employeeId(), row.employeeNo(), row.employeeFullName(), row.departmentName());
    }
}
