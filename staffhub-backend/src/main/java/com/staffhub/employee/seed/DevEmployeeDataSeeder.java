package com.staffhub.employee.seed;

import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.mapper.UserMapper;
import com.staffhub.department.entity.Department;
import com.staffhub.department.entity.DepartmentManager;
import com.staffhub.department.enums.ManagerType;
import com.staffhub.department.mapper.DepartmentManagerMapper;
import com.staffhub.department.mapper.DepartmentMapper;
import com.staffhub.employee.entity.Employee;
import com.staffhub.employee.enums.EmploymentStatus;
import com.staffhub.employee.mapper.EmployeeMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Optional;

/**
 * 本機開發環境專屬（{@code dev} Profile）範例員工與多主管指派種子初始化器（對應 Spec-004 AC-7）。
 *
 * <p>冪等建立範例員工並綁定既有開發帳號（{@code boss}／{@code hr-manager}／{@code hr-staff}／{@code it-admin}／
 * {@code manager}／{@code employee}／{@code super}），同時示範總公司正／副老闆、人資處處長、研發處組長等多主管指派關係。
 * 資訊系統管理員（{@code it-admin}）與人資專員（{@code hr-staff}）不掛載任何組織主管，落實職責分離。
 */
@Slf4j
@Component
@Profile("dev")
@Order(Ordered.LOWEST_PRECEDENCE)
@RequiredArgsConstructor
public class DevEmployeeDataSeeder implements ApplicationRunner {

    private final EmployeeMapper employeeMapper;
    private final DepartmentMapper departmentMapper;
    private final DepartmentManagerMapper departmentManagerMapper;
    private final UserMapper userMapper;

    /**
     * 於本機開發環境啟動後冪等建立範例員工主檔與主管指派。
     *
     * @param args 應用程式啟動參數
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Optional<Department> hq = departmentMapper.findByCode("HQ");
        Optional<Department> hrDiv = departmentMapper.findByCode("HR-DIV");
        Optional<Department> rdDiv = departmentMapper.findByCode("RD-DIV");
        Optional<Department> rdBe = departmentMapper.findByCode("RD-BE");
        if (hq.isEmpty() || hrDiv.isEmpty() || rdDiv.isEmpty() || rdBe.isEmpty()) {
            log.debug("DevEmployeeDataSeeder skipped: required default departments are not present");
            return;
        }

        int createdEmployees = 0;

        SeedEmployee bossEmp = seedEmployeeIfAbsent(
                "EMP-20260101-0001", "boss", hq.get().getId(), "林志豪", "ceo@staffhub.local", "02-2345-1001", "老闆", LocalDate.of(2024, 1, 2));
        if (bossEmp.created()) {
            createdEmployees++;
        }

        SeedEmployee vpEmp = seedEmployeeIfAbsent(
                "EMP-20260101-0002", null, hq.get().getId(), "陳美玲", "vp@staffhub.local", "02-2345-1002", "副老闆", LocalDate.of(2024, 2, 1));
        if (vpEmp.created()) {
            createdEmployees++;
        }

        SeedEmployee hrManagerEmp = seedEmployeeIfAbsent(
                "EMP-20260101-0003", "hr-manager", hrDiv.get().getId(), "王雅婷", "hr@staffhub.local", "02-2345-2001", "處長", LocalDate.of(2024, 3, 15));
        if (hrManagerEmp.created()) {
            createdEmployees++;
        }

        SeedEmployee managerEmp = seedEmployeeIfAbsent(
                "EMP-20260101-0004", "manager", rdDiv.get().getId(), "張家瑋", "rd.lead@staffhub.local", "02-2345-3001", "組長", LocalDate.of(2024, 5, 1));
        if (managerEmp.created()) {
            createdEmployees++;
        }

        SeedEmployee memberEmp = seedEmployeeIfAbsent(
                "EMP-20260101-0005", "employee", rdBe.get().getId(), "李冠宇", "member@staffhub.local", "02-2345-3101", "組員", LocalDate.of(2025, 1, 10));
        if (memberEmp.created()) {
            createdEmployees++;
        }

        SeedEmployee hrStaffEmp = seedEmployeeIfAbsent(
                "EMP-20260101-0006", "hr-staff", hrDiv.get().getId(), "周怡君", "hr.staff@staffhub.local", "02-2345-2002", "人資專員", LocalDate.of(2025, 2, 1));
        if (hrStaffEmp.created()) {
            createdEmployees++;
        }

        SeedEmployee itAdminEmp = seedEmployeeIfAbsent(
                "EMP-20260101-0007", "it-admin", hq.get().getId(), "吳承翰", "it.admin@staffhub.local", "02-2345-1003", "資訊系統管理員", LocalDate.of(2024, 4, 1));
        if (itAdminEmp.created()) {
            createdEmployees++;
        }

        SeedEmployee superEmp = seedEmployeeIfAbsent(
                "EMP-20260101-0008", "super", hq.get().getId(), "測試全權限", "super@staffhub.local", "02-2345-9999", "測試管理員", LocalDate.of(2024, 1, 1));
        if (superEmp.created()) {
            createdEmployees++;
        }

        int createdManagers = 0;
        if (seedManagerIfAbsent(hq.get().getId(), bossEmp.employee().getId(), ManagerType.PRIMARY)) {
            createdManagers++;
        }
        if (seedManagerIfAbsent(hq.get().getId(), vpEmp.employee().getId(), ManagerType.DEPUTY)) {
            createdManagers++;
        }
        if (seedManagerIfAbsent(hq.get().getId(), superEmp.employee().getId(), ManagerType.DEPUTY)) {
            createdManagers++;
        }
        if (seedManagerIfAbsent(hrDiv.get().getId(), hrManagerEmp.employee().getId(), ManagerType.PRIMARY)) {
            createdManagers++;
        }
        if (seedManagerIfAbsent(rdBe.get().getId(), managerEmp.employee().getId(), ManagerType.PRIMARY)) {
            createdManagers++;
        }

        if (createdEmployees > 0 || createdManagers > 0) {
            log.info(
                    "DevEmployeeDataSeeder initialized {} employee(s) and {} department manager assignment(s)",
                    createdEmployees,
                    createdManagers);
        }
    }

    private SeedEmployee seedEmployeeIfAbsent(
            String employeeNo,
            String username,
            Long departmentId,
            String fullName,
            String email,
            String phone,
            String jobTitle,
            LocalDate hireDate) {
        return employeeMapper
                .findByEmployeeNo(employeeNo)
                .map(existing -> new SeedEmployee(existing, false))
                .orElseGet(() -> {
                    Long userId = null;
                    if (username != null) {
                        userId = userMapper.findByUsername(username).map(UserRecord::getId).orElse(null);
                        if (userId != null && employeeMapper.findByUserId(userId).isPresent()) {
                            userId = null;
                        }
                    }
                    Employee toInsert = Employee.builder()
                            .employeeNo(employeeNo)
                            .userId(userId)
                            .departmentId(departmentId)
                            .fullName(fullName)
                            .email(email)
                            .phone(phone)
                            .jobTitle(jobTitle)
                            .employmentStatus(EmploymentStatus.ACTIVE)
                            .hireDate(hireDate)
                            .build();
                    employeeMapper.insert(toInsert);
                    Employee created = employeeMapper
                            .findByEmployeeNo(employeeNo)
                            .orElseThrow(() -> new IllegalStateException("Failed to load seeded employee: " + employeeNo));
                    return new SeedEmployee(created, true);
                });
    }

    private boolean seedManagerIfAbsent(Long departmentId, Long employeeId, ManagerType managerType) {
        if (departmentManagerMapper.findByDepartmentIdAndEmployeeId(departmentId, employeeId).isPresent()) {
            return false;
        }
        DepartmentManager manager = DepartmentManager.builder()
                .departmentId(departmentId)
                .employeeId(employeeId)
                .managerType(managerType)
                .build();
        departmentManagerMapper.insert(manager);
        return true;
    }

    private record SeedEmployee(Employee employee, boolean created) {
    }
}
