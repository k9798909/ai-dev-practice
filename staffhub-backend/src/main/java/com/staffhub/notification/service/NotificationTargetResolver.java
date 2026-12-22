package com.staffhub.notification.service;

import com.staffhub.department.entity.Department;
import com.staffhub.department.mapper.DepartmentManagerMapper;
import com.staffhub.department.mapper.DepartmentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 站內通知接收者解析器（對應 Spec-011）。
 *
 * <p>採用「直屬優先＋向上遞補」策略：從指定部門開始尋找在職且帳號啟用的有效主管（排除申請人本人）；
 * 若該層無有效主管，則沿部門樹 {@code parent_id} 逐層向上尋找最近一層有主管之單位，找到即停止。
 */
@Component
@RequiredArgsConstructor
public class NotificationTargetResolver {

    private final DepartmentMapper departmentMapper;
    private final DepartmentManagerMapper departmentManagerMapper;

    /**
     * 解析指定部門之審核通知接收者（帳號 ID 清單）。
     *
     * @param departmentId  申請人所屬部門 ID
     * @param excludeUserId 須排除之申請人帳號 ID（避免自審提醒，可為 {@code null}）
     * @return 最近一層有效主管之 {@code users.id} 清單（無符合時回傳空清單）
     */
    public List<Long> resolveDepartmentApproverUserIds(Long departmentId, Long excludeUserId) {
        if (departmentId == null) {
            return List.of();
        }
        List<Department> allDepartments = departmentMapper.findAll();
        Map<Long, Department> departmentMap = new HashMap<>(allDepartments.size());
        for (Department dept : allDepartments) {
            departmentMap.put(dept.getId(), dept);
        }

        Set<Long> visited = new HashSet<>();
        Long currentDeptId = departmentId;
        while (currentDeptId != null && visited.add(currentDeptId)) {
            List<Long> managerUserIds = departmentManagerMapper.findActiveManagerUserIdsByDepartmentId(currentDeptId);
            List<Long> filtered = managerUserIds == null
                    ? List.of()
                    : managerUserIds.stream()
                            .filter(id -> id != null && !id.equals(excludeUserId))
                            .distinct()
                            .toList();
            if (!filtered.isEmpty()) {
                return filtered;
            }
            Department currentDept = departmentMap.get(currentDeptId);
            currentDeptId = currentDept == null ? null : currentDept.getParentId();
        }
        return List.of();
    }
}
