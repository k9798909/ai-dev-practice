package com.staffhub.system.service;

import com.staffhub.common.exception.BusinessException;
import com.staffhub.system.dto.AdminMenuTreeNodeResponse;
import com.staffhub.system.dto.MenuTreeNodeResponse;
import com.staffhub.system.entity.SysMenuRecord;
import com.staffhub.system.enums.MenuType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 動態選單樹純 Java 運算工具（負責組樹、權限碼過濾、空目錄裁剪、BFS 防環與路徑／權限正規化）。
 *
 * <p>將樹狀邏輯抽離為無狀態純函式，方便單元測試覆蓋所有邊界案例（Spec-006）。
 */
public final class MenuTreeResolver {

    private static final Comparator<SysMenuRecord> MENU_ORDER = Comparator
            .comparing((SysMenuRecord r) -> r.getSortOrder() == null ? 0 : r.getSortOrder())
            .thenComparing(r -> r.getId() == null ? 0L : r.getId());

    private MenuTreeResolver() {}

    /**
     * 依使用者權限碼組裝並過濾選單樹（僅保留 {@code enabled && visible} 且有權限之節點，並自動裁剪空目錄）。
     *
     * @param records         候選選單節點清單
     * @param userPermissions 目前登入者具備的細粒度權限碼集合
     * @return 已排序且移除空目錄之樹狀節點清單
     */
    public static List<MenuTreeNodeResponse> buildUserMenuTree(
            List<SysMenuRecord> records, Set<String> userPermissions) {
        if (records == null || records.isEmpty()) {
            return List.of();
        }
        Set<String> perms = userPermissions == null ? Set.of() : userPermissions;

        Map<Long, List<SysMenuRecord>> childrenByParent = new LinkedHashMap<>();
        List<SysMenuRecord> roots = new ArrayList<>();
        Set<Long> activeIds = new HashSet<>();

        for (SysMenuRecord record : records) {
            if (!Boolean.TRUE.equals(record.getEnabled()) || !Boolean.TRUE.equals(record.getVisible())) {
                continue;
            }
            activeIds.add(record.getId());
        }

        for (SysMenuRecord record : records) {
            if (!activeIds.contains(record.getId())) {
                continue;
            }
            Long parentId = record.getParentId();
            if (parentId == null) {
                roots.add(record);
            } else if (activeIds.contains(parentId)) {
                childrenByParent.computeIfAbsent(parentId, k -> new ArrayList<>()).add(record);
            }
        }

        roots.sort(MENU_ORDER);
        childrenByParent.values().forEach(list -> list.sort(MENU_ORDER));

        List<MenuTreeNodeResponse> result = new ArrayList<>();
        for (SysMenuRecord root : roots) {
            MenuTreeNodeResponse node = buildVisibleNode(root, childrenByParent, perms);
            if (node != null) {
                result.add(node);
            }
        }
        return result;
    }

    private static MenuTreeNodeResponse buildVisibleNode(
            SysMenuRecord record, Map<Long, List<SysMenuRecord>> childrenByParent, Set<String> userPermissions) {
        if (!hasRequiredPermission(record.getRequiredAnyPermissions(), userPermissions)) {
            return null;
        }

        List<SysMenuRecord> rawChildren = childrenByParent.getOrDefault(record.getId(), List.of());
        List<MenuTreeNodeResponse> visibleChildren = new ArrayList<>();
        for (SysMenuRecord child : rawChildren) {
            MenuTreeNodeResponse childNode = buildVisibleNode(child, childrenByParent, userPermissions);
            if (childNode != null) {
                visibleChildren.add(childNode);
            }
        }

        // 自動裁剪空目錄：若為 DIR 且底下沒有任何可見子節點則移除
        if (MenuType.DIR.name().equals(record.getMenuType()) && visibleChildren.isEmpty()) {
            return null;
        }

        return new MenuTreeNodeResponse(
                record.getId(),
                record.getCode(),
                record.getTitle(),
                record.getMenuType(),
                record.getPath(),
                record.getIconKey(),
                record.getSortOrder() == null ? 0 : record.getSortOrder(),
                visibleChildren);
    }

    /**
     * 組裝管理員維護用之完整選單樹（含停用與隱藏節點，不裁剪空目錄）。
     *
     * @param records 全表選單節點清單
     * @return 已排序之管理端樹狀節點清單
     */
    public static List<AdminMenuTreeNodeResponse> buildAdminMenuTree(List<SysMenuRecord> records) {
        if (records == null || records.isEmpty()) {
            return List.of();
        }
        Set<Long> allIds = new HashSet<>();
        for (SysMenuRecord record : records) {
            allIds.add(record.getId());
        }

        Map<Long, List<SysMenuRecord>> childrenByParent = new LinkedHashMap<>();
        List<SysMenuRecord> roots = new ArrayList<>();
        for (SysMenuRecord record : records) {
            Long parentId = record.getParentId();
            if (parentId == null || !allIds.contains(parentId)) {
                roots.add(record);
            } else {
                childrenByParent.computeIfAbsent(parentId, k -> new ArrayList<>()).add(record);
            }
        }

        roots.sort(MENU_ORDER);
        childrenByParent.values().forEach(list -> list.sort(MENU_ORDER));

        List<AdminMenuTreeNodeResponse> result = new ArrayList<>();
        for (SysMenuRecord root : roots) {
            result.add(buildAdminNode(root, childrenByParent));
        }
        return result;
    }

    private static AdminMenuTreeNodeResponse buildAdminNode(
            SysMenuRecord record, Map<Long, List<SysMenuRecord>> childrenByParent) {
        List<SysMenuRecord> rawChildren = childrenByParent.getOrDefault(record.getId(), List.of());
        List<AdminMenuTreeNodeResponse> children = new ArrayList<>(rawChildren.size());
        for (SysMenuRecord child : rawChildren) {
            children.add(buildAdminNode(child, childrenByParent));
        }
        return new AdminMenuTreeNodeResponse(
                record.getId(),
                record.getParentId(),
                record.getCode(),
                record.getTitle(),
                record.getMenuType(),
                record.getPath(),
                record.getIconKey(),
                record.getRequiredAnyPermissions(),
                record.getSortOrder() == null ? 0 : record.getSortOrder(),
                record.getVisible(),
                record.getEnabled(),
                record.getIsSystem(),
                record.getVersion(),
                record.getUpdatedAt(),
                children);
    }

    /**
     * 以 BFS 檢核將 {@code nodeId} 的父節點改為 {@code candidateParentId} 是否會形成循環參照。
     *
     * @param nodeId            欲移動的節點 ID
     * @param candidateParentId 預計指派的父節點 ID（可為 {@code null}）
     * @param allRecords        目前全表節點清單
     * @return 若設為自己或自身子孫節點回傳 {@code true}
     */
    public static boolean wouldCreateCycle(
            Long nodeId, Long candidateParentId, List<SysMenuRecord> allRecords) {
        if (candidateParentId == null) {
            return false;
        }
        if (nodeId.equals(candidateParentId)) {
            return true;
        }

        Map<Long, List<Long>> childrenByParent = new HashMap<>();
        for (SysMenuRecord record : allRecords) {
            if (record.getParentId() != null) {
                childrenByParent
                        .computeIfAbsent(record.getParentId(), k -> new ArrayList<>())
                        .add(record.getId());
            }
        }

        // 由 nodeId 出發 BFS 走訪所有子孫，若遇見 candidateParentId 代表會成環
        Deque<Long> queue = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        queue.add(nodeId);
        visited.add(nodeId);
        while (!queue.isEmpty()) {
            Long current = queue.poll();
            for (Long childId : childrenByParent.getOrDefault(current, List.of())) {
                if (childId.equals(candidateParentId)) {
                    return true;
                }
                if (visited.add(childId)) {
                    queue.add(childId);
                }
            }
        }
        return false;
    }

    /**
     * 判斷使用者權限集合是否滿足節點所需權限碼（任一命中即放行；未設定代表全體已登入者皆可見）。
     *
     * @param requiredAnyPermissions 逗號分隔權限碼字串
     * @param userPermissions        使用者權限碼集合
     * @return 是否允許顯示該選單節點
     */
    public static boolean hasRequiredPermission(String requiredAnyPermissions, Set<String> userPermissions) {
        List<String> required = parsePermissionCodes(requiredAnyPermissions);
        if (required.isEmpty()) {
            return true;
        }
        if (userPermissions == null || userPermissions.isEmpty()) {
            return false;
        }
        for (String code : required) {
            if (userPermissions.contains(code)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 解析並去重逗號分隔之權限碼字串。
     *
     * @param raw 原始字串（可為 {@code null} 或空白）
     * @return 整理後之權限碼清單
     */
    public static List<String> parsePermissionCodes(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        Set<String> tokens = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                tokens.add(trimmed);
            }
        }
        return new ArrayList<>(tokens);
    }

    /**
     * 將逗號分隔權限碼正規化為無多餘空白之字串（無值時回傳 {@code null}）。
     *
     * @param raw 原始權限碼字串
     * @return 正規化字串或 {@code null}
     */
    public static String normalizePermissions(String raw) {
        List<String> codes = parsePermissionCodes(raw);
        return codes.isEmpty() ? null : String.join(",", codes);
    }

    /**
     * 檢核並正規化節點路由路徑（{@code DIR} 必為 {@code null}；{@code MENU} 必為 {@code /} 開頭站內路徑）。
     *
     * @param menuType 節點類型
     * @param rawPath  原始路由路徑
     * @return 正規化路徑或 {@code null}
     */
    public static String validateAndNormalizePath(MenuType menuType, String rawPath) {
        String trimmed = rawPath == null ? null : rawPath.trim();
        if (trimmed != null && trimmed.isEmpty()) {
            trimmed = null;
        }

        if (menuType == MenuType.DIR) {
            if (trimmed != null) {
                throw new BusinessException("目錄節點（DIR）不可設定路由路徑");
            }
            return null;
        }

        if (trimmed == null) {
            throw new BusinessException("頁面節點（MENU）必須填寫站內路由路徑");
        }
        // 僅接受單一 / 開頭之站內路徑，阻擋 protocol-relative (//)、外部網址 (://) 與路徑遍歷 (..)
        if (!trimmed.startsWith("/") || trimmed.startsWith("//") || trimmed.contains("://") || trimmed.contains("..")) {
            throw new BusinessException("路由路徑僅接受 / 開頭之站內安全路徑，不可包含外部網址或 ..");
        }
        return trimmed;
    }
}
