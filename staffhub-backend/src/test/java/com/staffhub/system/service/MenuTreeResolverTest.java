package com.staffhub.system.service;

import com.staffhub.common.exception.BusinessException;
import com.staffhub.system.dto.MenuTreeNodeResponse;
import com.staffhub.system.entity.SysMenuRecord;
import com.staffhub.system.enums.MenuType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link MenuTreeResolver} 純 Java 組樹、權限過濾、空目錄裁剪、防環與路徑驗證單元測試。
 */
@DisplayName("MenuTreeResolver 單元測試")
class MenuTreeResolverTest {

    private SysMenuRecord menu(
            Long id,
            Long parentId,
            String code,
            String title,
            String type,
            String path,
            String permissions,
            int sortOrder,
            boolean visible,
            boolean enabled) {
        return SysMenuRecord.builder()
                .id(id)
                .parentId(parentId)
                .code(code)
                .title(title)
                .menuType(type)
                .path(path)
                .requiredAnyPermissions(permissions)
                .sortOrder(sortOrder)
                .visible(visible)
                .enabled(enabled)
                .isSystem(false)
                .version(0)
                .build();
    }

    @Test
    @DisplayName("組樹時應依權限碼過濾、排除停用或隱藏節點，並自動裁剪空目錄")
    void buildUserMenuTreeShouldFilterAndPruneEmptyDirectories() {
        List<SysMenuRecord> records = List.of(
                menu(1L, null, "home", "首頁", "MENU", "/", null, 10, true, true),
                menu(2L, null, "system-group", "系統管理", "DIR", null, null, 40, true, true),
                menu(3L, 2L, "admin-users", "帳號管理", "MENU", "/admin/users", "system:admin", 10, true, true),
                menu(4L, null, "hr-group", "人事管理", "DIR", null, null, 20, true, true),
                menu(5L, 4L, "employees", "員工管理", "MENU", "/employees", "employee:read,employee:dept", 10, true, true),
                menu(6L, 4L, "hidden-page", "隱藏頁", "MENU", "/hidden", null, 20, false, true),
                menu(7L, 4L, "disabled-page", "停用頁", "MENU", "/disabled", null, 30, true, false));

        // 一般員工無任何管理權限：system-group 與 hr-group 皆應被裁剪，僅剩 home
        List<MenuTreeNodeResponse> employeeTree = MenuTreeResolver.buildUserMenuTree(records, Set.of("employee:self"));
        assertEquals(1, employeeTree.size());
        assertEquals("home", employeeTree.get(0).code());

        // 部門主管具備 employee:dept：可見 home 與 hr-group -> employees（順序依 sortOrder）
        List<MenuTreeNodeResponse> managerTree = MenuTreeResolver.buildUserMenuTree(records, Set.of("employee:dept"));
        assertEquals(List.of("home", "hr-group"), managerTree.stream().map(MenuTreeNodeResponse::code).toList());
        assertEquals(List.of("employees"), managerTree.get(1).children().stream().map(MenuTreeNodeResponse::code).toList());
    }

    @Test
    @DisplayName("BFS 防環檢查應擋下自己與子孫節點，允許頂層與非子孫目錄")
    void wouldCreateCycleShouldDetectSelfAndDescendants() {
        List<SysMenuRecord> records = List.of(
                menu(1L, null, "root-a", "A", "DIR", null, null, 10, true, true),
                menu(2L, 1L, "child-b", "B", "DIR", null, null, 10, true, true),
                menu(3L, 2L, "grand-c", "C", "DIR", null, null, 10, true, true),
                menu(4L, null, "root-d", "D", "DIR", null, null, 20, true, true));

        assertTrue(MenuTreeResolver.wouldCreateCycle(1L, 1L, records));
        assertTrue(MenuTreeResolver.wouldCreateCycle(1L, 2L, records));
        assertTrue(MenuTreeResolver.wouldCreateCycle(1L, 3L, records));
        assertFalse(MenuTreeResolver.wouldCreateCycle(1L, 4L, records));
        assertFalse(MenuTreeResolver.wouldCreateCycle(1L, null, records));
    }

    @Test
    @DisplayName("路徑驗證應要求 DIR 為 null，MENU 為單一 / 開頭之安全站內路徑")
    void validateAndNormalizePathShouldEnforceRules() {
        assertNull(MenuTreeResolver.validateAndNormalizePath(MenuType.DIR, "   "));
        assertEquals("/employees", MenuTreeResolver.validateAndNormalizePath(MenuType.MENU, " /employees "));

        assertThrows(BusinessException.class, () -> MenuTreeResolver.validateAndNormalizePath(MenuType.DIR, "/dir"));
        assertThrows(BusinessException.class, () -> MenuTreeResolver.validateAndNormalizePath(MenuType.MENU, " "));
        assertThrows(BusinessException.class, () -> MenuTreeResolver.validateAndNormalizePath(MenuType.MENU, "https://evil.com"));
        assertThrows(BusinessException.class, () -> MenuTreeResolver.validateAndNormalizePath(MenuType.MENU, "//evil.com"));
        assertThrows(BusinessException.class, () -> MenuTreeResolver.validateAndNormalizePath(MenuType.MENU, "/a/../b"));
    }
}
