package com.staffhub.leave.service;

import com.staffhub.audit.dto.AuditLogCommand;
import com.staffhub.audit.enums.AuditAction;
import com.staffhub.audit.enums.AuditModule;
import com.staffhub.audit.service.AuditLogService;
import com.staffhub.common.dto.PageResponse;
import com.staffhub.common.exception.BusinessException;
import com.staffhub.common.exception.ResourceNotFoundException;
import com.staffhub.department.entity.Department;
import com.staffhub.department.mapper.DepartmentManagerMapper;
import com.staffhub.department.mapper.DepartmentMapper;
import com.staffhub.department.service.DepartmentTreeResolver;
import com.staffhub.employee.dto.EmployeeListItemResponse;
import com.staffhub.employee.entity.Employee;
import com.staffhub.employee.enums.EmploymentStatus;
import com.staffhub.employee.mapper.EmployeeMapper;
import com.staffhub.leave.dto.AdjustLeaveBalanceRequest;
import com.staffhub.leave.dto.BatchInitLeaveBalanceRequest;
import com.staffhub.leave.dto.BatchInitLeaveBalanceResult;
import com.staffhub.leave.dto.LeaveBalanceAuditSnapshot;
import com.staffhub.leave.dto.LeaveBalanceLogResponse;
import com.staffhub.leave.dto.LeaveBalanceQueryRequest;
import com.staffhub.leave.dto.LeaveBalanceResponse;
import com.staffhub.leave.dto.LeaveOperatorContext;
import com.staffhub.leave.entity.LeaveBalance;
import com.staffhub.leave.entity.LeaveBalanceLog;
import com.staffhub.leave.entity.LeaveRequest;
import com.staffhub.leave.enums.LeaveBalanceChangeType;
import com.staffhub.leave.mapper.LeaveBalanceMapper;
import com.staffhub.leave.mapper.LeaveRequestMapper;
import com.staffhub.system.entity.SysParamRecord;
import com.staffhub.system.mapper.SysParamMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 假別額度核心業務服務（對應 Spec-013）。
 *
 * <p>核心原則（Gate 1 方案 A）：
 * <ul>
 *   <li>僅對「已建立該年度 {@code leave_balances} 紀錄」的假別執行餘額檢核、預佔、實扣與釋放；未開帳年度與未設定假別放行不擋舊流程。</li>
 *   <li>跨年度請假複用 {@link LeaveDurationCalculator#calculateOverlapDays} 按年拆算，分別處理對應年度額度。</li>
 *   <li>所有異動與 {@link LeaveRequestService} 共用交易級別 {@code pg_advisory_xact_lock("leave_employee_" + employeeId)}，並搭配樂觀鎖 {@code version}。</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class LeaveBalanceService {

    private static final String LEAVE_TYPE_GROUP = "leave_type";
    private static final String AUDIT_TARGET_TYPE = "LEAVE_BALANCE";
    private static final ZoneId TAIPEI_ZONE = ZoneId.of("Asia/Taipei");

    private final LeaveBalanceMapper leaveBalanceMapper;
    private final LeaveRequestMapper leaveRequestMapper;
    private final EmployeeMapper employeeMapper;
    private final DepartmentMapper departmentMapper;
    private final DepartmentManagerMapper departmentManagerMapper;
    private final SysParamMapper sysParamMapper;
    private final AuditLogService auditLogService;
    private final LeaveDurationCalculator durationCalculator = new LeaveDurationCalculator();
    private final DepartmentTreeResolver treeResolver = new DepartmentTreeResolver();

    /**
     * 查詢本人指定年度假別額度（未傳年度預設當年）。
     */
    @Transactional(readOnly = true)
    public List<LeaveBalanceResponse> listMyBalances(Integer year, LeaveOperatorContext operator) {
        Employee self = employeeMapper.findByUserId(operator.userId()).orElse(null);
        if (self == null) {
            return List.of();
        }
        int targetYear = resolveYear(year);
        return leaveBalanceMapper.findMyBalances(self.getId(), targetYear);
    }

    /**
     * 查詢本人指定年度假別額度異動流水。
     */
    @Transactional(readOnly = true)
    public PageResponse<LeaveBalanceLogResponse> listMyLogs(
            Integer year, Integer page, Integer size, LeaveOperatorContext operator) {
        int safePage = (page == null || page < 1) ? 1 : page;
        int safeSize = (size == null || size < 1) ? 20 : Math.min(size, 100);
        Employee self = employeeMapper.findByUserId(operator.userId()).orElse(null);
        if (self == null) {
            return PageResponse.of(List.of(), safePage, safeSize, 0L);
        }
        int targetYear = resolveYear(year);
        long offset = (long) (safePage - 1) * safeSize;
        long total = leaveBalanceMapper.countLogsByEmployeeAndYear(self.getId(), targetYear);
        if (total == 0L) {
            return PageResponse.of(List.of(), safePage, safeSize, 0L);
        }
        List<LeaveBalanceLogResponse> items =
                leaveBalanceMapper.findLogsByEmployeeAndYear(self.getId(), targetYear, offset, safeSize);
        return PageResponse.of(items, safePage, safeSize, total);
    }

    /**
     * 主管查詢管轄組織子樹下屬之假別額度（唯讀，防 IDOR）。
     */
    @Transactional(readOnly = true)
    public PageResponse<LeaveBalanceResponse> listTeamBalances(
            LeaveBalanceQueryRequest query, LeaveOperatorContext operator) {
        if (!operator.canApprove()) {
            throw new AccessDeniedException("無權限查詢團隊假別額度");
        }
        int safePage = query.resolvedPage();
        int safeSize = query.resolvedSize();
        Employee self = employeeMapper.findByUserId(operator.userId()).orElse(null);
        if (self == null) {
            return PageResponse.of(List.of(), safePage, safeSize, 0L);
        }
        Set<Long> managedDeptIds = resolveManagedDepartmentIds(self.getId());
        if (managedDeptIds.isEmpty()) {
            return PageResponse.of(List.of(), safePage, safeSize, 0L);
        }
        Set<Long> scopedDeptIds = applyDepartmentFilterIntersection(managedDeptIds, query.departmentId());
        if (scopedDeptIds.isEmpty()) {
            return PageResponse.of(List.of(), safePage, safeSize, 0L);
        }
        return queryPaged(scopedDeptIds, query, safePage, safeSize);
    }

    /**
     * 人資查詢全公司假別額度分頁清單（唯讀）。
     */
    @Transactional(readOnly = true)
    public PageResponse<LeaveBalanceResponse> listAllForHr(LeaveBalanceQueryRequest query) {
        int safePage = query.resolvedPage();
        int safeSize = query.resolvedSize();
        Set<Long> filterDeptIds = null;
        if (query.departmentId() != null) {
            List<Department> allDepartments = departmentMapper.findAll();
            filterDeptIds = treeResolver.collectSelfAndDescendantIds(allDepartments, List.of(query.departmentId()));
            if (filterDeptIds.isEmpty()) {
                return PageResponse.of(List.of(), safePage, safeSize, 0L);
            }
        }
        return queryPaged(filterDeptIds, query, safePage, safeSize);
    }

    /**
     * 人資查詢指定額度紀錄之異動流水。
     */
    @Transactional(readOnly = true)
    public PageResponse<LeaveBalanceLogResponse> listLogsForHr(Long balanceId, Integer page, Integer size) {
        leaveBalanceMapper
                .findById(balanceId)
                .orElseThrow(() -> new ResourceNotFoundException("查無此假別額度紀錄"));
        int safePage = (page == null || page < 1) ? 1 : page;
        int safeSize = (size == null || size < 1) ? 20 : Math.min(size, 100);
        long offset = (long) (safePage - 1) * safeSize;
        long total = leaveBalanceMapper.countLogsByBalanceId(balanceId);
        if (total == 0L) {
            return PageResponse.of(List.of(), safePage, safeSize, 0L);
        }
        List<LeaveBalanceLogResponse> items = leaveBalanceMapper.findLogsByBalanceId(balanceId, offset, safeSize);
        return PageResponse.of(items, safePage, safeSize, total);
    }

    /**
     * 人資單筆核給或調整員工年度假別額度（新增時 {@code GRANT}、調整時 {@code ADJUST}）。
     */
    @Transactional
    public LeaveBalanceResponse adjustBalance(AdjustLeaveBalanceRequest request, Long operatorUserId) {
        Employee employee = employeeMapper
                .findById(request.employeeId())
                .orElseThrow(() -> new ResourceNotFoundException("查無此員工資料"));
        SysParamRecord leaveTypeParam = requireEnabledLeaveTypeParam(request.leaveType());
        String leaveType = leaveTypeParam.getParamKey();
        String trimmedReason = request.reason().trim();
        BigDecimal targetEntitled = normalizeScale(request.entitledDays());

        leaveRequestMapper.acquireTransactionLock("leave_employee_" + employee.getId());

        LeaveBalance existing = leaveBalanceMapper
                .findByEmployeeYearAndType(employee.getId(), request.year(), leaveType)
                .orElse(null);

        if (existing == null) {
            LeaveBalance created = LeaveBalance.builder()
                    .employeeId(employee.getId())
                    .year(request.year())
                    .leaveType(leaveType)
                    .entitledDays(targetEntitled)
                    .pendingDays(normalizeScale(BigDecimal.ZERO))
                    .usedDays(normalizeScale(BigDecimal.ZERO))
                    .createdBy(operatorUserId)
                    .updatedBy(operatorUserId)
                    .build();
            leaveBalanceMapper.insert(created);
            insertLog(created, LeaveBalanceChangeType.GRANT, targetEntitled, null, trimmedReason, operatorUserId);
            auditLogService.record(AuditLogCommand.builder()
                    .module(AuditModule.LEAVE)
                    .action(AuditAction.CREATE)
                    .targetType(AUDIT_TARGET_TYPE)
                    .targetId(created.getId())
                    .targetLabel(buildAuditLabel(employee.getEmployeeNo(), request.year(), leaveType))
                    .afterData(toAuditSnapshot(created, trimmedReason))
                    .build());
            return requireResponseById(created.getId());
        }

        if (request.expectedVersion() != null && !request.expectedVersion().equals(existing.getVersion())) {
            throw new BusinessException("假別額度版本已過期，請重新整理後再試");
        }
        BigDecimal minAllowed = existing.getUsedDays().add(existing.getPendingDays());
        if (targetEntitled.compareTo(minAllowed) < 0) {
            throw new BusinessException(
                    "核給總天數不可小於「已核准 + 待審核預佔」合計（" + minAllowed.stripTrailingZeros().toPlainString() + " 天）");
        }

        LeaveBalanceAuditSnapshot before = toAuditSnapshot(existing, trimmedReason);
        BigDecimal delta = targetEntitled.subtract(existing.getEntitledDays());
        int updated = leaveBalanceMapper.updateAmountsWithOptimisticLock(
                existing.getId(),
                existing.getVersion(),
                targetEntitled,
                existing.getPendingDays(),
                existing.getUsedDays(),
                operatorUserId);
        if (updated == 0) {
            throw new BusinessException("假別額度已被其他作業異動，請重新整理後再試");
        }

        existing.setEntitledDays(targetEntitled);
        existing.setVersion(existing.getVersion() + 1);
        insertLog(existing, LeaveBalanceChangeType.ADJUST, delta, null, trimmedReason, operatorUserId);
        auditLogService.record(AuditLogCommand.builder()
                .module(AuditModule.LEAVE)
                .action(AuditAction.ADJUST)
                .targetType(AUDIT_TARGET_TYPE)
                .targetId(existing.getId())
                .targetLabel(buildAuditLabel(employee.getEmployeeNo(), request.year(), leaveType))
                .beforeData(before)
                .afterData(toAuditSnapshot(existing, trimmedReason))
                .build());

        return requireResponseById(existing.getId());
    }

    /**
     * 年度批次初始化在職員工假別額度（已存在紀錄略過不覆蓋）。
     */
    @Transactional
    public BatchInitLeaveBalanceResult batchInitBalances(
            BatchInitLeaveBalanceRequest request, Long operatorUserId) {
        SysParamRecord leaveTypeParam = requireEnabledLeaveTypeParam(request.leaveType());
        String leaveType = leaveTypeParam.getParamKey();
        BigDecimal defaultDays = normalizeScale(request.defaultEntitledDays());
        String reason = (request.reason() == null || request.reason().isBlank())
                ? request.year() + " 年度批次開帳初始化"
                : request.reason().trim();

        Set<Long> filterDeptIds = null;
        if (request.departmentId() != null) {
            List<Department> allDepartments = departmentMapper.findAll();
            filterDeptIds = treeResolver.collectSelfAndDescendantIds(allDepartments, List.of(request.departmentId()));
            if (filterDeptIds.isEmpty()) {
                return new BatchInitLeaveBalanceResult(request.year(), leaveType, 0, 0);
            }
        }

        List<EmployeeListItemResponse> employees =
                employeeMapper.findForLeaveMonthlyReport(filterDeptIds, null, null).stream()
                        .sorted(java.util.Comparator.comparing(EmployeeListItemResponse::id))
                        .toList();
        int createdCount = 0;
        int skippedCount = 0;
        for (EmployeeListItemResponse emp : employees) {
            if (emp.employmentStatus() == EmploymentStatus.RESIGNED) {
                continue;
            }
            leaveRequestMapper.acquireTransactionLock("leave_employee_" + emp.id());
            LeaveBalance existing = leaveBalanceMapper
                    .findByEmployeeYearAndType(emp.id(), request.year(), leaveType)
                    .orElse(null);
            if (existing != null) {
                skippedCount++;
                continue;
            }
            LeaveBalance created = LeaveBalance.builder()
                    .employeeId(emp.id())
                    .year(request.year())
                    .leaveType(leaveType)
                    .entitledDays(defaultDays)
                    .pendingDays(normalizeScale(BigDecimal.ZERO))
                    .usedDays(normalizeScale(BigDecimal.ZERO))
                    .createdBy(operatorUserId)
                    .updatedBy(operatorUserId)
                    .build();
            leaveBalanceMapper.insert(created);
            insertLog(created, LeaveBalanceChangeType.GRANT, defaultDays, null, reason, operatorUserId);
            createdCount++;
        }

        auditLogService.record(AuditLogCommand.builder()
                .module(AuditModule.LEAVE)
                .action(AuditAction.CREATE)
                .targetType(AUDIT_TARGET_TYPE)
                .targetLabel(request.year() + "-" + leaveType + "-BATCH")
                .afterData(new LeaveBalanceAuditSnapshot(
                        request.year(),
                        leaveType,
                        defaultDays,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        reason + "（新增 " + createdCount + " 筆，略過 " + skippedCount + " 筆）"))
                .build());

        return new BatchInitLeaveBalanceResult(request.year(), leaveType, createdCount, skippedCount);
    }

    /**
     * 送出請假單時預佔額度（須於 {@code leave_employee_} 鎖定與同一交易內呼叫）。
     * 若該年度未建立額度紀錄則不阻擋舊流程（方案 A）。
     */
    public void reserveForLeave(LeaveRequest leaveRequest, Long operatorUserId) {
        Map<Integer, BigDecimal> daysByYear = splitDaysByYear(leaveRequest);
        for (Map.Entry<Integer, BigDecimal> entry : daysByYear.entrySet()) {
            int year = entry.getKey();
            BigDecimal days = entry.getValue();
            if (days.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            LeaveBalance balance = leaveBalanceMapper
                    .findByEmployeeYearAndType(leaveRequest.getEmployeeId(), year, leaveRequest.getLeaveType())
                    .orElse(null);
            if (balance == null) {
                continue;
            }
            BigDecimal remaining = balance.getRemainingDays();
            if (remaining.compareTo(days) < 0) {
                throw new BusinessException(
                        year
                                + " 年度假別餘額不足：剩餘 "
                                + remaining.stripTrailingZeros().toPlainString()
                                + " 天，本次申請需 "
                                + days.stripTrailingZeros().toPlainString()
                                + " 天");
            }
            BigDecimal newPending = balance.getPendingDays().add(days);
            updateBalanceOrThrow(balance, balance.getEntitledDays(), newPending, balance.getUsedDays(), operatorUserId);
            insertLog(
                    balance,
                    LeaveBalanceChangeType.RESERVE,
                    days,
                    leaveRequest.getId(),
                    "送出請假單 " + leaveRequest.getRequestNo(),
                    operatorUserId);
        }
    }

    /**
     * 主管核准請假單時，將預佔天數轉為已使用（須於 {@code leave_employee_} 鎖定與同一交易內呼叫）。
     */
    public void commitForLeave(LeaveRequest leaveRequest, Long operatorUserId) {
        Map<Integer, BigDecimal> daysByYear = splitDaysByYear(leaveRequest);
        for (Map.Entry<Integer, BigDecimal> entry : daysByYear.entrySet()) {
            int year = entry.getKey();
            BigDecimal days = entry.getValue();
            if (days.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            LeaveBalance balance = leaveBalanceMapper
                    .findByEmployeeYearAndType(leaveRequest.getEmployeeId(), year, leaveRequest.getLeaveType())
                    .orElse(null);
            if (balance == null) {
                continue;
            }
            // 若假單於額度開帳前送出（pending_days=0），僅能釋放現有預佔並照實累加 used_days；後續由人資視情況調整核給
            BigDecimal releaseAmount = days.min(balance.getPendingDays());
            BigDecimal newPending = balance.getPendingDays().subtract(releaseAmount);
            BigDecimal newUsed = balance.getUsedDays().add(days);
            updateBalanceOrThrow(balance, balance.getEntitledDays(), newPending, newUsed, operatorUserId);
            insertLog(
                    balance,
                    LeaveBalanceChangeType.COMMIT,
                    days,
                    leaveRequest.getId(),
                    "核准請假單 " + leaveRequest.getRequestNo(),
                    operatorUserId);
        }
    }

    /**
     * 主管退回或申請人撤回請假單時，釋放預佔天數（須於 {@code leave_employee_} 鎖定與同一交易內呼叫）。
     */
    public void releaseForLeave(LeaveRequest leaveRequest, String actionLabel, Long operatorUserId) {
        Map<Integer, BigDecimal> daysByYear = splitDaysByYear(leaveRequest);
        for (Map.Entry<Integer, BigDecimal> entry : daysByYear.entrySet()) {
            int year = entry.getKey();
            BigDecimal days = entry.getValue();
            if (days.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            LeaveBalance balance = leaveBalanceMapper
                    .findByEmployeeYearAndType(leaveRequest.getEmployeeId(), year, leaveRequest.getLeaveType())
                    .orElse(null);
            if (balance == null) {
                continue;
            }
            // 若假單於額度開帳前送出（pending_days=0），僅能釋放現有預佔並照實累加 used_days；後續由人資視情況調整核給
            BigDecimal releaseAmount = days.min(balance.getPendingDays());
            if (releaseAmount.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            BigDecimal newPending = balance.getPendingDays().subtract(releaseAmount);
            updateBalanceOrThrow(balance, balance.getEntitledDays(), newPending, balance.getUsedDays(), operatorUserId);
            insertLog(
                    balance,
                    LeaveBalanceChangeType.RELEASE,
                    releaseAmount,
                    leaveRequest.getId(),
                    actionLabel + "請假單 " + leaveRequest.getRequestNo(),
                    operatorUserId);
        }
    }

    Map<Integer, BigDecimal> splitDaysByYear(LeaveRequest leaveRequest) {
        Map<Integer, BigDecimal> result = new LinkedHashMap<>();
        int startYear = leaveRequest.getStartDate().getYear();
        int endYear = leaveRequest.getEndDate().getYear();
        for (int year = startYear; year <= endYear; year++) {
            LocalDate yearStart = LocalDate.of(year, 1, 1);
            LocalDate yearEnd = LocalDate.of(year, 12, 31);
            BigDecimal overlap = durationCalculator.calculateOverlapDays(
                    leaveRequest.getStartDate(),
                    leaveRequest.getStartPeriod(),
                    leaveRequest.getEndDate(),
                    leaveRequest.getEndPeriod(),
                    yearStart,
                    yearEnd);
            if (overlap.compareTo(BigDecimal.ZERO) > 0) {
                result.put(year, overlap);
            }
        }
        return result;
    }

    private void updateBalanceOrThrow(
            LeaveBalance balance,
            BigDecimal newEntitled,
            BigDecimal newPending,
            BigDecimal newUsed,
            Long operatorUserId) {
        int updated = leaveBalanceMapper.updateAmountsWithOptimisticLock(
                balance.getId(), balance.getVersion(), newEntitled, newPending, newUsed, operatorUserId);
        if (updated == 0) {
            throw new BusinessException("假別額度狀態已變更，請重新整理後再試");
        }
        balance.setEntitledDays(newEntitled);
        balance.setPendingDays(newPending);
        balance.setUsedDays(newUsed);
        balance.setVersion(balance.getVersion() + 1);
    }

    private void insertLog(
            LeaveBalance balance,
            LeaveBalanceChangeType changeType,
            BigDecimal deltaDays,
            Long refLeaveRequestId,
            String reason,
            Long operatorUserId) {
        leaveBalanceMapper.insertLog(LeaveBalanceLog.builder()
                .balanceId(balance.getId())
                .employeeId(balance.getEmployeeId())
                .year(balance.getYear())
                .leaveType(balance.getLeaveType())
                .changeType(changeType)
                .deltaDays(normalizeScale(deltaDays))
                .entitledAfter(normalizeScale(balance.getEntitledDays()))
                .pendingAfter(normalizeScale(balance.getPendingDays()))
                .usedAfter(normalizeScale(balance.getUsedDays()))
                .refLeaveRequestId(refLeaveRequestId)
                .reason(reason)
                .createdBy(operatorUserId)
                .build());
    }

    private PageResponse<LeaveBalanceResponse> queryPaged(
            Set<Long> departmentIds, LeaveBalanceQueryRequest query, int safePage, int safeSize) {
        Integer year = resolveYear(query.year());
        String leaveType = query.normalizedLeaveType();
        String keyword = query.normalizedKeyword();
        long offset = (long) (safePage - 1) * safeSize;
        long total = leaveBalanceMapper.countList(departmentIds, year, leaveType, keyword);
        if (total == 0L) {
            return PageResponse.of(List.of(), safePage, safeSize, 0L);
        }
        List<LeaveBalanceResponse> items =
                leaveBalanceMapper.findList(departmentIds, year, leaveType, keyword, offset, safeSize);
        return PageResponse.of(items, safePage, safeSize, total);
    }

    private SysParamRecord requireEnabledLeaveTypeParam(String rawLeaveType) {
        String leaveType = rawLeaveType == null ? "" : rawLeaveType.trim();
        SysParamRecord param = sysParamMapper
                .findByGroupAndKey(LEAVE_TYPE_GROUP, leaveType)
                .orElseThrow(() -> new BusinessException("無效的假別代碼：" + leaveType));
        if (!Boolean.TRUE.equals(param.getEnabled())) {
            throw new BusinessException("此假別目前已停用：" + param.getParamLabel());
        }
        return param;
    }

    private Set<Long> resolveManagedDepartmentIds(Long employeeId) {
        List<Long> directDeptIds = departmentManagerMapper.findManagedDepartmentIdsByEmployeeId(employeeId);
        if (directDeptIds == null || directDeptIds.isEmpty()) {
            return Set.of();
        }
        List<Department> allDepartments = departmentMapper.findAll();
        return treeResolver.collectSelfAndDescendantIds(allDepartments, directDeptIds);
    }

    private Set<Long> applyDepartmentFilterIntersection(Set<Long> managedDeptIds, Long requestedDeptId) {
        if (requestedDeptId == null) {
            return managedDeptIds;
        }
        List<Department> allDepartments = departmentMapper.findAll();
        Set<Long> requestedSubtree = treeResolver.collectSelfAndDescendantIds(allDepartments, List.of(requestedDeptId));
        return requestedSubtree.stream()
                .filter(managedDeptIds::contains)
                .collect(java.util.stream.Collectors.toSet());
    }

    private LeaveBalanceResponse requireResponseById(Long id) {
        return leaveBalanceMapper
                .findResponseById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此假別額度紀錄"));
    }

    private static int resolveYear(Integer year) {
        return year != null ? year : Year.now(TAIPEI_ZONE).getValue();
    }

    private static BigDecimal normalizeScale(BigDecimal value) {
        return value == null ? new BigDecimal("0.0") : value.setScale(1, java.math.RoundingMode.HALF_UP);
    }

    private static String buildAuditLabel(String employeeNo, Integer year, String leaveType) {
        return employeeNo + "-" + year + "-" + leaveType;
    }

    private static LeaveBalanceAuditSnapshot toAuditSnapshot(LeaveBalance balance, String reason) {
        return new LeaveBalanceAuditSnapshot(
                balance.getYear(),
                balance.getLeaveType(),
                balance.getEntitledDays(),
                balance.getPendingDays(),
                balance.getUsedDays(),
                reason);
    }
}
