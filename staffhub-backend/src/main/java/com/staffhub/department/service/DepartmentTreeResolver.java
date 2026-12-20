package com.staffhub.department.service;

import com.staffhub.common.exception.BusinessException;
import com.staffhub.department.dto.DepartmentTreeNodeResponse;
import com.staffhub.department.entity.Department;
import com.staffhub.department.enums.DepartmentUnitType;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 組織部門樹純 Java 領域計算工具（不依賴 Spring 或資料庫，支援毫秒級單元測試）。
 *
 * <p>集中封裝單次查表組樹（依 {@code code ASC, id ASC} 穩定排序、孤兒節點防護與 {@code visited} 防環）、
 * 搬移防環子孫檢核，以及嚴格三層階層（{@code COMPANY → DIVISION → TEAM}）規則驗證。
 */
public class DepartmentTreeResolver {

    private static final Comparator<Department> STABLE_ORDER = Comparator.comparing(
                    Department::getCode, Comparator.nullsLast(String::compareTo))
            .thenComparing(Department::getId, Comparator.nullsLast(Long::compareTo));

    /**
     * 將平面組織單位清單組裝為階層樹狀結構，並確保每一層級皆依 {@code code ASC, id ASC} 穩定排序。
     *
     * <p>若遇到上層節點不在清單中的孤兒節點，將安全掛載至頂層清單而不遺失資料；
     * 若資料存在異常循環參照，透過 {@code visited} 集合中斷遞迴以防範 {@link StackOverflowError}。
     *
     * @param flatList 資料庫單次查回之平面組織單位清單
     * @return 不可變的頂層樹節點清單
     */
    public List<DepartmentTreeNodeResponse> buildTree(List<Department> flatList) {
        if (flatList == null || flatList.isEmpty()) {
            return List.of();
        }

        List<Department> sorted = new ArrayList<>(flatList);
        sorted.sort(STABLE_ORDER);

        Map<Long, Department> nodeById = new HashMap<>(sorted.size());
        for (Department dept : sorted) {
            if (dept != null && dept.getId() != null) {
                nodeById.put(dept.getId(), dept);
            }
        }

        Map<Long, List<Department>> childrenByParentId = new HashMap<>();
        List<Department> roots = new ArrayList<>();
        for (Department dept : sorted) {
            if (dept == null || dept.getId() == null) {
                continue;
            }
            Long parentId = dept.getParentId();
            // 無上層或上層不存在於目前清單中（例如孤兒節點）時，安全歸入頂層
            if (parentId == null || !nodeById.containsKey(parentId)) {
                roots.add(dept);
            } else {
                childrenByParentId
                        .computeIfAbsent(parentId, k -> new ArrayList<>())
                        .add(dept);
            }
        }

        Set<Long> visited = new HashSet<>(nodeById.size());
        List<DepartmentTreeNodeResponse> result = new ArrayList<>(roots.size());
        for (Department root : roots) {
            DepartmentTreeNodeResponse node = expandNode(root, childrenByParentId, visited);
            if (node != null) {
                result.add(node);
            }
        }
        return List.copyOf(result);
    }

    /**
     * 檢查 {@code targetParentId} 是否為 {@code sourceId} 本身或其任一下層子孫節點（搬移防環檢核）。
     *
     * @param flatList       目前系統中所有組織單位平面清單
     * @param sourceId       待搬移的組織單位 ID
     * @param targetParentId 預計搬移目標之上層單位 ID
     * @return 若目標上層為自身或自身子孫回傳 {@code true}，否則回傳 {@code false}
     */
    public boolean isDescendantOrSelf(List<Department> flatList, Long sourceId, Long targetParentId) {
        if (sourceId == null || targetParentId == null) {
            return false;
        }
        if (sourceId.equals(targetParentId)) {
            return true;
        }
        if (flatList == null || flatList.isEmpty()) {
            return false;
        }

        Map<Long, Long> parentById = new HashMap<>(flatList.size());
        for (Department dept : flatList) {
            if (dept != null && dept.getId() != null) {
                parentById.put(dept.getId(), dept.getParentId());
            }
        }

        Set<Long> visited = new HashSet<>();
        Long cursor = targetParentId;
        while (cursor != null && visited.add(cursor)) {
            if (sourceId.equals(cursor)) {
                return true;
            }
            cursor = parentById.get(cursor);
        }
        return false;
    }

    /**
     * 驗證子節點與父節點的組織層級配對是否符合嚴格三層規範（{@code COMPANY → DIVISION → TEAM}）。
     *
     * @param childType  子組織層級
     * @param parentType 上層組織層級（最上層 {@code COMPANY} 時須為 {@code null}）
     * @throws BusinessException 違反三層階層配對規則時拋出
     */
    public void validateHierarchy(DepartmentUnitType childType, DepartmentUnitType parentType) {
        if (childType == null) {
            throw new BusinessException("組織層級不可為空");
        }
        switch (childType) {
            case COMPANY -> {
                if (parentType != null) {
                    throw new BusinessException("公司（COMPANY）為最上層組織，不可指定上層單位");
                }
            }
            case DIVISION -> {
                if (parentType != DepartmentUnitType.COMPANY) {
                    throw new BusinessException("處（DIVISION）的上層單位必須為公司（COMPANY）");
                }
            }
            case TEAM -> {
                if (parentType != DepartmentUnitType.DIVISION) {
                    throw new BusinessException("組（TEAM）的上層單位必須為處（DIVISION）");
                }
            }
        }
    }

    /**
     * 收集指定起點部門集合及其所有下層子孫部門 ID（支援防環與重複起點去重，用於階層 Data Scope 計算與部門篩選）。
     *
     * @param flatList 資料庫單次查回之平面組織單位清單
     * @param rootIds  起點部門 ID 集合
     * @return 包含起點與所有子孫部門 ID 之不可變集合
     */
    public Set<Long> collectSelfAndDescendantIds(List<Department> flatList, Collection<Long> rootIds) {
        if (rootIds == null || rootIds.isEmpty()) {
            return Set.of();
        }
        Map<Long, List<Long>> childIdsByParentId = new HashMap<>();
        if (flatList != null) {
            for (Department dept : flatList) {
                if (dept != null && dept.getId() != null && dept.getParentId() != null) {
                    childIdsByParentId
                            .computeIfAbsent(dept.getParentId(), k -> new ArrayList<>())
                            .add(dept.getId());
                }
            }
        }

        Set<Long> collected = new HashSet<>();
        ArrayList<Long> queue = new ArrayList<>();
        for (Long rootId : rootIds) {
            if (rootId != null && collected.add(rootId)) {
                queue.add(rootId);
            }
        }

        // BFS 展開子孫並以 collected 集合充當 visited 防環守衛
        int index = 0;
        while (index < queue.size()) {
            Long currentId = queue.get(index++);
            List<Long> childIds = childIdsByParentId.get(currentId);
            if (childIds == null || childIds.isEmpty()) {
                continue;
            }
            for (Long childId : childIds) {
                if (childId != null && collected.add(childId)) {
                    queue.add(childId);
                }
            }
        }
        return Set.copyOf(collected);
    }

    private DepartmentTreeNodeResponse expandNode(
            Department current, Map<Long, List<Department>> childrenByParentId, Set<Long> visited) {
        // 防環守衛：已展開過的節點直接跳過，杜絕異常循環資料導致無窮遞迴
        if (!visited.add(current.getId())) {
            return null;
        }
        List<Department> directChildren = childrenByParentId.get(current.getId());
        if (directChildren == null || directChildren.isEmpty()) {
            return DepartmentTreeNodeResponse.from(current, List.of());
        }
        List<DepartmentTreeNodeResponse> childNodes = new ArrayList<>(directChildren.size());
        for (Department child : directChildren) {
            DepartmentTreeNodeResponse childNode = expandNode(child, childrenByParentId, visited);
            if (childNode != null) {
                childNodes.add(childNode);
            }
        }
        return DepartmentTreeNodeResponse.from(current, childNodes);
    }
}
