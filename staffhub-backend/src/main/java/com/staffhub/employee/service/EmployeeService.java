package com.staffhub.employee.service;

import com.staffhub.audit.enums.AuditAction;
import com.staffhub.audit.enums.AuditModule;
import com.staffhub.audit.service.AuditLogService;
import com.staffhub.auth.mapper.UserMapper;
import com.staffhub.common.dto.PageResponse;
import com.staffhub.common.exception.BusinessException;
import com.staffhub.common.exception.ResourceNotFoundException;
import com.staffhub.department.entity.Department;
import com.staffhub.department.enums.DepartmentStatus;
import com.staffhub.department.mapper.DepartmentManagerMapper;
import com.staffhub.department.mapper.DepartmentMapper;
import com.staffhub.department.service.DepartmentTreeResolver;
import com.staffhub.employee.dto.AvailableUserOptionResponse;
import com.staffhub.employee.dto.CreateEmployeeRequest;
import com.staffhub.employee.dto.EmployeeListItemResponse;
import com.staffhub.employee.dto.EmployeeOperatorContext;
import com.staffhub.employee.dto.EmployeeQueryRequest;
import com.staffhub.employee.dto.EmployeeResponse;
import com.staffhub.employee.dto.ManagedDepartmentSummary;
import com.staffhub.employee.dto.UpdateEmployeeRequest;
import com.staffhub.employee.dto.UpdateEmployeeStatusRequest;
import com.staffhub.employee.entity.Employee;
import com.staffhub.employee.enums.EmploymentStatus;
import com.staffhub.employee.mapper.EmployeeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 員工主檔核心業務服務，負責階層 Data Scope 防越權查詢、員工 CRUD、在職狀態機、
 * 離職自動解除主管指派以及樂觀鎖併發控制。
 */
@Service
@RequiredArgsConstructor
public class EmployeeService {

    private static final int MAX_PAGE_SIZE = 100;

    private final EmployeeMapper employeeMapper;
    private final DepartmentMapper departmentMapper;
    private final DepartmentManagerMapper departmentManagerMapper;
    private final UserMapper userMapper;
    private final AuditLogService auditLogService;
    private final DepartmentTreeResolver treeResolver = new DepartmentTreeResolver();

    /**
     * 依目前登入者帳號 ID 查詢本人完整員工資料（含管轄組織單位摘要）。
     *
     * @param operatorUserId 目前登入者帳號 ID（取自後端安全上下文）
     * @return 本人員工詳情 DTO
     */
    @Transactional(readOnly = true)
    public EmployeeResponse getCurrentEmployee(Long operatorUserId) {
        if (operatorUserId == null) {
            throw new ResourceNotFoundException("尚未綁定員工主檔");
        }
        Employee self = employeeMapper
                .findByUserId(operatorUserId)
                .orElseThrow(() -> new ResourceNotFoundException("目前帳號尚未綁定員工主檔"));
        return buildEmployeeResponse(self.getId());
    }

    /**
     * 依條件與階層資料範圍（Data Scope）分頁查詢員工清單。
     *
     * <p>具 {@code employee:read} 權限者可查全公司；否則具 {@code employee:dept} 權限者
     * 僅限查詢本人與其擔任主管之所有部門及子孫部門（與前端指定之部門篩選條件取交集，避免越權）。
     *
     * @param query    查詢與分頁條件物件
     * @param operator 操作者身分與權限上下文
     * @return 分頁員工清單 DTO
     */
    @Transactional(readOnly = true)
    public PageResponse<EmployeeListItemResponse> listEmployees(
            EmployeeQueryRequest query, EmployeeOperatorContext operator) {
        int safePage = Math.max(query.page(), 1);
        int safeSize = Math.min(Math.max(query.size(), 1), MAX_PAGE_SIZE);
        int offset = (safePage - 1) * safeSize;
        String normalizedKeyword = query.keyword();
        Long departmentId = query.departmentId();
        boolean includeSubDepartments = Boolean.TRUE.equals(query.includeSubDepartments());
        EmploymentStatus employmentStatus = query.employmentStatus();

        if (!operator.canReadAllEmployees() && !operator.canViewDept()) {
            throw new AccessDeniedException("無權限查詢員工清單");
        }

        List<Department> allDepartments = (departmentId != null || !operator.canReadAllEmployees())
                ? departmentMapper.findAll()
                : List.of();
        Set<Long> requestedDeptIds = resolveRequestedDepartmentIds(allDepartments, departmentId, includeSubDepartments);

        if (operator.canReadAllEmployees()) {
            long total = employeeMapper.countByFilter(
                    normalizedKeyword, requestedDeptIds, null, false, employmentStatus);
            if (total == 0) {
                return PageResponse.empty(safePage, safeSize);
            }
            List<EmployeeListItemResponse> items = employeeMapper.findPage(
                    normalizedKeyword, requestedDeptIds, null, false, employmentStatus, safeSize, offset);
            return PageResponse.of(items, safePage, safeSize, total);
        }

        // 主管階層 Data Scope 計算：強制僅限「本人 ＋ 管轄部門及其所有子孫部門」
        Optional<Employee> selfOpt = operator.userId() == null
                ? Optional.empty()
                : employeeMapper.findByUserId(operator.userId());
        if (selfOpt.isEmpty()) {
            return PageResponse.empty(safePage, safeSize);
        }
        Employee self = selfOpt.get();
        List<Long> managedRootIds = departmentManagerMapper.findManagedDepartmentIdsByEmployeeId(self.getId());
        Set<Long> scopeDeptIds = treeResolver.collectSelfAndDescendantIds(allDepartments, managedRootIds);

        Set<Long> effectiveDeptIds;
        Long effectiveSelfId;
        if (requestedDeptIds != null) {
            effectiveDeptIds = new HashSet<>(scopeDeptIds);
            effectiveDeptIds.retainAll(requestedDeptIds);
            boolean selfMatchesRequestedDept = requestedDeptIds.contains(self.getDepartmentId());
            effectiveSelfId = selfMatchesRequestedDept ? self.getId() : null;
            if (effectiveDeptIds.isEmpty() && effectiveSelfId == null) {
                return PageResponse.empty(safePage, safeSize);
            }
        } else {
            effectiveDeptIds = scopeDeptIds;
            effectiveSelfId = self.getId();
        }

        long total = employeeMapper.countByFilter(
                normalizedKeyword, effectiveDeptIds, effectiveSelfId, true, employmentStatus);
        if (total == 0) {
            return PageResponse.empty(safePage, safeSize);
        }
        List<EmployeeListItemResponse> items = employeeMapper.findPage(
                normalizedKeyword, effectiveDeptIds, effectiveSelfId, true, employmentStatus, safeSize, offset);
        return PageResponse.of(items, safePage, safeSize, total);
    }

    /**
     * 查詢單一員工完整詳情，並強制驗證資料範圍以防範 IDOR。
     *
     * @param id       目標員工主鍵 ID
     * @param operator 操作者身分與權限上下文
     * @return 員工詳情 DTO
     */
    @Transactional(readOnly = true)
    public EmployeeResponse getEmployeeById(Long id, EmployeeOperatorContext operator) {
        EmployeeListItemResponse detail = employeeMapper
                .findDetailById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此員工資料"));

        if (!operator.canReadAllEmployees()) {
            boolean allowed = false;
            if (operator.userId() != null) {
                Optional<Employee> selfOpt = employeeMapper.findByUserId(operator.userId());
                if (selfOpt.isPresent()) {
                    Employee self = selfOpt.get();
                    if (self.getId().equals(id)) {
                        allowed = true;
                    } else if (operator.canViewDept()) {
                        List<Long> managedRootIds =
                                departmentManagerMapper.findManagedDepartmentIdsByEmployeeId(self.getId());
                        if (!managedRootIds.isEmpty()) {
                            Set<Long> scopeDeptIds = treeResolver.collectSelfAndDescendantIds(
                                    departmentMapper.findAll(), managedRootIds);
                            allowed = scopeDeptIds.contains(detail.departmentId());
                        }
                    }
                }
            }
            if (!allowed) {
                throw new AccessDeniedException("無權限檢視該員工資料");
            }
        }

        List<ManagedDepartmentSummary> managedDepartments =
                departmentManagerMapper.findManagedDepartmentsByEmployeeId(id);
        return toEmployeeResponse(detail, managedDepartments);
    }

    /**
     * 查詢尚未綁定任何員工主檔的登入帳號清單（僅回傳安全欄位）。
     *
     * @return 未綁定帳號下拉選項清單
     */
    @Transactional(readOnly = true)
    public List<AvailableUserOptionResponse> listAvailableUsers() {
        return employeeMapper.findAvailableUsers();
    }

    /**
     * 新增員工主檔，驗證編號／信箱唯一性、所屬部門為 {@code ACTIVE} 與選填 {@code userId} 合法且未重複綁定。
     *
     * @param request        新增請求 DTO
     * @param operatorUserId 操作者帳號 ID
     * @return 新建完成之員工詳情 DTO
     */
    @Transactional
    public EmployeeResponse createEmployee(CreateEmployeeRequest request, Long operatorUserId) {
        validateUniqueEmployeeNo(request.employeeNo(), null);
        validateUniqueEmail(request.email(), null);
        validateActiveDepartment(request.departmentId());
        validateUserBinding(request.userId(), null);

        Employee toInsert = Employee.builder()
                .employeeNo(request.employeeNo())
                .userId(request.userId())
                .departmentId(request.departmentId())
                .fullName(request.fullName())
                .email(request.email())
                .phone(request.phone())
                .jobTitle(request.jobTitle())
                .employmentStatus(EmploymentStatus.ACTIVE)
                .hireDate(request.hireDate())
                .resignDate(null)
                .createdBy(operatorUserId)
                .updatedBy(operatorUserId)
                .build();
        try {
            employeeMapper.insert(toInsert);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("員工編號、電子信箱或綁定帳號已被使用");
        }
        EmployeeResponse created = buildEmployeeResponse(toInsert.getId());
        auditLogService.record(
                AuditModule.EMPLOYEE,
                AuditAction.CREATE,
                "EMPLOYEE",
                created.id(),
                created.fullName(),
                null,
                snapshotEmployee(created),
                operatorUserId);
        return created;
    }

    /**
     * 編輯員工主檔資料，強制檢查唯一性、部門狀態、帳號綁定與樂觀鎖版本號。
     *
     * @param id             員工主鍵 ID
     * @param request        編輯請求 DTO
     * @param operatorUserId 操作者帳號 ID
     * @return 更新完成之員工詳情 DTO
     */
    @Transactional
    public EmployeeResponse updateEmployee(Long id, UpdateEmployeeRequest request, Long operatorUserId) {
        Employee existing = employeeMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此員工資料"));

        validateUniqueEmployeeNo(request.employeeNo(), id);
        validateUniqueEmail(request.email(), id);
        validateActiveDepartment(request.departmentId());
        validateUserBinding(request.userId(), id);

        if (existing.getResignDate() != null && existing.getResignDate().isBefore(request.hireDate())) {
            throw new BusinessException("到職日期不可晚於既有離職日期");
        }

        Employee toUpdate = Employee.builder()
                .id(id)
                .employeeNo(request.employeeNo())
                .userId(request.userId())
                .departmentId(request.departmentId())
                .fullName(request.fullName())
                .email(request.email())
                .phone(request.phone())
                .jobTitle(request.jobTitle())
                .hireDate(request.hireDate())
                .version(request.version())
                .updatedBy(operatorUserId)
                .build();
        int updatedRows;
        try {
            updatedRows = employeeMapper.updateWithOptimisticLock(toUpdate);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("員工編號、電子信箱或綁定帳號已被使用");
        }
        if (updatedRows == 0) {
            throw new BusinessException("資料已被其他人修改，請重新整理後再試");
        }
        EmployeeResponse updated = buildEmployeeResponse(id);
        auditLogService.record(
                AuditModule.EMPLOYEE,
                AuditAction.UPDATE,
                "EMPLOYEE",
                updated.id(),
                updated.fullName(),
                snapshotEmployeeEntity(existing),
                snapshotEmployee(updated),
                operatorUserId);
        return updated;
    }

    /**
     * 變更員工在職狀態（{@code ACTIVE / ON_LEAVE / RESIGNED}），遵循狀態機規則與樂觀鎖控制；
     * 若變更為 {@code RESIGNED}，於同一交易內自動清除其所有部門主管指派紀錄。
     *
     * @param id             員工主鍵 ID
     * @param request        狀態變更請求 DTO
     * @param operatorUserId 操作者帳號 ID
     * @return 更新後員工詳情 DTO
     */
    @Transactional
    public EmployeeResponse updateEmployeeStatus(
            Long id, UpdateEmployeeStatusRequest request, Long operatorUserId) {
        Employee existing = employeeMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此員工資料"));

        EmploymentStatus targetStatus = request.employmentStatus();
        if (existing.getEmploymentStatus() == targetStatus) {
            throw new BusinessException("該員工目前已處於該狀態");
        }

        LocalDate targetResignDate;
        switch (targetStatus) {
            case RESIGNED -> {
                if (request.resignDate() == null) {
                    throw new BusinessException("變更為離職狀態時，請填寫離職日期");
                }
                if (request.resignDate().isBefore(existing.getHireDate())) {
                    throw new BusinessException("離職日期不可早於到職日期");
                }
                targetResignDate = request.resignDate();
            }
            case ON_LEAVE -> {
                if (request.resignDate() != null) {
                    throw new BusinessException("留職停薪狀態不可填寫離職日期");
                }
                targetResignDate = null;
            }
            case ACTIVE -> {
                if (existing.getEmploymentStatus() == EmploymentStatus.ON_LEAVE && request.resignDate() != null) {
                    throw new BusinessException("復職狀態不可填寫離職日期");
                }
                targetResignDate = null;
            }
            default -> throw new BusinessException("不支援的目標在職狀態");
        }

        Employee statusUpdate = Employee.builder()
                .id(id)
                .employmentStatus(targetStatus)
                .resignDate(targetResignDate)
                .version(request.version())
                .updatedBy(operatorUserId)
                .build();
        int updatedRows = employeeMapper.updateStatusWithOptimisticLock(statusUpdate);
        if (updatedRows == 0) {
            throw new BusinessException("資料已被其他人修改，請重新整理後再試");
        }

        // 同交易內自動解除離職員工的主管指派，避免殘留幽靈主管與越權資料範圍
        if (targetStatus == EmploymentStatus.RESIGNED) {
            departmentManagerMapper.deleteByEmployeeId(id);
        }

        EmployeeResponse updated = buildEmployeeResponse(id);
        auditLogService.record(
                AuditModule.EMPLOYEE,
                AuditAction.STATUS_CHANGE,
                "EMPLOYEE",
                updated.id(),
                updated.fullName(),
                snapshotEmployeeEntity(existing),
                snapshotEmployee(updated),
                operatorUserId);
        return updated;
    }

    private Set<Long> resolveRequestedDepartmentIds(
            List<Department> allDepartments, Long departmentId, boolean includeSubDepartments) {
        if (departmentId == null) {
            return null;
        }
        if (!includeSubDepartments) {
            return Set.of(departmentId);
        }
        return treeResolver.collectSelfAndDescendantIds(allDepartments, List.of(departmentId));
    }

    private void validateUniqueEmployeeNo(String employeeNo, Long excludeEmployeeId) {
        employeeMapper
                .findByEmployeeNo(employeeNo)
                .filter(other -> excludeEmployeeId == null || !other.getId().equals(excludeEmployeeId))
                .ifPresent(other -> {
                    throw new BusinessException("員工編號已存在：" + employeeNo);
                });
    }

    private void validateUniqueEmail(String email, Long excludeEmployeeId) {
        employeeMapper
                .findByEmail(email)
                .filter(other -> excludeEmployeeId == null || !other.getId().equals(excludeEmployeeId))
                .ifPresent(other -> {
                    throw new BusinessException("電子信箱已被其他員工使用：" + email);
                });
    }

    private void validateActiveDepartment(Long departmentId) {
        Department department = departmentMapper
                .findById(departmentId)
                .orElseThrow(() -> new BusinessException("所屬組織單位不存在"));
        if (department.getStatus() != DepartmentStatus.ACTIVE) {
            throw new BusinessException("所屬組織單位已停用，無法指派員工");
        }
    }

    private void validateUserBinding(Long userId, Long excludeEmployeeId) {
        if (userId == null) {
            return;
        }
        if (userMapper.findById(userId).isEmpty()) {
            throw new BusinessException("指定的登入帳號不存在");
        }
        employeeMapper
                .findByUserId(userId)
                .filter(other -> excludeEmployeeId == null || !other.getId().equals(excludeEmployeeId))
                .ifPresent(other -> {
                    throw new BusinessException("該登入帳號已被其他員工綁定");
                });
    }

    private EmployeeResponse buildEmployeeResponse(Long id) {
        EmployeeListItemResponse detail = employeeMapper
                .findDetailById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此員工資料"));
        List<ManagedDepartmentSummary> managedDepartments =
                departmentManagerMapper.findManagedDepartmentsByEmployeeId(id);
        return toEmployeeResponse(detail, managedDepartments);
    }

    private EmployeeResponse toEmployeeResponse(
            EmployeeListItemResponse detail, List<ManagedDepartmentSummary> managedDepartments) {
        return new EmployeeResponse(
                detail.id(),
                detail.employeeNo(),
                detail.userId(),
                detail.username(),
                detail.departmentId(),
                detail.departmentCode(),
                detail.departmentName(),
                detail.fullName(),
                detail.email(),
                detail.phone(),
                detail.jobTitle(),
                detail.employmentStatus(),
                detail.hireDate(),
                detail.resignDate(),
                detail.version(),
                null,
                detail.updatedAt(),
                managedDepartments == null ? List.of() : managedDepartments);
    }

    private static Map<String, Object> snapshotEmployeeEntity(Employee e) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("employeeNo", e.getEmployeeNo());
        map.put("userId", e.getUserId());
        map.put("departmentId", e.getDepartmentId());
        map.put("fullName", e.getFullName());
        map.put("email", e.getEmail());
        map.put("phone", e.getPhone());
        map.put("jobTitle", e.getJobTitle());
        map.put("employmentStatus", e.getEmploymentStatus() == null ? null : e.getEmploymentStatus().name());
        map.put("hireDate", e.getHireDate() == null ? null : e.getHireDate().toString());
        map.put("resignDate", e.getResignDate() == null ? null : e.getResignDate().toString());
        return map;
    }

    private static Map<String, Object> snapshotEmployee(EmployeeResponse r) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("employeeNo", r.employeeNo());
        map.put("userId", r.userId());
        map.put("departmentId", r.departmentId());
        map.put("fullName", r.fullName());
        map.put("email", r.email());
        map.put("phone", r.phone());
        map.put("jobTitle", r.jobTitle());
        map.put("employmentStatus", r.employmentStatus() == null ? null : r.employmentStatus().name());
        map.put("hireDate", r.hireDate() == null ? null : r.hireDate().toString());
        map.put("resignDate", r.resignDate() == null ? null : r.resignDate().toString());
        return map;
    }
}
