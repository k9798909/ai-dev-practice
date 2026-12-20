package com.staffhub.department.service;

import com.staffhub.common.exception.BusinessException;
import com.staffhub.department.dto.DepartmentTreeNodeResponse;
import com.staffhub.department.entity.Department;
import com.staffhub.department.enums.DepartmentStatus;
import com.staffhub.department.enums.DepartmentUnitType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link DepartmentTreeResolver} 純 Java 領域單元測試（毫秒級、無 Spring 與資料庫相依）。
 *
 * <p>涵蓋三層正常組樹、{@code code ASC, id ASC} 穩定排序、孤兒節點防護、循環參照防環、
 * 子孫搬移防環檢核與嚴格三層階層配對驗證。
 */
@DisplayName("DepartmentTreeResolver 組織樹領域工具單元測試")
class DepartmentTreeResolverTest {

    private final DepartmentTreeResolver resolver = new DepartmentTreeResolver();

    @Test
    @DisplayName("Given 多公司與三層平面清單 When 組樹 Then 正確巢狀組裝並依 code ASC, id ASC 穩定排序")
    void buildTree_assemblesNestedTreeAndSortsByCodeThenId() {
        Department subCompany = dept(20L, "SUB", "分公司", DepartmentUnitType.COMPANY, null);
        Department hq = dept(1L, "HQ", "總公司", DepartmentUnitType.COMPANY, null);
        Department rdDiv = dept(3L, "RD-DIV", "研發處", DepartmentUnitType.DIVISION, 1L);
        Department hrDiv = dept(2L, "HR-DIV", "人資處", DepartmentUnitType.DIVISION, 1L);
        Department rdFe = dept(5L, "RD-FE", "前端組", DepartmentUnitType.TEAM, 3L);
        Department rdBe = dept(4L, "RD-BE", "後端組", DepartmentUnitType.TEAM, 3L);
        Department sameCodeLater = dept(9L, "HR-REC", "招募組B", DepartmentUnitType.TEAM, 2L);
        Department sameCodeEarlier = dept(8L, "HR-REC", "招募組A", DepartmentUnitType.TEAM, 2L);

        List<DepartmentTreeNodeResponse> roots = resolver.buildTree(
                List.of(subCompany, rdFe, rdDiv, sameCodeLater, hq, hrDiv, rdBe, sameCodeEarlier));

        assertEquals(2, roots.size());
        assertEquals("HQ", roots.get(0).code());
        assertEquals("SUB", roots.get(1).code());

        List<DepartmentTreeNodeResponse> hqChildren = roots.get(0).children();
        assertEquals(2, hqChildren.size());
        assertEquals("HR-DIV", hqChildren.get(0).code());
        assertEquals("RD-DIV", hqChildren.get(1).code());

        // 同 code 時以 id ASC 穩定排序
        List<DepartmentTreeNodeResponse> hrTeams = hqChildren.get(0).children();
        assertEquals(2, hrTeams.size());
        assertEquals(8L, hrTeams.get(0).id());
        assertEquals(9L, hrTeams.get(1).id());

        List<DepartmentTreeNodeResponse> rdTeams = hqChildren.get(1).children();
        assertEquals(2, rdTeams.size());
        assertEquals("RD-BE", rdTeams.get(0).code());
        assertEquals("RD-FE", rdTeams.get(1).code());
    }

    @Test
    @DisplayName("Given 空清單或 null When 組樹 Then 回傳空清單")
    void buildTree_returnsEmptyListForNullOrEmptyInput() {
        assertTrue(resolver.buildTree(null).isEmpty());
        assertTrue(resolver.buildTree(List.of()).isEmpty());
    }

    @Test
    @DisplayName("Given 上層節點缺席的孤兒節點 When 組樹 Then 安全掛載至頂層不遺失資料")
    void buildTree_promotesOrphanNodeToRootSafely() {
        Department orphanDivision = dept(10L, "ORPHAN-DIV", "孤兒處", DepartmentUnitType.DIVISION, 999L);
        Department childTeam = dept(11L, "ORPHAN-TEAM", "孤兒組", DepartmentUnitType.TEAM, 10L);

        List<DepartmentTreeNodeResponse> roots = resolver.buildTree(List.of(childTeam, orphanDivision));

        assertEquals(1, roots.size());
        assertEquals(10L, roots.get(0).id());
        assertEquals(1, roots.get(0).children().size());
        assertEquals(11L, roots.get(0).children().get(0).id());
    }

    @Test
    @DisplayName("Given 含異常循環參照之平面資料 When 組樹 Then 透過 visited 防環安全結束且不溢位")
    void buildTree_preventsInfiniteRecursionOnCyclicData() {
        Department root = dept(1L, "HQ", "總公司", DepartmentUnitType.COMPANY, null);
        Department nodeA = dept(2L, "DIV-A", "處A", DepartmentUnitType.DIVISION, 1L);
        Department nodeB = dept(3L, "TEAM-B", "組B", DepartmentUnitType.TEAM, 2L);
        // 模擬異常資料庫髒資料：純雙節點互指形成環
        Department cycleX = dept(100L, "CYC-X", "環X", DepartmentUnitType.DIVISION, 101L);
        Department cycleY = dept(101L, "CYC-Y", "環Y", DepartmentUnitType.DIVISION, 100L);

        List<DepartmentTreeNodeResponse> roots =
                assertDoesNotThrow(() -> resolver.buildTree(List.of(root, nodeA, nodeB, cycleX, cycleY)));

        assertEquals(1, roots.size());
        assertEquals("HQ", roots.get(0).code());
        assertEquals(1, roots.get(0).children().size());
        assertEquals("DIV-A", roots.get(0).children().get(0).code());
    }

    @Test
    @DisplayName("Given 階層與循環資料 When 檢核 isDescendantOrSelf Then 正確判斷自身、子孫、非子孫並防環")
    void isDescendantOrSelf_detectsSelfDescendantsAndGuardsCycles() {
        Department hq = dept(1L, "HQ", "總公司", DepartmentUnitType.COMPANY, null);
        Department hrDiv = dept(2L, "HR-DIV", "人資處", DepartmentUnitType.DIVISION, 1L);
        Department hrRec = dept(3L, "HR-REC", "招募組", DepartmentUnitType.TEAM, 2L);
        Department rdDiv = dept(4L, "RD-DIV", "研發處", DepartmentUnitType.DIVISION, 1L);
        List<Department> all = List.of(hq, hrDiv, hrRec, rdDiv);

        assertTrue(resolver.isDescendantOrSelf(all, 2L, 2L));
        assertTrue(resolver.isDescendantOrSelf(all, 1L, 2L));
        assertTrue(resolver.isDescendantOrSelf(all, 1L, 3L));
        assertTrue(resolver.isDescendantOrSelf(all, 2L, 3L));
        assertFalse(resolver.isDescendantOrSelf(all, 2L, 1L));
        assertFalse(resolver.isDescendantOrSelf(all, 2L, 4L));
        assertFalse(resolver.isDescendantOrSelf(all, 2L, null));
        assertFalse(resolver.isDescendantOrSelf(all, null, 2L));

        // 異常循環鏈條中查詢非關聯節點應安全回傳 false 而非無窮迴圈
        Department cycleA = dept(50L, "CA", "A", DepartmentUnitType.DIVISION, 51L);
        Department cycleB = dept(51L, "CB", "B", DepartmentUnitType.DIVISION, 50L);
        assertFalse(resolver.isDescendantOrSelf(List.of(cycleA, cycleB), 1L, 50L));
    }

    @Test
    @DisplayName("Given 各類層級配對 When 執行 validateHierarchy Then 僅允許嚴格三層配對")
    void validateHierarchy_enforcesStrictThreeLevelRules() {
        assertDoesNotThrow(() -> resolver.validateHierarchy(DepartmentUnitType.COMPANY, null));
        assertDoesNotThrow(() -> resolver.validateHierarchy(DepartmentUnitType.DIVISION, DepartmentUnitType.COMPANY));
        assertDoesNotThrow(() -> resolver.validateHierarchy(DepartmentUnitType.TEAM, DepartmentUnitType.DIVISION));

        assertThrows(
                BusinessException.class,
                () -> resolver.validateHierarchy(DepartmentUnitType.COMPANY, DepartmentUnitType.COMPANY));
        assertThrows(BusinessException.class, () -> resolver.validateHierarchy(DepartmentUnitType.DIVISION, null));
        assertThrows(
                BusinessException.class,
                () -> resolver.validateHierarchy(DepartmentUnitType.DIVISION, DepartmentUnitType.DIVISION));
        assertThrows(
                BusinessException.class,
                () -> resolver.validateHierarchy(DepartmentUnitType.DIVISION, DepartmentUnitType.TEAM));
        assertThrows(BusinessException.class, () -> resolver.validateHierarchy(DepartmentUnitType.TEAM, null));
        assertThrows(
                BusinessException.class,
                () -> resolver.validateHierarchy(DepartmentUnitType.TEAM, DepartmentUnitType.COMPANY));
        assertThrows(
                BusinessException.class,
                () -> resolver.validateHierarchy(DepartmentUnitType.TEAM, DepartmentUnitType.TEAM));
    }

    @Test
    @DisplayName("Given 階層與循環資料 When 收集子孫 ID Then 正確展開去重並防環")
    void collectSelfAndDescendantIds_expandsSubtreeAndGuardsCycles() {
        Department hq = dept(1L, "HQ", "總公司", DepartmentUnitType.COMPANY, null);
        Department hrDiv = dept(2L, "HR-DIV", "人資處", DepartmentUnitType.DIVISION, 1L);
        Department hrRec = dept(3L, "HR-REC", "招募組", DepartmentUnitType.TEAM, 2L);
        Department rdDiv = dept(4L, "RD-DIV", "研發處", DepartmentUnitType.DIVISION, 1L);
        Department rdBe = dept(5L, "RD-BE", "後端組", DepartmentUnitType.TEAM, 4L);
        List<Department> all = List.of(hq, hrDiv, hrRec, rdDiv, rdBe);

        assertEquals(Set.of(1L, 2L, 3L, 4L, 5L), resolver.collectSelfAndDescendantIds(all, List.of(1L)));
        assertEquals(Set.of(2L, 3L, 4L, 5L), resolver.collectSelfAndDescendantIds(all, List.of(2L, 4L, 2L)));
        assertEquals(Set.of(3L), resolver.collectSelfAndDescendantIds(all, List.of(3L)));
        assertTrue(resolver.collectSelfAndDescendantIds(all, List.of()).isEmpty());
        assertTrue(resolver.collectSelfAndDescendantIds(all, null).isEmpty());

        Department cycleA = dept(50L, "CA", "A", DepartmentUnitType.DIVISION, 51L);
        Department cycleB = dept(51L, "CB", "B", DepartmentUnitType.DIVISION, 50L);
        assertEquals(
                Set.of(50L, 51L),
                assertDoesNotThrow(() -> resolver.collectSelfAndDescendantIds(List.of(cycleA, cycleB), List.of(50L))));
    }

    private Department dept(Long id, String code, String name, DepartmentUnitType type, Long parentId) {
        LocalDateTime now = LocalDateTime.of(2026, 12, 17, 14, 0);
        return new Department(id, code, name, type, parentId, DepartmentStatus.ACTIVE, 0L, now, now, null, null);
    }
}
