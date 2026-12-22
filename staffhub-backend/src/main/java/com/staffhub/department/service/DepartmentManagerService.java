package com.staffhub.department.service;

import com.staffhub.audit.annotation.AuditField;
import com.staffhub.audit.dto.AuditLogCommand;
import com.staffhub.audit.enums.AuditAction;
import com.staffhub.audit.enums.AuditModule;
import com.staffhub.audit.service.AuditLogService;
import com.staffhub.common.exception.BusinessException;
import com.staffhub.common.exception.ResourceNotFoundException;
import com.staffhub.department.dto.AssignDepartmentManagerRequest;
import com.staffhub.department.dto.DepartmentManagerResponse;
import com.staffhub.department.entity.Department;
import com.staffhub.department.entity.DepartmentManager;
import com.staffhub.department.enums.DepartmentStatus;
import com.staffhub.department.mapper.DepartmentManagerMapper;
import com.staffhub.department.mapper.DepartmentMapper;
import com.staffhub.employee.entity.Employee;
import com.staffhub.employee.enums.EmploymentStatus;
import com.staffhub.employee.mapper.EmployeeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 組織單位多主管指派業務服務，負責主管清單查詢、正／副主管指派防呆與解除指派。
 */
@Service
@RequiredArgsConstructor
public class DepartmentManagerService {

    private final DepartmentMapper departmentMapper;
    private final DepartmentManagerMapper departmentManagerMapper;
    private final EmployeeMapper employeeMapper;
    private final AuditLogService auditLogService;

    /**
     * 查詢指定組織單位的主管清單。
     *
     * <p>無 {@code department:manage} 權限者查詢已停用單位時一律拋出 {@link ResourceNotFoundException}
     * （{@code status = "01"}），與 {@link DepartmentService#getDepartmentById} 行為一致。
     *
     * @param departmentId         組織單位主鍵 ID
     * @param canManageDepartments 目前登入者是否具備 {@code department:manage} 權限
     * @return 主管清單 DTO
     */
    @Transactional(readOnly = true)
    public List<DepartmentManagerResponse> listManagers(Long departmentId, boolean canManageDepartments) {
        Department department = departmentMapper
                .findById(departmentId)
                .orElseThrow(() -> new ResourceNotFoundException("查無此組織單位"));
        if (!canManageDepartments && department.getStatus() != DepartmentStatus.ACTIVE) {
            throw new ResourceNotFoundException("查無此組織單位");
        }
        return departmentManagerMapper.findManagersByDepartmentId(departmentId);
    }

    /**
     * 為指定運作中之組織單位指派正／副主管。
     *
     * @param departmentId   組織單位主鍵 ID
     * @param request        指派請求 DTO
     * @param operatorUserId 操作者帳號 ID
     * @return 建立完成之主管指派紀錄 DTO
     */
    @Transactional
    public DepartmentManagerResponse assignManager(
            Long departmentId, AssignDepartmentManagerRequest request, Long operatorUserId) {
        Department department = departmentMapper
                .findById(departmentId)
                .orElseThrow(() -> new ResourceNotFoundException("查無此組織單位"));
        if (department.getStatus() != DepartmentStatus.ACTIVE) {
            throw new BusinessException("已停用的組織單位不可指派主管");
        }

        Employee employee = employeeMapper
                .findById(request.employeeId())
                .orElseThrow(() -> new BusinessException("指派的員工不存在"));
        if (employee.getEmploymentStatus() == EmploymentStatus.RESIGNED) {
            throw new BusinessException("已離職員工不可指派為單位主管");
        }

        if (departmentManagerMapper
                .findByDepartmentIdAndEmployeeId(departmentId, request.employeeId())
                .isPresent()) {
            throw new BusinessException("該員工已是此單位的主管");
        }

        DepartmentManager toInsert = DepartmentManager.builder()
                .departmentId(departmentId)
                .employeeId(request.employeeId())
                .managerType(request.managerType())
                .createdBy(operatorUserId)
                .updatedBy(operatorUserId)
                .build();
        try {
            departmentManagerMapper.insert(toInsert);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("該員工已是此單位的主管");
        }

        DepartmentManagerResponse assigned = departmentManagerMapper.findManagersByDepartmentId(departmentId).stream()
                .filter(m -> m.employeeId().equals(request.employeeId()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("指派主管後無法讀回資料"));
        auditLogService.record(AuditLogCommand.builder()
                .module(AuditModule.DEPARTMENT)
                .action(AuditAction.ASSIGN_MANAGER)
                .targetType("DEPARTMENT_MANAGER")
                .targetId(departmentId + ":" + request.employeeId())
                .targetLabel(department.getName() + " / " + employee.getFullName())
                .afterData(assigned)
                .actorUserId(operatorUserId)
                .build());
        return assigned;
    }

    /**
     * 解除指定組織單位的單一主管指派紀錄。
     *
     * @param departmentId 組織單位主鍵 ID
     * @param employeeId   目標員工主鍵 ID
     */
    @Transactional
    public void removeManager(Long departmentId, Long employeeId) {
        Department department = departmentMapper
                .findById(departmentId)
                .orElseThrow(() -> new ResourceNotFoundException("查無此組織單位"));
        int deleted = departmentManagerMapper.deleteByDepartmentIdAndEmployeeId(departmentId, employeeId);
        if (deleted == 0) {
            throw new ResourceNotFoundException("該員工並非此單位的主管");
        }
        auditLogService.record(AuditLogCommand.builder()
                .module(AuditModule.DEPARTMENT)
                .action(AuditAction.REMOVE_MANAGER)
                .targetType("DEPARTMENT_MANAGER")
                .targetId(departmentId + ":" + employeeId)
                .targetLabel(department.getName() + " / employeeId=" + employeeId)
                .beforeData(new RemoveManagerAuditSnapshot(departmentId, employeeId))
                .build());
    }

    private record RemoveManagerAuditSnapshot(
            @AuditField("組織單位 ID") Long departmentId,
            @AuditField("員工 ID") Long employeeId) {
    }
}
