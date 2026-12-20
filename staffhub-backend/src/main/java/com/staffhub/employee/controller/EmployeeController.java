package com.staffhub.employee.controller;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.dto.PageResponse;
import com.staffhub.employee.dto.AvailableUserOptionResponse;
import com.staffhub.employee.dto.CreateEmployeeRequest;
import com.staffhub.employee.dto.EmployeeListItemResponse;
import com.staffhub.employee.dto.EmployeeResponse;
import com.staffhub.employee.dto.UpdateEmployeeRequest;
import com.staffhub.employee.dto.UpdateEmployeeStatusRequest;
import com.staffhub.employee.enums.EmploymentStatus;
import com.staffhub.employee.service.EmployeeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 員工主檔 REST 控制器（對應 Spec-004 與 ADR-003）。
 *
 * <p>所有權限檢查一律引用 {@link PermissionCodes} 常數，操作者身分強制取自後端 {@link Authentication}，
 * 防止前端偽造 {@code userId} 或 {@code employeeId} 越權查詢（IDOR）。
 */
@RestController
@RequestMapping("/api/employees")
@RequiredArgsConstructor
public class EmployeeController {

    private final EmployeeService employeeService;

    /**
     * 查詢目前登入者本人的員工資料與管轄單位清單。
     *
     * @param authentication 目前登入認證物件
     * @return 本人員工詳情 DTO
     */
    @GetMapping("/me")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).EMPLOYEE_SELF)")
    public ApiResponse<EmployeeResponse> getMe(Authentication authentication) {
        return ApiResponse.ok(employeeService.getCurrentEmployee(extractOperatorUserId(authentication)));
    }

    /**
     * 查詢尚未綁定員工主檔的登入帳號清單（供新增／編輯員工下拉選擇）。
     *
     * @return 未綁定帳號安全選項清單
     */
    @GetMapping("/available-users")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).EMPLOYEE_MANAGE)")
    public ApiResponse<List<AvailableUserOptionResponse>> listAvailableUsers() {
        return ApiResponse.ok(employeeService.listAvailableUsers());
    }

    /**
     * 分頁查詢員工清單（依登入者權限自動套用全公司或管轄子樹 Data Scope）。
     *
     * @param keyword               關鍵字篩選（選填）
     * @param departmentId          所屬部門篩選（選填）
     * @param includeSubDepartments 是否包含子孫部門（預設 {@code true}）
     * @param employmentStatus      在職狀態篩選（選填）
     * @param page                  頁碼（預設 1）
     * @param size                  每頁筆數（預設 20）
     * @param authentication        目前登入認證物件
     * @return 分頁員工清單 DTO
     */
    @GetMapping
    @PreAuthorize(
            "hasAnyAuthority(T(com.staffhub.auth.constant.PermissionCodes).EMPLOYEE_MANAGE,"
                    + " T(com.staffhub.auth.constant.PermissionCodes).EMPLOYEE_DEPT)")
    public ApiResponse<PageResponse<EmployeeListItemResponse>> list(
            @RequestParam(name = "keyword", required = false) String keyword,
            @RequestParam(name = "departmentId", required = false) Long departmentId,
            @RequestParam(name = "includeSubDepartments", defaultValue = "true") boolean includeSubDepartments,
            @RequestParam(name = "employmentStatus", required = false) EmploymentStatus employmentStatus,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            Authentication authentication) {
        PageResponse<EmployeeListItemResponse> result = employeeService.listEmployees(
                keyword,
                departmentId,
                includeSubDepartments,
                employmentStatus,
                page,
                size,
                extractOperatorUserId(authentication),
                hasAuthority(authentication, PermissionCodes.EMPLOYEE_MANAGE),
                hasAuthority(authentication, PermissionCodes.EMPLOYEE_DEPT));
        return ApiResponse.ok(result);
    }

    /**
     * 查詢單一員工詳情（後端強制驗證是否為本人、管轄子樹或具 {@code employee:manage}）。
     *
     * @param id             目標員工主鍵 ID
     * @param authentication 目前登入認證物件
     * @return 員工詳情 DTO
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).EMPLOYEE_SELF)")
    public ApiResponse<EmployeeResponse> getById(@PathVariable("id") Long id, Authentication authentication) {
        EmployeeResponse response = employeeService.getEmployeeById(
                id,
                extractOperatorUserId(authentication),
                hasAuthority(authentication, PermissionCodes.EMPLOYEE_MANAGE),
                hasAuthority(authentication, PermissionCodes.EMPLOYEE_DEPT));
        return ApiResponse.ok(response);
    }

    /**
     * 新增員工主檔。
     *
     * @param request        新增請求 DTO
     * @param authentication 目前登入認證物件
     * @return 新建完成之員工詳情 DTO
     */
    @PostMapping
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).EMPLOYEE_MANAGE)")
    public ApiResponse<EmployeeResponse> create(
            @Valid @RequestBody CreateEmployeeRequest request, Authentication authentication) {
        EmployeeResponse created = employeeService.createEmployee(request, extractOperatorUserId(authentication));
        return ApiResponse.ok("員工資料建立成功", created);
    }

    /**
     * 編輯員工主檔資料（須攜帶 {@code version} 樂觀鎖版本號）。
     *
     * @param id             員工主鍵 ID
     * @param request        編輯請求 DTO
     * @param authentication 目前登入認證物件
     * @return 更新完成之員工詳情 DTO
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).EMPLOYEE_MANAGE)")
    public ApiResponse<EmployeeResponse> update(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateEmployeeRequest request,
            Authentication authentication) {
        EmployeeResponse updated = employeeService.updateEmployee(id, request, extractOperatorUserId(authentication));
        return ApiResponse.ok("員工資料更新成功", updated);
    }

    /**
     * 變更員工在職狀態（須攜帶 {@code version} 樂觀鎖版本號；離職時自動解除主管指派）。
     *
     * @param id             員工主鍵 ID
     * @param request        狀態變更請求 DTO
     * @param authentication 目前登入認證物件
     * @return 更新完成之員工詳情 DTO
     */
    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority(T(com.staffhub.auth.constant.PermissionCodes).EMPLOYEE_MANAGE)")
    public ApiResponse<EmployeeResponse> updateStatus(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateEmployeeStatusRequest request,
            Authentication authentication) {
        EmployeeResponse updated =
                employeeService.updateEmployeeStatus(id, request, extractOperatorUserId(authentication));
        String message = switch (request.employmentStatus()) {
            case ACTIVE -> "員工已恢復在職狀態";
            case ON_LEAVE -> "員工已設為留職停薪";
            case RESIGNED -> "員工已辦理離職並解除主管指派";
        };
        return ApiResponse.ok(message, updated);
    }

    private boolean hasAuthority(Authentication authentication, String targetAuthority) {
        if (authentication == null || authentication.getAuthorities() == null) {
            return false;
        }
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if (targetAuthority.equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    private Long extractOperatorUserId(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof StaffHubUserPrincipal principal) {
            return principal.getUserId();
        }
        return null;
    }
}
