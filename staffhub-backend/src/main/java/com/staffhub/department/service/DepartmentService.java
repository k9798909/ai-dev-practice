package com.staffhub.department.service;

import com.staffhub.audit.enums.AuditAction;
import com.staffhub.audit.enums.AuditModule;
import com.staffhub.audit.service.AuditLogService;
import com.staffhub.common.exception.BusinessException;
import com.staffhub.common.exception.ResourceNotFoundException;
import com.staffhub.department.dto.CreateDepartmentRequest;
import com.staffhub.department.dto.DepartmentResponse;
import com.staffhub.department.dto.DepartmentTreeNodeResponse;
import com.staffhub.department.dto.UpdateDepartmentRequest;
import com.staffhub.department.dto.UpdateDepartmentStatusRequest;
import com.staffhub.department.entity.Department;
import com.staffhub.department.enums.DepartmentStatus;
import com.staffhub.department.enums.DepartmentUnitType;
import com.staffhub.department.mapper.DepartmentManagerMapper;
import com.staffhub.department.mapper.DepartmentMapper;
import com.staffhub.employee.mapper.EmployeeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 組織部門樹核心業務服務，負責查詢抽象邊界、交易管理、嚴格三層階層檢核、同層搬移防環、
 * 啟停狀態機與樂觀鎖防覆蓋控制。
 */
@Service
@RequiredArgsConstructor
public class DepartmentService {

    private final DepartmentMapper departmentMapper;
    private final DepartmentManagerMapper departmentManagerMapper;
    private final EmployeeMapper employeeMapper;
    private final AuditLogService auditLogService;
    private final DepartmentTreeResolver treeResolver = new DepartmentTreeResolver();

    /**
     * 查詢組織部門樹。
     *
     * <p>無 {@code department:manage} 權限者一律強制僅回傳 {@code ACTIVE} 節點，
     * 即使請求帶入 {@code includeInactive = true} 亦不揭露已停用單位。
     *
     * @param includeInactive      是否請求包含已停用單位
     * @param canManageDepartments 目前登入者是否具備 {@code department:manage} 權限
     * @return 已依 {@code code ASC, id ASC} 排序之組織樹頂層清單
     */
    @Transactional(readOnly = true)
    public List<DepartmentTreeNodeResponse> getDepartmentTree(boolean includeInactive, boolean canManageDepartments) {
        boolean effectiveIncludeInactive = includeInactive && canManageDepartments;
        List<Department> flatList = loadDepartments(effectiveIncludeInactive);
        return treeResolver.buildTree(flatList);
    }

    /**
     * 查詢單一組織單位詳情（含上層單位名稱）。
     *
     * <p>無 {@code department:manage} 權限者查詢已停用單位時一律拋出 {@link ResourceNotFoundException}
     * （{@code status = "01"}），避免洩漏已停用組織的存在性。
     *
     * @param id                   組織單位主鍵 ID
     * @param canManageDepartments 目前登入者是否具備 {@code department:manage} 權限
     * @return 單一組織單位詳情 DTO
     */
    @Transactional(readOnly = true)
    public DepartmentResponse getDepartmentById(Long id, boolean canManageDepartments) {
        Department department = departmentMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此組織單位"));
        if (!canManageDepartments && department.getStatus() != DepartmentStatus.ACTIVE) {
            throw new ResourceNotFoundException("查無此組織單位");
        }
        return toResponse(department);
    }

    /**
     * 新增組織單位，驗證代碼唯一性、上層存在與運作狀態以及嚴格三層階層規則。
     *
     * @param request        新增請求 DTO（已正規化 {@code code} 與 {@code name}）
     * @param operatorUserId 操作者帳號 ID（取自後端安全上下文）
     * @return 新建完成之組織單位詳情 DTO
     */
    @Transactional
    public DepartmentResponse createDepartment(CreateDepartmentRequest request, Long operatorUserId) {
        if (departmentMapper.findByCode(request.code()).isPresent()) {
            throw new BusinessException("組織代碼已存在：" + request.code());
        }

        Department parent = validateParentForCreate(request.unitType(), request.parentId());
        Department toInsert = Department.builder()
                .code(request.code())
                .name(request.name())
                .unitType(request.unitType())
                .parentId(request.parentId())
                .status(DepartmentStatus.ACTIVE)
                .createdBy(operatorUserId)
                .updatedBy(operatorUserId)
                .build();
        try {
            departmentMapper.insert(toInsert);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("組織代碼已存在：" + request.code());
        }

        Department created = departmentMapper
                .findById(toInsert.getId())
                .orElseThrow(() -> new IllegalStateException("建立組織單位後無法讀回資料：" + request.code()));
        auditLogService.record(
                AuditModule.DEPARTMENT,
                AuditAction.CREATE,
                "DEPARTMENT",
                created.getId(),
                created.getName(),
                null,
                snapshotDepartment(created),
                operatorUserId);
        return DepartmentResponse.from(created, parent == null ? null : parent.getName());
    }

    /**
     * 編輯組織單位名稱、代碼與同層上層歸屬（不可修改 {@code unitType}），並以樂觀鎖防止併發覆蓋。
     *
     * @param id             組織單位主鍵 ID
     * @param request        編輯請求 DTO
     * @param operatorUserId 操作者帳號 ID（取自後端安全上下文）
     * @return 更新完成之組織單位詳情 DTO
     */
    @Transactional
    public DepartmentResponse updateDepartment(Long id, UpdateDepartmentRequest request, Long operatorUserId) {
        Department existing = departmentMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此組織單位"));

        departmentMapper
                .findByCode(request.code())
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw new BusinessException("組織代碼已存在：" + request.code());
                });

        validateParentForUpdate(existing, request.parentId());

        Department toUpdate = Department.builder()
                .id(id)
                .code(request.code())
                .name(request.name())
                .parentId(request.parentId())
                .version(request.version())
                .updatedBy(operatorUserId)
                .build();
        int updatedRows;
        try {
            updatedRows = departmentMapper.updateWithOptimisticLock(toUpdate);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("組織代碼已存在：" + request.code());
        }

        if (updatedRows == 0) {
            throw new BusinessException("資料已被其他人修改，請重新整理後再試");
        }

        Department updated = departmentMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此組織單位"));
        auditLogService.record(
                AuditModule.DEPARTMENT,
                AuditAction.UPDATE,
                "DEPARTMENT",
                updated.getId(),
                updated.getName(),
                snapshotDepartment(existing),
                snapshotDepartment(updated),
                operatorUserId);
        return toResponse(updated);
    }

    /**
     * 停用或重新啟用組織單位（{@code ACTIVE ↔ INACTIVE}），嚴格驗證上下層狀態相依與樂觀鎖版本。
     *
     * @param id             組織單位主鍵 ID
     * @param request        狀態變更請求 DTO
     * @param operatorUserId 操作者帳號 ID（取自後端安全上下文）
     * @return 狀態更新完成之組織單位詳情 DTO
     */
    @Transactional
    public DepartmentResponse updateDepartmentStatus(
            Long id, UpdateDepartmentStatusRequest request, Long operatorUserId) {
        Department existing = departmentMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此組織單位"));

        if (request.status() == DepartmentStatus.INACTIVE) {
            if (existing.getStatus() == DepartmentStatus.INACTIVE) {
                throw new BusinessException("該單位目前已為停用狀態");
            }
            if (departmentMapper.countActiveChildrenByParentId(id) > 0) {
                throw new BusinessException("請先停用所有下層運作中的單位");
            }
            if (employeeMapper.countActiveOrOnLeaveByDepartmentId(id) > 0) {
                throw new BusinessException("該單位尚有在職或留職停薪員工，請先完成轉調或離職作業");
            }
            if (departmentManagerMapper.countByDepartmentId(id) > 0) {
                throw new BusinessException("該單位尚有指派主管，請先解除主管指派");
            }
        } else {
            if (existing.getStatus() == DepartmentStatus.ACTIVE) {
                throw new BusinessException("該單位目前已為啟用狀態");
            }
            if (existing.getParentId() != null) {
                Department parent = departmentMapper
                        .findById(existing.getParentId())
                        .orElseThrow(() -> new BusinessException("上層組織單位不存在，無法重新啟用"));
                if (parent.getStatus() != DepartmentStatus.ACTIVE) {
                    throw new BusinessException("請先啟用上層組織單位");
                }
            }
        }

        Department statusUpdate = Department.builder()
                .id(id)
                .status(request.status())
                .version(request.version())
                .updatedBy(operatorUserId)
                .build();
        int updatedRows = departmentMapper.updateStatusWithOptimisticLock(statusUpdate);
        if (updatedRows == 0) {
            throw new BusinessException("資料已被其他人修改，請重新整理後再試");
        }

        Department updated = departmentMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此組織單位"));
        auditLogService.record(
                AuditModule.DEPARTMENT,
                AuditAction.STATUS_CHANGE,
                "DEPARTMENT",
                updated.getId(),
                updated.getName(),
                snapshotDepartment(existing),
                snapshotDepartment(updated),
                operatorUserId);
        return toResponse(updated);
    }

    /**
     * 獨立封裝組織清單查詢入口，保留日後無痛導入共享快取（如 Spring Cache ＋ Redis）之抽象邊界。
     *
     * @param includeInactive 是否包含已停用單位
     * @return 平面組織單位清單
     */
    protected List<Department> loadDepartments(boolean includeInactive) {
        if (includeInactive) {
            return departmentMapper.findAll();
        }
        return departmentMapper.findByStatus(DepartmentStatus.ACTIVE);
    }

    private Department validateParentForCreate(DepartmentUnitType unitType, Long parentId) {
        if (unitType == DepartmentUnitType.COMPANY) {
            if (parentId != null) {
                throw new BusinessException("公司（COMPANY）為最上層組織，不可指定上層單位");
            }
            treeResolver.validateHierarchy(DepartmentUnitType.COMPANY, null);
            return null;
        }

        if (parentId == null) {
            throw new BusinessException("非公司層級必須指定上層組織單位");
        }
        Department parent = departmentMapper
                .findById(parentId)
                .orElseThrow(() -> new BusinessException("上層組織單位不存在"));
        if (parent.getStatus() != DepartmentStatus.ACTIVE) {
            throw new BusinessException("上層組織單位已停用，無法於其下新增子單位");
        }
        treeResolver.validateHierarchy(unitType, parent.getUnitType());
        return parent;
    }

    private void validateParentForUpdate(Department existing, Long targetParentId) {
        if (existing.getUnitType() == DepartmentUnitType.COMPANY) {
            if (targetParentId != null) {
                throw new BusinessException("公司（COMPANY）為最上層組織，不可指定上層單位");
            }
            return;
        }

        if (targetParentId == null) {
            throw new BusinessException("非公司層級必須指定上層組織單位");
        }

        if (Objects.equals(existing.getParentId(), targetParentId)) {
            return;
        }

        Department targetParent = departmentMapper
                .findById(targetParentId)
                .orElseThrow(() -> new BusinessException("目標上層組織單位不存在"));
        if (targetParent.getStatus() != DepartmentStatus.ACTIVE) {
            throw new BusinessException("目標上層組織單位已停用，無法搬移至其下");
        }
        treeResolver.validateHierarchy(existing.getUnitType(), targetParent.getUnitType());

        // 透過領域工具執行防環防線，避免任何情境下形成自身或子孫循環關聯
        if (treeResolver.isDescendantOrSelf(departmentMapper.findAll(), existing.getId(), targetParentId)) {
            throw new BusinessException("不可將組織單位搬移至自身或下層子單位底下");
        }
    }

    private DepartmentResponse toResponse(Department department) {
        String parentName = null;
        if (department.getParentId() != null) {
            parentName = departmentMapper
                    .findById(department.getParentId())
                    .map(Department::getName)
                    .orElse(null);
        }
        return DepartmentResponse.from(department, parentName);
    }

    private static Map<String, Object> snapshotDepartment(Department department) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", department.getId());
        snapshot.put("code", department.getCode());
        snapshot.put("name", department.getName());
        snapshot.put("unitType", department.getUnitType() == null ? null : department.getUnitType().name());
        snapshot.put("parentId", department.getParentId());
        snapshot.put("status", department.getStatus() == null ? null : department.getStatus().name());
        return snapshot;
    }
}
