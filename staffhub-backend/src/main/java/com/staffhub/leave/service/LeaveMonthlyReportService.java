package com.staffhub.leave.service;

import com.staffhub.audit.dto.AuditLogCommand;
import com.staffhub.audit.enums.AuditAction;
import com.staffhub.audit.enums.AuditModule;
import com.staffhub.audit.service.AuditLogService;
import com.staffhub.department.entity.Department;
import com.staffhub.department.mapper.DepartmentMapper;
import com.staffhub.department.service.DepartmentTreeResolver;
import com.staffhub.employee.dto.EmployeeListItemResponse;
import com.staffhub.employee.enums.EmploymentStatus;
import com.staffhub.employee.mapper.EmployeeMapper;
import com.staffhub.leave.dto.LeaveMonthlyReportExportAuditSnapshot;
import com.staffhub.leave.dto.LeaveMonthlyReportItemResponse;
import com.staffhub.leave.dto.LeaveMonthlyReportLeaveTypeOption;
import com.staffhub.leave.dto.LeaveMonthlyReportQueryRequest;
import com.staffhub.leave.dto.LeaveMonthlyReportResponse;
import com.staffhub.leave.dto.LeaveMonthlyReportSummaryResponse;
import com.staffhub.leave.entity.LeaveRequest;
import com.staffhub.leave.enums.LeaveReportAttendanceFilter;
import com.staffhub.leave.enums.LeaveStatus;
import com.staffhub.leave.mapper.LeaveRequestMapper;
import com.staffhub.system.entity.SysParamRecord;
import com.staffhub.system.mapper.SysParamMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * HR 請假月報即時聚合與 UTF-8 BOM CSV 匯出服務（對應 Spec-012）。
 */
@Service
@RequiredArgsConstructor
public class LeaveMonthlyReportService {

    private static final String LEAVE_TYPE_GROUP = "leave_type";
    private static final String AUDIT_TARGET_TYPE = "LEAVE_MONTHLY_REPORT";
    private static final ZoneId TAIPEI_ZONE = ZoneId.of("Asia/Taipei");
    private static final String UTF8_BOM = "\uFEFF";

    private final LeaveRequestMapper leaveRequestMapper;
    private final EmployeeMapper employeeMapper;
    private final DepartmentMapper departmentMapper;
    private final SysParamMapper sysParamMapper;
    private final AuditLogService auditLogService;
    private final LeaveDurationCalculator durationCalculator = new LeaveDurationCalculator();
    private final DepartmentTreeResolver treeResolver = new DepartmentTreeResolver();

    /**
     * 查詢指定月份之請假月報（含 KPI 摘要、假別欄位定義與分頁明細）。
     */
    @Transactional(readOnly = true)
    public LeaveMonthlyReportResponse getMonthlyReport(LeaveMonthlyReportQueryRequest query) {
        ReportDataset dataset = buildDataset(query);
        int page = query.normalizedPage();
        int size = query.normalizedSize();
        int total = dataset.filteredItems().size();
        long rawFromIndex = (long) (page - 1) * size;
        int fromIndex = (int) Math.min(Math.max(rawFromIndex, 0L), total);
        int toIndex = (int) Math.min(rawFromIndex + size, total);
        List<LeaveMonthlyReportItemResponse> pageItems = dataset.filteredItems().subList(fromIndex, toIndex);

        return new LeaveMonthlyReportResponse(
                dataset.summary(), dataset.leaveTypes(), pageItems, total, page, size);
    }

    /**
     * 匯出指定條件之全量月報 UTF-8 BOM CSV（具備試算表公式注入防護），並寫入稽核日誌。
     */
    @Transactional
    public ExportedCsv exportMonthlyReportCsv(LeaveMonthlyReportQueryRequest query) {
        ReportDataset dataset = buildDataset(query);
        String month = dataset.summary().month();
        String csv = renderCsv(dataset.leaveTypes(), dataset.filteredItems());

        auditLogService.record(AuditLogCommand.builder()
                .module(AuditModule.LEAVE)
                .action(AuditAction.EXPORT)
                .targetType(AUDIT_TARGET_TYPE)
                .targetLabel(month)
                .afterData(new LeaveMonthlyReportExportAuditSnapshot(
                        month,
                        query.departmentId(),
                        normalizeKeyword(query.keyword()),
                        query.normalizedAttendance().name(),
                        dataset.filteredItems().size()))
                .build());

        return new ExportedCsv("leave-monthly-report-" + month + ".csv", csv.getBytes(StandardCharsets.UTF_8));
    }

    private ReportDataset buildDataset(LeaveMonthlyReportQueryRequest query) {
        YearMonth yearMonth = resolveYearMonth(query.month());
        LocalDate monthStart = yearMonth.atDay(1);
        LocalDate monthEnd = yearMonth.atEndOfMonth();

        List<LeaveMonthlyReportLeaveTypeOption> leaveTypes = loadLeaveTypeOptions();
        List<LeaveRequest> overlappingLeaves = leaveRequestMapper.findOverlappingActiveForReport(monthStart, monthEnd);

        // 先彙總每名員工在該月的請假天數，並收集有假單紀錄的員工 ID（確保當月離職但有請假者不遺漏）
        Map<Long, EmployeeAccumulator> accumulators = new HashMap<>();
        Set<Long> extraEmployeeIds = new LinkedHashSet<>();
        for (LeaveRequest leave : overlappingLeaves) {
            BigDecimal overlapDays = durationCalculator.calculateOverlapDays(
                    leave.getStartDate(),
                    leave.getStartPeriod(),
                    leave.getEndDate(),
                    leave.getEndPeriod(),
                    monthStart,
                    monthEnd);
            if (overlapDays.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            extraEmployeeIds.add(leave.getEmployeeId());
            EmployeeAccumulator acc = accumulators.computeIfAbsent(leave.getEmployeeId(), k -> new EmployeeAccumulator());
            if (leave.getStatus() == LeaveStatus.APPROVED) {
                acc.approvedTotalDays = acc.approvedTotalDays.add(overlapDays);
                acc.approvedCount++;
                acc.daysByType.merge(leave.getLeaveType(), overlapDays, BigDecimal::add);
            } else if (leave.getStatus() == LeaveStatus.PENDING) {
                acc.pendingDays = acc.pendingDays.add(overlapDays);
                acc.pendingCount++;
            }
        }

        Set<Long> departmentIds = resolveDepartmentFilter(query.departmentId());
        if (query.departmentId() != null && departmentIds.isEmpty()) {
            // 指定的部門不存在時安全回傳空結果，避免誤查全公司
            LeaveMonthlyReportSummaryResponse emptySummary = new LeaveMonthlyReportSummaryResponse(
                    yearMonth.toString(), 0, 0, 0, BigDecimal.ZERO, BigDecimal.ZERO);
            return new ReportDataset(emptySummary, leaveTypes, List.of());
        }

        String keyword = normalizeKeyword(query.keyword());
        List<EmployeeListItemResponse> employees =
                employeeMapper.findForLeaveMonthlyReport(departmentIds, keyword, extraEmployeeIds);

        List<LeaveMonthlyReportItemResponse> allItems = new ArrayList<>(employees.size());
        int employeesWithLeave = 0;
        int employeesWithoutLeave = 0;
        BigDecimal totalApprovedDays = BigDecimal.ZERO;
        BigDecimal totalPendingDays = BigDecimal.ZERO;

        for (EmployeeListItemResponse employee : employees) {
            EmployeeAccumulator acc = accumulators.get(employee.id());
            BigDecimal approvedTotal = acc == null ? BigDecimal.ZERO : acc.approvedTotalDays;
            int approvedCount = acc == null ? 0 : acc.approvedCount;
            BigDecimal pendingDays = acc == null ? BigDecimal.ZERO : acc.pendingDays;
            int pendingCount = acc == null ? 0 : acc.pendingCount;

            Map<String, BigDecimal> daysByType = new LinkedHashMap<>();
            for (LeaveMonthlyReportLeaveTypeOption type : leaveTypes) {
                BigDecimal typeDays = acc == null ? BigDecimal.ZERO : acc.daysByType.getOrDefault(type.key(), BigDecimal.ZERO);
                daysByType.put(type.key(), typeDays);
            }
            if (acc != null) {
                for (Map.Entry<String, BigDecimal> entry : acc.daysByType.entrySet()) {
                    daysByType.putIfAbsent(entry.getKey(), entry.getValue());
                }
            }

            if (approvedTotal.compareTo(BigDecimal.ZERO) > 0) {
                employeesWithLeave++;
            } else {
                employeesWithoutLeave++;
            }
            totalApprovedDays = totalApprovedDays.add(approvedTotal);
            totalPendingDays = totalPendingDays.add(pendingDays);

            allItems.add(new LeaveMonthlyReportItemResponse(
                    employee.id(),
                    employee.employeeNo(),
                    employee.fullName(),
                    employee.departmentId(),
                    employee.departmentName(),
                    employee.employmentStatus(),
                    approvedTotal,
                    approvedCount,
                    pendingDays,
                    pendingCount,
                    daysByType));
        }

        LeaveMonthlyReportSummaryResponse summary = new LeaveMonthlyReportSummaryResponse(
                yearMonth.toString(),
                employees.size(),
                employeesWithLeave,
                employeesWithoutLeave,
                totalApprovedDays,
                totalPendingDays);

        LeaveReportAttendanceFilter attendance = query.normalizedAttendance();
        List<LeaveMonthlyReportItemResponse> filtered = switch (attendance) {
            case ALL -> allItems;
            case HAS_LEAVE -> allItems.stream()
                    .filter(item -> item.approvedTotalDays().compareTo(BigDecimal.ZERO) > 0)
                    .toList();
            case NO_LEAVE -> allItems.stream()
                    .filter(item -> item.approvedTotalDays().compareTo(BigDecimal.ZERO) == 0)
                    .toList();
        };

        return new ReportDataset(summary, leaveTypes, filtered);
    }

    private Set<Long> resolveDepartmentFilter(Long departmentId) {
        if (departmentId == null) {
            return Set.of();
        }
        List<Department> allDepartments = departmentMapper.findAll();
        boolean exists = allDepartments.stream().anyMatch(d -> departmentId.equals(d.getId()));
        if (!exists) {
            return Set.of();
        }
        return treeResolver.collectSelfAndDescendantIds(allDepartments, List.of(departmentId));
    }

    private List<LeaveMonthlyReportLeaveTypeOption> loadLeaveTypeOptions() {
        List<SysParamRecord> records = sysParamMapper.findEnabledByGroupCodes(List.of(LEAVE_TYPE_GROUP));
        return records.stream()
                .map(r -> new LeaveMonthlyReportLeaveTypeOption(r.getParamKey(), r.getParamLabel()))
                .toList();
    }

    private YearMonth resolveYearMonth(String month) {
        if (month == null || month.isBlank()) {
            return YearMonth.now(TAIPEI_ZONE);
        }
        return YearMonth.parse(month.trim());
    }

    private String normalizeKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        return keyword.trim();
    }

    private String renderCsv(
            List<LeaveMonthlyReportLeaveTypeOption> leaveTypes, List<LeaveMonthlyReportItemResponse> items) {
        StringBuilder sb = new StringBuilder();
        sb.append(UTF8_BOM);

        List<String> headers = new ArrayList<>();
        headers.add("工號");
        headers.add("姓名");
        headers.add("部門");
        headers.add("在職狀態");
        headers.add("已核准總天數");
        headers.add("已核准筆數");
        for (LeaveMonthlyReportLeaveTypeOption type : leaveTypes) {
            headers.add(type.label() + "(天)");
        }
        headers.add("待審中天數");
        headers.add("待審中筆數");
        appendCsvRow(sb, headers);

        for (LeaveMonthlyReportItemResponse item : items) {
            List<String> row = new ArrayList<>();
            row.add(item.employeeNo());
            row.add(item.employeeName());
            row.add(item.departmentName());
            row.add(formatEmploymentStatus(item.employmentStatus()));
            row.add(formatDays(item.approvedTotalDays()));
            row.add(String.valueOf(item.approvedCount()));
            for (LeaveMonthlyReportLeaveTypeOption type : leaveTypes) {
                row.add(formatDays(item.daysByType().getOrDefault(type.key(), BigDecimal.ZERO)));
            }
            row.add(formatDays(item.pendingDays()));
            row.add(String.valueOf(item.pendingCount()));
            appendCsvRow(sb, row);
        }
        return sb.toString();
    }

    private void appendCsvRow(StringBuilder sb, List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(escapeCsvCell(cells.get(i)));
        }
        sb.append("\r\n");
    }

    /**
     * 依 RFC 4180 進行 CSV 欄位轉義，並防範試算表公式注入（CSV Formula Injection）。
     */
    static String escapeCsvCell(String rawValue) {
        String value = rawValue == null ? "" : rawValue;
        if (!value.isEmpty()) {
            char first = value.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                value = "'" + value;
            }
        }
        boolean needsQuotes = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (needsQuotes) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private String formatDays(BigDecimal days) {
        if (days == null) {
            return "0";
        }
        return days.stripTrailingZeros().toPlainString();
    }

    private String formatEmploymentStatus(EmploymentStatus status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case ACTIVE -> "在職";
            case ON_LEAVE -> "留職停薪";
            case RESIGNED -> "已離職";
        };
    }

    public record ExportedCsv(String filename, byte[] content) {}

    private record ReportDataset(
            LeaveMonthlyReportSummaryResponse summary,
            List<LeaveMonthlyReportLeaveTypeOption> leaveTypes,
            List<LeaveMonthlyReportItemResponse> filteredItems) {}

    private static final class EmployeeAccumulator {
        private BigDecimal approvedTotalDays = BigDecimal.ZERO;
        private int approvedCount;
        private BigDecimal pendingDays = BigDecimal.ZERO;
        private int pendingCount;
        private final Map<String, BigDecimal> daysByType = new HashMap<>();
    }
}
