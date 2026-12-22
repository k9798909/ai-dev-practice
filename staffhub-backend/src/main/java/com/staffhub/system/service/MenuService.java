package com.staffhub.system.service;

import com.staffhub.audit.enums.AuditAction;
import com.staffhub.audit.enums.AuditModule;
import com.staffhub.audit.service.AuditLogService;
import com.staffhub.auth.entity.PermissionRecord;
import com.staffhub.auth.mapper.RoleMapper;
import com.staffhub.common.exception.BusinessException;
import com.staffhub.common.exception.ResourceNotFoundException;
import com.staffhub.system.dto.AdminMenuTreeNodeResponse;
import com.staffhub.system.dto.CreateMenuRequest;
import com.staffhub.system.dto.MenuTreeNodeResponse;
import com.staffhub.system.dto.UpdateMenuRequest;
import com.staffhub.system.dto.UpdateMenuStatusRequest;
import com.staffhub.system.entity.SysMenuRecord;
import com.staffhub.system.enums.MenuType;
import com.staffhub.system.mapper.MenuMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 動態選單樹查詢與後台維護業務服務（對應 Spec-006）。
 *
 * <p>核心保護規則：
 * <ul>
 *   <li>使用者選單 API 僅回傳 {@code enabled = TRUE} 且 {@code visible = TRUE}、符合權限碼之節點，並自動裁剪空目錄。</li>
 *   <li>{@code required_any_permissions} 所有權限碼必存在於 {@code permissions} 資料表。</li>
 *   <li>更新 {@code parent_id} 必做 BFS 防環檢核，且僅允許指向 {@code menu_type = 'DIR'} 之父節點。</li>
 *   <li>{@code is_system = TRUE} 節點禁止刪除；核心入口 {@code admin-menus} 禁止停用或隱藏，避免管理員鎖死。</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class MenuService {

    private static final String ADMIN_MENUS_CODE = "admin-menus";
    private static final String SYSTEM_GROUP_CODE = "system-group";
    private static final String OPTIMISTIC_LOCK_CONFLICT_MESSAGE = "資料已被其他使用者修改，請重新整理後再試";

    private final MenuMapper menuMapper;
    private final RoleMapper roleMapper;
    private final AuditLogService auditLogService;

    /**
     * 依登入者權限碼查詢並組裝動態選單樹（僅含啟用且可見節點，並裁剪空目錄）。
     *
     * @param userPermissions 目前登入者之權限碼集合
     * @return 使用者側邊欄樹狀選單清單
     */
    @Transactional(readOnly = true)
    public List<MenuTreeNodeResponse> getUserMenuTree(Collection<String> userPermissions) {
        Set<String> permissionSet = userPermissions == null ? Set.of() : new HashSet<>(userPermissions);
        List<SysMenuRecord> records = menuMapper.findEnabledVisibleOrdered();
        return MenuTreeResolver.buildUserMenuTree(records, permissionSet);
    }

    /**
     * 查詢全系統完整選單樹（含停用與隱藏節點，供管理頁維護）。
     *
     * @return 管理端完整樹狀選單清單
     */
    @Transactional(readOnly = true)
    public List<AdminMenuTreeNodeResponse> getAdminMenuTree() {
        return MenuTreeResolver.buildAdminMenuTree(menuMapper.findAllOrdered());
    }

    /**
     * 新增目錄或頁面選單節點（後端強制 {@code is_system = FALSE}）。
     *
     * @param request    新增請求 DTO
     * @param operatorId 操作者帳號 ID
     * @return 新增後之管理端樹節點 DTO（含空 {@code children}）
     */
    @Transactional
    public AdminMenuTreeNodeResponse createMenu(CreateMenuRequest request, Long operatorId) {
        String code = request.code().trim();
        String title = request.title().trim();
        String iconKey = normalizeBlankToNull(request.iconKey());
        String path = MenuTreeResolver.validateAndNormalizePath(request.menuType(), request.path());
        String permissions = validateAndNormalizePermissions(request.requiredAnyPermissions());

        if (menuMapper.findByCode(code).isPresent()) {
            throw new BusinessException("選單代碼已存在：" + code);
        }
        validateParentExistsAndIsDir(request.parentId());

        SysMenuRecord record = SysMenuRecord.builder()
                .parentId(request.parentId())
                .code(code)
                .title(title)
                .menuType(request.menuType().name())
                .path(path)
                .iconKey(iconKey)
                .requiredAnyPermissions(permissions)
                .sortOrder(request.sortOrder() == null ? 0 : request.sortOrder())
                .visible(request.visible() == null ? Boolean.TRUE : request.visible())
                .enabled(request.enabled() == null ? Boolean.TRUE : request.enabled())
                .isSystem(Boolean.FALSE)
                .version(0)
                .createdBy(operatorId)
                .updatedBy(operatorId)
                .build();

        try {
            menuMapper.insert(record);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("選單代碼已存在：" + code);
        }

        SysMenuRecord saved = menuMapper
                .findById(record.getId())
                .orElseThrow(() -> new BusinessException("新增選單後讀取失敗"));
        auditLogService.record(
                AuditModule.MENU,
                AuditAction.CREATE,
                "MENU",
                saved.getId(),
                saved.getCode(),
                null,
                snapshotMenu(saved),
                operatorId);
        return toAdminNode(saved);
    }

    /**
     * 編輯選單節點（含樂觀鎖、防環檢查、類型切換保護與 {@code admin-menus} 防鎖死）。
     *
     * @param id         選單主鍵 ID
     * @param request    編輯請求 DTO
     * @param operatorId 操作者帳號 ID
     * @return 更新後之管理端節點 DTO
     */
    @Transactional
    public AdminMenuTreeNodeResponse updateMenu(Long id, UpdateMenuRequest request, Long operatorId) {
        SysMenuRecord existing = menuMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此選單節點"));

        String code = request.code().trim();
        String title = request.title().trim();
        String iconKey = normalizeBlankToNull(request.iconKey());
        String path = MenuTreeResolver.validateAndNormalizePath(request.menuType(), request.path());
        String permissions = validateAndNormalizePermissions(request.requiredAnyPermissions());

        if (Boolean.TRUE.equals(existing.getIsSystem()) && !existing.getCode().equals(code)) {
            throw new BusinessException("系統核心選單不可修改選單代碼");
        }
        if (ADMIN_MENUS_CODE.equals(existing.getCode())
                && (request.menuType() != MenuType.MENU
                        || !Boolean.TRUE.equals(request.enabled())
                        || !Boolean.TRUE.equals(request.visible()))) {
            throw new BusinessException("選單管理入口不可改為目錄、停用或隱藏，避免系統鎖死");
        }
        if (SYSTEM_GROUP_CODE.equals(existing.getCode())
                && (!Boolean.TRUE.equals(request.enabled()) || !Boolean.TRUE.equals(request.visible()))) {
            throw new BusinessException("系統管理目錄不可停用或隱藏，避免連帶遮蔽選單管理入口");
        }

        if (!existing.getCode().equals(code)) {
            Optional<SysMenuRecord> duplicate = menuMapper.findByCode(code);
            if (duplicate.isPresent() && !duplicate.get().getId().equals(id)) {
                throw new BusinessException("選單代碼已存在：" + code);
            }
        }

        if (request.menuType() == MenuType.MENU && menuMapper.countByParentId(id) > 0) {
            throw new BusinessException("此目錄底下尚有子節點，不可改為頁面（MENU）類型");
        }

        validateParentExistsAndIsDir(request.parentId());
        if (request.parentId() != null) {
            List<SysMenuRecord> allMenus = menuMapper.findAllOrdered();
            if (MenuTreeResolver.wouldCreateCycle(id, request.parentId(), allMenus)) {
                throw new BusinessException("不可將父節點設為自己或自身子孫節點");
            }
        }

        SysMenuRecord toUpdate = SysMenuRecord.builder()
                .id(id)
                .parentId(request.parentId())
                .code(code)
                .title(title)
                .menuType(request.menuType().name())
                .path(path)
                .iconKey(iconKey)
                .requiredAnyPermissions(permissions)
                .sortOrder(request.sortOrder() == null ? 0 : request.sortOrder())
                .visible(request.visible())
                .enabled(request.enabled())
                .version(request.version())
                .updatedBy(operatorId)
                .build();

        int updated;
        try {
            updated = menuMapper.updateWithVersion(toUpdate);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("選單代碼已存在：" + code);
        }
        if (updated == 0) {
            throw new BusinessException(OPTIMISTIC_LOCK_CONFLICT_MESSAGE);
        }

        SysMenuRecord saved = menuMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此選單節點"));
        auditLogService.record(
                AuditModule.MENU,
                AuditAction.UPDATE,
                "MENU",
                saved.getId(),
                saved.getCode(),
                snapshotMenu(existing),
                snapshotMenu(saved),
                operatorId);
        return toAdminNode(saved);
    }

    /**
     * 切換選單節點啟用或顯示狀態（必帶樂觀鎖 {@code version}，保護 {@code admin-menus} 防鎖死）。
     *
     * @param id         選單主鍵 ID
     * @param request    狀態切換請求 DTO
     * @param operatorId 操作者帳號 ID
     * @return 更新後之管理端節點 DTO
     */
    @Transactional
    public AdminMenuTreeNodeResponse updateStatus(Long id, UpdateMenuStatusRequest request, Long operatorId) {
        SysMenuRecord existing = menuMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此選單節點"));

        boolean targetEnabled = request.enabled() == null
                ? Boolean.TRUE.equals(existing.getEnabled())
                : request.enabled();
        boolean targetVisible = request.visible() == null
                ? Boolean.TRUE.equals(existing.getVisible())
                : request.visible();

        if ((ADMIN_MENUS_CODE.equals(existing.getCode()) || SYSTEM_GROUP_CODE.equals(existing.getCode()))
                && (!targetEnabled || !targetVisible)) {
            throw new BusinessException("核心管理選單或其上層目錄不可停用或隱藏，避免系統鎖死");
        }

        int updated = menuMapper.updateStatusWithVersion(id, targetEnabled, targetVisible, request.version(), operatorId);
        if (updated == 0) {
            throw new BusinessException(OPTIMISTIC_LOCK_CONFLICT_MESSAGE);
        }

        SysMenuRecord saved = menuMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此選單節點"));
        auditLogService.record(
                AuditModule.MENU,
                AuditAction.STATUS_CHANGE,
                "MENU",
                saved.getId(),
                saved.getCode(),
                snapshotMenu(existing),
                snapshotMenu(saved),
                operatorId);
        return toAdminNode(saved);
    }

    /**
     * 刪除自訂選單節點（{@code is_system = TRUE} 或尚有子節點時拒絕）。
     *
     * @param id 選單主鍵 ID
     */
    @Transactional
    public void deleteMenu(Long id) {
        SysMenuRecord existing = menuMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此選單節點"));

        if (Boolean.TRUE.equals(existing.getIsSystem())) {
            throw new BusinessException("系統核心選單禁止刪除");
        }
        if (menuMapper.countByParentId(id) > 0) {
            throw new BusinessException("此節點底下尚有子節點，請先移除或移動子節點後再刪除");
        }

        int deleted = menuMapper.deleteNonSystemById(id);
        if (deleted == 0) {
            throw new BusinessException("無法刪除此選單節點，請重新整理後再試");
        }
        auditLogService.record(
                AuditModule.MENU,
                AuditAction.DELETE,
                "MENU",
                existing.getId(),
                existing.getCode(),
                snapshotMenu(existing),
                null);
    }

    private static Map<String, Object> snapshotMenu(SysMenuRecord record) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("parentId", record.getParentId());
        map.put("code", record.getCode());
        map.put("title", record.getTitle());
        map.put("menuType", record.getMenuType());
        map.put("path", record.getPath());
        map.put("iconKey", record.getIconKey());
        map.put("requiredAnyPermissions", record.getRequiredAnyPermissions());
        map.put("sortOrder", record.getSortOrder());
        map.put("visible", record.getVisible());
        map.put("enabled", record.getEnabled());
        map.put("isSystem", record.getIsSystem());
        return map;
    }

    private void validateParentExistsAndIsDir(Long parentId) {
        if (parentId == null) {
            return;
        }
        SysMenuRecord parent = menuMapper
                .findById(parentId)
                .orElseThrow(() -> new BusinessException("指定的上層目錄節點不存在"));
        if (!MenuType.DIR.name().equals(parent.getMenuType())) {
            throw new BusinessException("上層節點必須為目錄類型（DIR）");
        }
    }

    private String validateAndNormalizePermissions(String rawPermissions) {
        List<String> requested = MenuTreeResolver.parsePermissionCodes(rawPermissions);
        if (requested.isEmpty()) {
            return null;
        }
        Set<String> validCodes = roleMapper.findAllPermissions().stream()
                .map(PermissionRecord::getCode)
                .collect(Collectors.toSet());
        for (String code : requested) {
            if (!validCodes.contains(code)) {
                throw new BusinessException("無效的權限碼：" + code);
            }
        }
        return String.join(",", requested);
    }

    private static AdminMenuTreeNodeResponse toAdminNode(SysMenuRecord record) {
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
                List.of());
    }

    private static String normalizeBlankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
