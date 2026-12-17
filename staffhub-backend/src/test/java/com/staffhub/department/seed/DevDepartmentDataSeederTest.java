package com.staffhub.department.seed;

import com.staffhub.department.entity.Department;
import com.staffhub.department.enums.DepartmentStatus;
import com.staffhub.department.mapper.DepartmentMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link DevDepartmentDataSeeder} 單元測試。
 *
 * <p>驗證本機開發環境組織樹種子初始化器可冪等建立 7 筆範例三層組織單位，重複執行不會重複寫入。
 */
@DisplayName("DevDepartmentDataSeeder 開發環境組織種子單元測試")
class DevDepartmentDataSeederTest {

    private DepartmentMapper departmentMapper;
    private DevDepartmentDataSeeder seeder;

    @BeforeEach
    void setUp() {
        departmentMapper = mock(DepartmentMapper.class);
        seeder = new DevDepartmentDataSeeder(departmentMapper);
    }

    @Test
    @DisplayName("Given 空白組織表 When 連續執行兩次 run Then 僅第一次建立 7 筆範例組織並保持冪等")
    void run_createsDefaultDepartmentTreeOnceAndIsIdempotent() {
        Map<String, Department> stored = new HashMap<>();

        when(departmentMapper.findByCode(anyString()))
                .thenAnswer(inv -> Optional.ofNullable(stored.get(inv.getArgument(0))));
        when(departmentMapper.insert(any(Department.class)))
                .thenAnswer(inv -> {
                    Department input = inv.getArgument(0);
                    long id = stored.size() + 1L;
                    LocalDateTime now = LocalDateTime.now();
                    input.setId(id);
                    stored.put(
                            input.getCode(),
                            Department.builder()
                                    .id(id)
                                    .code(input.getCode())
                                    .name(input.getName())
                                    .unitType(input.getUnitType())
                                    .parentId(input.getParentId())
                                    .status(input.getStatus())
                                    .version(0L)
                                    .createdAt(now)
                                    .updatedAt(now)
                                    .build());
                    return 1;
                });

        seeder.run(new DefaultApplicationArguments());
        // 第二次執行應全部略過，確保冪等
        seeder.run(new DefaultApplicationArguments());

        verify(departmentMapper, times(7)).insert(any(Department.class));

        assertEquals(7, stored.size());
        assertEquals(DepartmentStatus.ACTIVE, stored.get("HQ").getStatus());
        assertNull(stored.get("HQ").getParentId());
        assertEquals(stored.get("HQ").getId(), stored.get("HR-DIV").getParentId());
        assertEquals(stored.get("HQ").getId(), stored.get("RD-DIV").getParentId());
        assertEquals(stored.get("HR-DIV").getId(), stored.get("HR-REC").getParentId());
        assertEquals(stored.get("HR-DIV").getId(), stored.get("HR-COMP").getParentId());
        assertEquals(stored.get("RD-DIV").getId(), stored.get("RD-BE").getParentId());
        assertEquals(stored.get("RD-DIV").getId(), stored.get("RD-FE").getParentId());
    }
}
