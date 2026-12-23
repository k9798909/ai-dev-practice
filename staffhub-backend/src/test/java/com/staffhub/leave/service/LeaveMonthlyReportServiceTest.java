package com.staffhub.leave.service;

import com.staffhub.audit.dto.AuditLogCommand;
import com.staffhub.audit.enums.AuditAction;
import com.staffhub.audit.enums.AuditModule;
import com.staffhub.audit.service.AuditLogService;
import com.staffhub.department.entity.Department;
import com.staffhub.department.enums.DepartmentStatus;
import com.staffhub.department.enums.DepartmentUnitType;
import com.staffhub.department.mapper.DepartmentMapper;
import com.staffhub.employee.dto.EmployeeListItemResponse;
import com.staffhub.employee.enums.EmploymentStatus;
import com.staffhub.employee.mapper.EmployeeMapper;
import com.staffhub.leave.dto.LeaveMonthlyReportQueryRequest;
import com.staffhub.leave.dto.LeaveMonthlyReportResponse;
import com.staffhub.leave.entity.LeaveRequest;
import com.staffhub.leave.enums.LeavePeriod;
import com.staffhub.leave.enums.LeaveReportAttendanceFilter;
import com.staffhub.leave.enums.LeaveStatus;
import com.staffhub.leave.mapper.LeaveRequestMapper;
import com.staffhub.system.entity.SysParamRecord;
import com.staffhub.system.mapper.SysParamMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeaveMonthlyReportServiceTest {

    @Mock
    private LeaveRequestMapper leaveRequestMapper;

    @Mock
    private EmployeeMapper employeeMapper;

    @Mock
    private DepartmentMapper departmentMapper;

    @Mock
    private SysParamMapper sysParamMapper;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private LeaveMonthlyReportService service;

    @Test
    @DisplayName("月報聚合：跨月拆分、分離已核准與待審中、納入當月有請假之已離職員工並計算 KPI")
    void aggregatesCrossMonthAndSeparatesStatuses() {
        SysParamRecord annual = SysParamRecord.builder()
                .groupCode("leave_type").paramKey("ANNUAL").paramLabel("特休").sortOrder(10).enabled(true).build();
        SysParamRecord sick = SysParamRecord.builder()
                .groupCode("leave_type").paramKey("SICK").paramLabel("病假").sortOrder(20).enabled(true).build();
        when(sysParamMapper.findEnabledByGroupCodes(List.of("leave_type"))).thenReturn(List.of(annual, sick));

        // Emp 1: 跨月特休 2026-11-30 (FULL) ~ 2026-12-02 (AM) -> 12月計 1.5 天；另有待審病假 12/03 (AM) -> 0.5 天
        LeaveRequest crossMonth = LeaveRequest.builder()
                .id(1L).employeeId(10L).leaveType("ANNUAL").status(LeaveStatus.APPROVED)
                .startDate(LocalDate.of(2026, 11, 30)).startPeriod(LeavePeriod.FULL)
                .endDate(LocalDate.of(2026, 12, 2)).endPeriod(LeavePeriod.AM)
                .totalDays(new BigDecimal("2.5")).build();
        LeaveRequest pendingSick = LeaveRequest.builder()
                .id(2L).employeeId(10L).leaveType("SICK").status(LeaveStatus.PENDING)
                .startDate(LocalDate.of(2026, 12, 3)).startPeriod(LeavePeriod.AM)
                .endDate(LocalDate.of(2026, 12, 3)).endPeriod(LeavePeriod.AM)
                .totalDays(new BigDecimal("0.5")).build();
        // Emp 3 (已離職): 12月仍有核准病假 1.0 天，應被納入
        LeaveRequest resignedLeave = LeaveRequest.builder()
                .id(3L).employeeId(30L).leaveType("SICK").status(LeaveStatus.APPROVED)
                .startDate(LocalDate.of(2026, 12, 7)).startPeriod(LeavePeriod.FULL)
                .endDate(LocalDate.of(2026, 12, 7)).endPeriod(LeavePeriod.FULL)
                .totalDays(new BigDecimal("1.0")).build();

        when(leaveRequestMapper.findOverlappingActiveForReport(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(List.of(crossMonth, pendingSick, resignedLeave));

        EmployeeListItemResponse emp1 = employee(10L, "E001", "王小明", 100L, "研發處", EmploymentStatus.ACTIVE);
        EmployeeListItemResponse emp2 = employee(20L, "E002", "李小華", 100L, "研發處", EmploymentStatus.ACTIVE);
        EmployeeListItemResponse emp3 = employee(30L, "E003", "陳離職", 100L, "研發處", EmploymentStatus.RESIGNED);
        when(employeeMapper.findForLeaveMonthlyReport(Set.of(), null, Set.of(10L, 30L)))
                .thenReturn(List.of(emp1, emp2, emp3));

        // 篩選 NO_LEAVE：列表只回傳李小華，但 KPI 仍反映全體 3 人（2 人有請假、1 人無請假）
        LeaveMonthlyReportResponse res = service.getMonthlyReport(
                new LeaveMonthlyReportQueryRequest("2026-12", null, null, LeaveReportAttendanceFilter.NO_LEAVE, 1, 20));

        assertThat(res.summary().month()).isEqualTo("2026-12");
        assertThat(res.summary().totalEmployees()).isEqualTo(3);
        assertThat(res.summary().employeesWithLeave()).isEqualTo(2);
        assertThat(res.summary().employeesWithoutLeave()).isEqualTo(1);
        assertThat(res.summary().totalApprovedDays()).isEqualByComparingTo("2.5");
        assertThat(res.summary().totalPendingDays()).isEqualByComparingTo("0.5");
        assertThat(res.total()).isEqualTo(1);
        assertThat(res.items().get(0).employeeNo()).isEqualTo("E002");
        assertThat(res.items().get(0).approvedTotalDays()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("CSV 匯出：包含 UTF-8 BOM、防範公式注入並寫入 EXPORT 稽核日誌")
    void exportCsvAddsBomEscapesFormulasAndRecordsAudit() {
        SysParamRecord annual = SysParamRecord.builder()
                .groupCode("leave_type").paramKey("ANNUAL").paramLabel("特休").sortOrder(10).enabled(true).build();
        when(sysParamMapper.findEnabledByGroupCodes(List.of("leave_type"))).thenReturn(List.of(annual));
        when(leaveRequestMapper.findOverlappingActiveForReport(any(), any())).thenReturn(List.of());

        Department dept = Department.builder()
                .id(10L).code("HQ").name("總公司").unitType(DepartmentUnitType.COMPANY).status(DepartmentStatus.ACTIVE).build();
        when(departmentMapper.findAll()).thenReturn(List.of(dept));

        EmployeeListItemResponse emp = employee(10L, "E001", "=SUM(A1)", 10L, "總公司", EmploymentStatus.ACTIVE);
        when(employeeMapper.findForLeaveMonthlyReport(eq(Set.of(10L)), isNull(), eq(Set.of())))
                .thenReturn(List.of(emp));

        LeaveMonthlyReportService.ExportedCsv exported = service.exportMonthlyReportCsv(
                new LeaveMonthlyReportQueryRequest("2026-12", 10L, null, LeaveReportAttendanceFilter.ALL, 1, 20));

        assertThat(exported.filename()).isEqualTo("leave-monthly-report-2026-12.csv");
        String content = new String(exported.content(), StandardCharsets.UTF_8);
        assertThat(content).startsWith("\uFEFF工號,姓名,部門,在職狀態,已核准總天數,已核准筆數,特休(天),待審中天數,待審中筆數");
        assertThat(content).contains("'=SUM(A1)");

        ArgumentCaptor<AuditLogCommand> captor = ArgumentCaptor.forClass(AuditLogCommand.class);
        verify(auditLogService).record(captor.capture());
        assertThat(captor.getValue().module()).isEqualTo(AuditModule.LEAVE);
        assertThat(captor.getValue().action()).isEqualTo(AuditAction.EXPORT);
        assertThat(captor.getValue().targetLabel()).isEqualTo("2026-12");
    }

    @Test
    @DisplayName("CSV 轉義：公式開頭與含逗號雙引號字元皆正確處理")
    void escapeCsvCellProtectsAgainstFormulaInjection() {
        assertThat(LeaveMonthlyReportService.escapeCsvCell("=1+1")).isEqualTo("'=1+1");
        assertThat(LeaveMonthlyReportService.escapeCsvCell("+123")).isEqualTo("'+123");
        assertThat(LeaveMonthlyReportService.escapeCsvCell("-123")).isEqualTo("'-123");
        assertThat(LeaveMonthlyReportService.escapeCsvCell("@cmd")).isEqualTo("'@cmd");
        assertThat(LeaveMonthlyReportService.escapeCsvCell("研發處, \"A\" 組")).isEqualTo("\"研發處, \"\"A\"\" 組\"");
    }

    private EmployeeListItemResponse employee(
            Long id, String no, String name, Long deptId, String deptName, EmploymentStatus status) {
        return new EmployeeListItemResponse(
                id,
                no,
                id,
                no.toLowerCase(),
                deptId,
                "D" + deptId,
                deptName,
                name,
                no.toLowerCase() + "@staffhub.local",
                null,
                "員工",
                status,
                LocalDate.of(2024, 1, 1),
                null,
                1L,
                LocalDateTime.now());
    }
}
