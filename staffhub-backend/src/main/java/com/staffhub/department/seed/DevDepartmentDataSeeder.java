package com.staffhub.department.seed;

import com.staffhub.department.entity.Department;
import com.staffhub.department.enums.DepartmentStatus;
import com.staffhub.department.enums.DepartmentUnitType;
import com.staffhub.department.mapper.DepartmentMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 本機開發環境專屬（{@code dev} Profile）範例組織樹種子初始化器（對應 Spec-003 AC-7）。
 *
 * <p>於 {@code dev} 環境啟動時冪等建立範例三層組織架構：
 * 總公司（{@code HQ}）→ 人資處（{@code HR-DIV}：招募組 {@code HR-REC}、薪酬組 {@code HR-COMP}）、
 * 研發處（{@code RD-DIV}：後端組 {@code RD-BE}、前端組 {@code RD-FE}）；若代碼已存在則安全略過且不覆寫。
 */
@Slf4j
@Component
@Profile("dev")
@RequiredArgsConstructor
public class DevDepartmentDataSeeder implements ApplicationRunner {

    private final DepartmentMapper departmentMapper;

    /**
     * 於本機開發環境啟動完成後冪等建立範例組織樹。
     *
     * @param args 應用程式啟動參數
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int createdCount = 0;

        SeedResult hq = seedIfAbsent("HQ", "總公司", DepartmentUnitType.COMPANY, null);
        if (hq.created()) {
            createdCount++;
        }

        SeedResult hrDiv = seedIfAbsent("HR-DIV", "人資處", DepartmentUnitType.DIVISION, hq.department().getId());
        if (hrDiv.created()) {
            createdCount++;
        }
        if (seedIfAbsent("HR-REC", "招募組", DepartmentUnitType.TEAM, hrDiv.department().getId()).created()) {
            createdCount++;
        }
        if (seedIfAbsent("HR-COMP", "薪酬組", DepartmentUnitType.TEAM, hrDiv.department().getId()).created()) {
            createdCount++;
        }

        SeedResult rdDiv = seedIfAbsent("RD-DIV", "研發處", DepartmentUnitType.DIVISION, hq.department().getId());
        if (rdDiv.created()) {
            createdCount++;
        }
        if (seedIfAbsent("RD-BE", "後端組", DepartmentUnitType.TEAM, rdDiv.department().getId()).created()) {
            createdCount++;
        }
        if (seedIfAbsent("RD-FE", "前端組", DepartmentUnitType.TEAM, rdDiv.department().getId()).created()) {
            createdCount++;
        }

        if (createdCount > 0) {
            log.info("DevDepartmentDataSeeder initialized {} default local development department(s)", createdCount);
        } else {
            log.debug("DevDepartmentDataSeeder skipped: all default development departments already exist");
        }
    }

    private SeedResult seedIfAbsent(String code, String name, DepartmentUnitType unitType, Long parentId) {
        return departmentMapper
                .findByCode(code)
                .map(existing -> new SeedResult(existing, false))
                .orElseGet(() -> {
                    Department toInsert = Department.builder()
                            .code(code)
                            .name(name)
                            .unitType(unitType)
                            .parentId(parentId)
                            .status(DepartmentStatus.ACTIVE)
                            .build();
                    departmentMapper.insert(toInsert);
                    Department created = departmentMapper
                            .findByCode(code)
                            .orElseThrow(() -> new IllegalStateException("Failed to load newly seeded department: " + code));
                    return new SeedResult(created, true);
                });
    }

    private record SeedResult(Department department, boolean created) {
    }
}
