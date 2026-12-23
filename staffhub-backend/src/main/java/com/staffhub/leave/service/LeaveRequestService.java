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
import com.staffhub.employee.entity.Employee;
import com.staffhub.employee.enums.EmploymentStatus;
import com.staffhub.employee.mapper.EmployeeMapper;
import com.staffhub.leave.dto.ApproveLeaveRequest;
import com.staffhub.leave.dto.CancelLeaveRequest;
import com.staffhub.leave.dto.CreateLeaveRequest;
import com.staffhub.leave.dto.LeaveAuditSnapshot;
import com.staffhub.leave.dto.LeaveOperatorContext;
import com.staffhub.leave.dto.LeaveQueryRequest;
import com.staffhub.leave.dto.LeaveRequestResponse;
import com.staffhub.leave.dto.RejectLeaveRequest;
import com.staffhub.leave.entity.LeaveRequest;
import com.staffhub.leave.enums.LeaveStatus;
import com.staffhub.leave.mapper.LeaveRequestMapper;
import com.staffhub.notification.dto.SendNotificationCommand;
import com.staffhub.notification.enums.NotificationCategory;
import com.staffhub.notification.enums.NotificationLevel;
import com.staffhub.notification.service.NotificationService;
import com.staffhub.notification.service.NotificationTargetResolver;
import com.staffhub.system.entity.SysParamRecord;
import com.staffhub.system.mapper.SysParamMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

/**
 * 請假單核心業務服務（對應 Spec-010）。
 *
 * <p>落實：
 * <ul>
 *   <li>假別白名單驗證（{@code sys_params.group_code = 'leave_type'}）。</li>
 *   <li>{@link LeaveDurationCalculator} 計算 0.5 天粒度天數並排除週末。</li>
 *   <li>半日區間重疊防呆（{@code PENDING} / {@code APPROVED}）。</li>
 *   <li>主管管轄組織子樹 Data Scope 防 IDOR 驗證與嚴禁自簽。</li>
 *   <li>狀態機 + 樂觀鎖 {@code version} 併發防護與 {@code @AuditField} 稽核明細寫入。</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class LeaveRequestService {

    private static final String LEAVE_TYPE_GROUP = "leave_type";
    private static final String AUDIT_TARGET_TYPE = "LEAVE_REQUEST";
    private static final ZoneId TAIPEI_ZONE = ZoneId.of("Asia/Taipei");
    private static final DateTimeFormatter REQUEST_NO_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final LeaveRequestMapper leaveRequestMapper;
    private final EmployeeMapper employeeMapper;
    private final DepartmentMapper departmentMapper;
    private final DepartmentManagerMapper departmentManagerMapper;
    private final SysParamMapper sysParamMapper;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final NotificationTargetResolver notificationTargetResolver;
    private final LeaveDurationCalculator durationCalculator = new LeaveDurationCalculator();
    private final DepartmentTreeResolver treeResolver = new DepartmentTreeResolver();

    /**
     * 員工送出請假單。
     */
    @Transactional
    public LeaveRequestResponse createLeave(CreateLeaveRequest request, LeaveOperatorContext operator) {
        Employee self = requireBoundActiveEmployee(operator.userId());
        SysParamRecord leaveTypeParam = requireEnabledLeaveTypeParam(request.leaveType());
        String leaveType = leaveTypeParam.getParamKey();
        BigDecimal totalDays = durationCalculator.calculate(
                request.startDate(), request.startPeriod(), request.endDate(), request.endPeriod());
        // 交易級別鎖序列化同一員工送單，避免併發雙送造成區間重疊競態
        leaveRequestMapper.acquireTransactionLock("leave_employee_" + self.getId());
        ensureNoOverlap(self.getId(), request);

        String trimmedReason = request.reason().trim();
        LeaveRequest entity = LeaveRequest.builder()
                .employeeId(self.getId())
                .departmentId(self.getDepartmentId())
                .leaveType(leaveType)
                .startDate(request.startDate())
                .startPeriod(request.startPeriod())
                .endDate(request.endDate())
                .endPeriod(request.endPeriod())
                .totalDays(totalDays)
                .reason(trimmedReason)
                .status(LeaveStatus.PENDING)
                .createdBy(operator.userId())
                .updatedBy(operator.userId())
                .build();

        insertWithGeneratedRequestNo(entity);

        auditLogService.record(AuditLogCommand.builder()
                .module(AuditModule.LEAVE)
                .action(AuditAction.CREATE)
                .targetType(AUDIT_TARGET_TYPE)
                .targetId(entity.getId())
                .targetLabel(entity.getRequestNo())
                .afterData(toAuditSnapshot(entity))
                .build());

        List<Long> approverUserIds = notificationTargetResolver.resolveDepartmentApproverUserIds(
                self.getDepartmentId(), operator.userId());
        if (!approverUserIds.isEmpty()) {
            String daysText = totalDays.stripTrailingZeros().toPlainString();
            notificationService.sendToRecipients(
                    approverUserIds,
                    SendNotificationCommand.builder()
                            .category(NotificationCategory.LEAVE)
                            .level(NotificationLevel.ACTION)
                            .title("新的請假單待審核")
                            .content(self.getFullName()
                                    + " 申請 "
                                    + leaveTypeParam.getParamLabel()
                                    + "（"
                                    + daysText
                                    + " 天）")
                            .targetRoute("/leaves/approvals")
                            .sourceType(AUDIT_TARGET_TYPE)
                            .sourceId(entity.getId())
                            .build());
        }

        return requireResponseById(entity.getId());
    }

    /**
     * 查詢目前登入者本人之請假單分頁清單。
     */
    @Transactional(readOnly = true)
    public PageResponse<LeaveRequestResponse> listMyLeaves(LeaveQueryRequest query, LeaveOperatorContext operator) {
        Employee self = employeeMapper.findByUserId(operator.userId()).orElse(null);
        int safePage = query.resolvedPage();
        int safeSize = query.resolvedSize();
        if (self == null) {
            return PageResponse.of(List.of(), safePage, safeSize, 0L);
        }
        return queryPaged(
                self.getId(),
                null,
                null,
                query,
                safePage,
                safeSize);
    }

    /**
     * 主管查詢管轄組織子樹下屬請假單分頁清單（排除本人假單）。
     */
    @Transactional(readOnly = true)
    public PageResponse<LeaveRequestResponse> listManagerApprovals(
            LeaveQueryRequest query, LeaveOperatorContext operator) {
        if (!operator.canApprove()) {
            throw new AccessDeniedException("無權限查詢主管簽核清單");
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

        return queryPaged(null, scopedDeptIds, self.getId(), query, safePage, safeSize);
    }

    /**
     * 人資唯讀查詢全公司請假單分頁清單。
     */
    @Transactional(readOnly = true)
    public PageResponse<LeaveRequestResponse> listAllForHr(
            LeaveQueryRequest query, LeaveOperatorContext operator) {
        if (!operator.canReadAll()) {
            throw new AccessDeniedException("無權限查詢全公司請假單");
        }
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
        return queryPaged(null, filterDeptIds, null, query, safePage, safeSize);
    }

    /**
     * 查詢單筆請假單詳情（嚴格驗證可視範圍防 IDOR）。
     */
    @Transactional(readOnly = true)
    public LeaveRequestResponse getById(Long id, LeaveOperatorContext operator) {
        LeaveRequest entity = leaveRequestMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此請假單紀錄"));

        if (operator.canReadAll()) {
            return requireResponseById(id);
        }

        Employee self = employeeMapper.findByUserId(operator.userId()).orElse(null);
        if (self != null && self.getId().equals(entity.getEmployeeId())) {
            return requireResponseById(id);
        }

        if (operator.canApprove() && self != null) {
            Set<Long> managedDeptIds = resolveManagedDepartmentIds(self.getId());
            if (managedDeptIds.contains(entity.getDepartmentId())) {
                return requireResponseById(id);
            }
        }

        throw new AccessDeniedException("無權限檢視此請假單");
    }

    /**
     * 申請人撤回本人待審核（{@code PENDING}）請假單。
     */
    @Transactional
    public LeaveRequestResponse cancelLeave(
            Long id, CancelLeaveRequest request, LeaveOperatorContext operator) {
        Employee self = requireBoundEmployee(operator.userId());
        LeaveRequest entity = leaveRequestMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此請假單紀錄"));

        if (!self.getId().equals(entity.getEmployeeId())) {
            throw new AccessDeniedException("僅可撤回本人的請假單");
        }
        if (entity.getStatus() != LeaveStatus.PENDING) {
            throw new BusinessException("僅有待審核狀態的請假單可以撤回");
        }

        LeaveAuditSnapshot before = toAuditSnapshot(entity);
        int updated = leaveRequestMapper.updateStatusWithOptimisticLock(
                id,
                request.version(),
                LeaveStatus.CANCELLED,
                null,
                null,
                null,
                operator.userId());
        if (updated == 0) {
            throw new BusinessException("請假單狀態已變更或版本已過期，請重新整理後再試");
        }

        LeaveRequest afterEntity = leaveRequestMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此請假單紀錄"));
        auditLogService.record(AuditLogCommand.builder()
                .module(AuditModule.LEAVE)
                .action(AuditAction.CANCEL)
                .targetType(AUDIT_TARGET_TYPE)
                .targetId(id)
                .targetLabel(entity.getRequestNo())
                .beforeData(before)
                .afterData(toAuditSnapshot(afterEntity))
                .build());

        notificationService.resolveBySource(AUDIT_TARGET_TYPE, id);

        return requireResponseById(id);
    }

    /**
     * 主管核准管轄子樹下屬之待審核請假單（嚴禁自簽）。
     */
    @Transactional
    public LeaveRequestResponse approveLeave(
            Long id, ApproveLeaveRequest request, LeaveOperatorContext operator) {
        return reviewLeave(
                id,
                request.version(),
                LeaveStatus.APPROVED,
                normalizeOptionalComment(request.reviewComment()),
                AuditAction.APPROVE,
                operator);
    }

    /**
     * 主管退回管轄子樹下屬之待審核請假單（嚴禁自簽，意見必填）。
     */
    @Transactional
    public LeaveRequestResponse rejectLeave(
            Long id, RejectLeaveRequest request, LeaveOperatorContext operator) {
        String comment = request.reviewComment() == null ? "" : request.reviewComment().trim();
        if (comment.isEmpty()) {
            throw new BusinessException("退回請假單時必須填寫簽核意見");
        }
        return reviewLeave(
                id,
                request.version(),
                LeaveStatus.REJECTED,
                comment,
                AuditAction.REJECT,
                operator);
    }

    private LeaveRequestResponse reviewLeave(
            Long id,
            Integer expectedVersion,
            LeaveStatus targetStatus,
            String reviewComment,
            AuditAction auditAction,
            LeaveOperatorContext operator) {
        if (!operator.canApprove()) {
            throw new AccessDeniedException("無權限執行請假簽核");
        }
        Employee reviewer = requireBoundEmployee(operator.userId());
        LeaveRequest entity = leaveRequestMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此請假單紀錄"));

        if (reviewer.getId().equals(entity.getEmployeeId())) {
            throw new AccessDeniedException("禁止審核本人的請假單");
        }

        Set<Long> managedDeptIds = resolveManagedDepartmentIds(reviewer.getId());
        if (!managedDeptIds.contains(entity.getDepartmentId())) {
            throw new AccessDeniedException("無權限簽核非管轄部門之請假單");
        }

        if (entity.getStatus() != LeaveStatus.PENDING) {
            throw new BusinessException("僅有待審核狀態的請假單可以進行簽核");
        }

        LeaveAuditSnapshot before = toAuditSnapshot(entity);
        LocalDateTime reviewedAt = LocalDateTime.now(TAIPEI_ZONE);
        int updated = leaveRequestMapper.updateStatusWithOptimisticLock(
                id,
                expectedVersion,
                targetStatus,
                reviewer.getId(),
                reviewedAt,
                reviewComment,
                operator.userId());
        if (updated == 0) {
            throw new BusinessException("請假單狀態已變更或版本已過期，請重新整理後再試");
        }

        LeaveRequest afterEntity = leaveRequestMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此請假單紀錄"));
        auditLogService.record(AuditLogCommand.builder()
                .module(AuditModule.LEAVE)
                .action(auditAction)
                .targetType(AUDIT_TARGET_TYPE)
                .targetId(id)
                .targetLabel(entity.getRequestNo())
                .beforeData(before)
                .afterData(toAuditSnapshot(afterEntity))
                .build());

        notificationService.resolveBySource(AUDIT_TARGET_TYPE, id);
        employeeMapper.findById(entity.getEmployeeId()).map(Employee::getUserId).ifPresent(applicantUserId -> {
            boolean approved = targetStatus == LeaveStatus.APPROVED;
            String title = approved ? "請假單已核准" : "請假單已駁回";
            String content = "您的請假單（" + entity.getRequestNo() + "）已" + (approved ? "核准" : "駁回");
            if (!approved && reviewComment != null && !reviewComment.isBlank()) {
                content = truncate(content + "：" + reviewComment, 500);
            }
            notificationService.send(SendNotificationCommand.builder()
                    .recipientUserId(applicantUserId)
                    .category(NotificationCategory.LEAVE)
                    .level(NotificationLevel.INFO)
                    .title(title)
                    .content(content)
                    .targetRoute("/leaves/" + id)
                    .sourceType(AUDIT_TARGET_TYPE)
                    .sourceId(id)
                    .build());
        });

        return requireResponseById(id);
    }

    private PageResponse<LeaveRequestResponse> queryPaged(
            Long employeeId,
            Set<Long> departmentIds,
            Long excludeEmployeeId,
            LeaveQueryRequest query,
            int safePage,
            int safeSize) {
        String normalizedLeaveType = query.normalizedLeaveType();
        String normalizedKeyword = query.normalizedKeyword();
        int offset = (safePage - 1) * safeSize;
        long total = leaveRequestMapper.countList(
                employeeId,
                departmentIds,
                excludeEmployeeId,
                query.status(),
                normalizedLeaveType,
                normalizedKeyword,
                query.startDateFrom(),
                query.endDateTo());
        if (total == 0L) {
            return PageResponse.of(List.of(), safePage, safeSize, 0L);
        }
        List<LeaveRequestResponse> items = leaveRequestMapper.findList(
                employeeId,
                departmentIds,
                excludeEmployeeId,
                query.status(),
                normalizedLeaveType,
                normalizedKeyword,
                query.startDateFrom(),
                query.endDateTo(),
                offset,
                safeSize);
        return PageResponse.of(items, safePage, safeSize, total);
    }

    private Employee requireBoundEmployee(Long userId) {
        if (userId == null) {
            throw new BusinessException("無法識別目前登入者帳號");
        }
        return employeeMapper
                .findByUserId(userId)
                .orElseThrow(() -> new BusinessException("目前帳號尚未綁定員工主檔，請聯繫人資處理"));
    }

    private Employee requireBoundActiveEmployee(Long userId) {
        Employee employee = requireBoundEmployee(userId);
        if (employee.getEmploymentStatus() == EmploymentStatus.RESIGNED) {
            throw new BusinessException("離職員工不可送出請假單");
        }
        return employee;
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

    private static String truncate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen);
    }

    private void ensureNoOverlap(Long employeeId, CreateLeaveRequest request) {
        List<LeaveRequest> existing = leaveRequestMapper.findActiveByEmployeeAndDateRange(
                employeeId, request.startDate(), request.endDate());
        for (LeaveRequest item : existing) {
            if (durationCalculator.overlaps(
                    request.startDate(),
                    request.startPeriod(),
                    request.endDate(),
                    request.endPeriod(),
                    item.getStartDate(),
                    item.getStartPeriod(),
                    item.getEndDate(),
                    item.getEndPeriod())) {
                throw new BusinessException("請假時間與既有請假單（" + item.getRequestNo() + "）重疊，請調整起訖日期或時段");
            }
        }
    }

    private void insertWithGeneratedRequestNo(LeaveRequest entity) {
        String datePart = LocalDate.now(TAIPEI_ZONE).format(REQUEST_NO_DATE_FORMAT);
        String prefix = "LV-" + datePart + "-";
        // 交易級別鎖序列化當日流水號產生，避免 PostgreSQL 唯一鍵衝突導致整個交易進入 25P02 aborted 狀態
        leaveRequestMapper.acquireTransactionLock("leave_request_no_" + datePart);
        String maxNo = leaveRequestMapper.findMaxRequestNoByPrefix(prefix);
        int nextSeq = 1;
        if (maxNo != null && maxNo.startsWith(prefix)) {
            String suffix = maxNo.substring(prefix.length());
            try {
                nextSeq = Integer.parseInt(suffix) + 1;
            } catch (NumberFormatException ignored) {
                nextSeq = 1;
            }
        }
        entity.setRequestNo(prefix + String.format("%04d", nextSeq));
        leaveRequestMapper.insert(entity);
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

    private LeaveRequestResponse requireResponseById(Long id) {
        return leaveRequestMapper
                .findResponseById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此請假單紀錄"));
    }

    private static String normalizeOptionalComment(String comment) {
        if (comment == null || comment.isBlank()) {
            return null;
        }
        return comment.trim();
    }

    private static LeaveAuditSnapshot toAuditSnapshot(LeaveRequest entity) {
        return new LeaveAuditSnapshot(
                entity.getRequestNo(),
                entity.getLeaveType(),
                entity.getStartDate(),
                entity.getStartPeriod() == null ? null : entity.getStartPeriod().name(),
                entity.getEndDate(),
                entity.getEndPeriod() == null ? null : entity.getEndPeriod().name(),
                entity.getTotalDays(),
                entity.getReason(),
                entity.getStatus() == null ? null : entity.getStatus().name(),
                entity.getReviewComment());
    }
}
