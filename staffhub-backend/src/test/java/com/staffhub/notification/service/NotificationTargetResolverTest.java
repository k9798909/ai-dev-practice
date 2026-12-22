package com.staffhub.notification.service;

import com.staffhub.department.entity.Department;
import com.staffhub.department.enums.DepartmentStatus;
import com.staffhub.department.enums.DepartmentUnitType;
import com.staffhub.department.mapper.DepartmentManagerMapper;
import com.staffhub.department.mapper.DepartmentMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("NotificationTargetResolver 接收者解析單元測試")
class NotificationTargetResolverTest {

    @Mock
    private DepartmentMapper departmentMapper;

    @Mock
    private DepartmentManagerMapper departmentManagerMapper;

    @InjectMocks
    private NotificationTargetResolver resolver;

    @Test
    @DisplayName("直屬部門有有效主管時應直接回傳並停止向上遞補")
    void shouldReturnDirectManagersAndStopClimbing() {
        when(departmentMapper.findAll()).thenReturn(List.of(
                dept(1L, null), dept(2L, 1L), dept(3L, 2L)));
        when(departmentManagerMapper.findActiveManagerUserIdsByDepartmentId(3L)).thenReturn(List.of(30L, 31L));

        List<Long> result = resolver.resolveDepartmentApproverUserIds(3L, 100L);

        assertEquals(List.of(30L, 31L), result);
        verify(departmentManagerMapper, never()).findActiveManagerUserIdsByDepartmentId(2L);
        verify(departmentManagerMapper, never()).findActiveManagerUserIdsByDepartmentId(1L);
    }

    @Test
    @DisplayName("直屬部門無主管時應向上遞補至最近一層且不重複通知 HQ")
    void shouldFallbackToNearestParentAndStopBeforeHq() {
        when(departmentMapper.findAll()).thenReturn(List.of(
                dept(1L, null), dept(2L, 1L), dept(3L, 2L)));
        when(departmentManagerMapper.findActiveManagerUserIdsByDepartmentId(3L)).thenReturn(List.of());
        when(departmentManagerMapper.findActiveManagerUserIdsByDepartmentId(2L)).thenReturn(List.of(20L));

        List<Long> result = resolver.resolveDepartmentApproverUserIds(3L, 100L);

        assertEquals(List.of(20L), result);
        verify(departmentManagerMapper, never()).findActiveManagerUserIdsByDepartmentId(1L);
    }

    @Test
    @DisplayName("直屬部門唯一主管是申請人本人時應排除本人並向上遞補")
    void shouldExcludeSelfAndClimbToParent() {
        when(departmentMapper.findAll()).thenReturn(List.of(
                dept(1L, null), dept(2L, 1L), dept(3L, 2L)));
        when(departmentManagerMapper.findActiveManagerUserIdsByDepartmentId(3L)).thenReturn(List.of(100L));
        when(departmentManagerMapper.findActiveManagerUserIdsByDepartmentId(2L)).thenReturn(List.of(20L));

        List<Long> result = resolver.resolveDepartmentApproverUserIds(3L, 100L);

        assertEquals(List.of(20L), result);
    }

    @Test
    @DisplayName("部門階層出現環路時應以 visited 防護避免無窮迴圈")
    void shouldGuardAgainstCycle() {
        when(departmentMapper.findAll()).thenReturn(List.of(dept(1L, 2L), dept(2L, 1L)));
        when(departmentManagerMapper.findActiveManagerUserIdsByDepartmentId(1L)).thenReturn(List.of());
        when(departmentManagerMapper.findActiveManagerUserIdsByDepartmentId(2L)).thenReturn(List.of());

        List<Long> result = resolver.resolveDepartmentApproverUserIds(1L, 999L);

        assertEquals(List.of(), result);
    }

    private static Department dept(Long id, Long parentId) {
        return Department.builder()
                .id(id)
                .code("D" + id)
                .name("Dept " + id)
                .unitType(parentId == null ? DepartmentUnitType.COMPANY : DepartmentUnitType.TEAM)
                .parentId(parentId)
                .status(DepartmentStatus.ACTIVE)
                .build();
    }
}
