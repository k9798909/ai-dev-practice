package com.staffhub.auth.service;

import com.staffhub.audit.annotation.AuditField;
import com.staffhub.audit.dto.AuditLogCommand;
import com.staffhub.audit.enums.AuditAction;
import com.staffhub.audit.enums.AuditModule;
import com.staffhub.audit.service.AuditLogService;
import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.dto.PermissionItemResponse;
import com.staffhub.auth.dto.RoleWithPermissionsResponse;
import com.staffhub.auth.dto.UpdateRolePermissionsRequest;
import com.staffhub.auth.entity.PermissionRecord;
import com.staffhub.auth.entity.RoleRecord;
import com.staffhub.auth.mapper.RoleMapper;
import com.staffhub.auth.mapper.RolePermissionCodePair;
import com.staffhub.auth.mapper.UserMapper;
import com.staffhub.common.exception.BusinessException;
import com.staffhub.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 系統角色與功能權限碼矩陣管理服務（對應 Spec-005）。
 *
 * <p>負責查詢全系統角色權限矩陣、權限碼字典與更新角色綁定權限；具備禁止移除 {@code IT_ADMIN} 角色之
 * {@code system:admin} 防鎖死護欄，並於異動完成後即時踢除所有持有該角色帳號之活躍 Session。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminRoleService {

    private static final String ADMIN_ROLE_CODE = "IT_ADMIN";

    private final RoleMapper roleMapper;
    private final UserMapper userMapper;
    private final SessionTerminationService sessionTerminationService;
    private final AuditLogService auditLogService;

    /**
     * 查詢全系統所有角色及其目前綁定之功能權限碼（批次查詢避免 N+1）。
     *
     * @return 角色與權限矩陣回應清單
     */
    @Transactional(readOnly = true)
    public List<RoleWithPermissionsResponse> listRolesWithPermissions() {
        List<RoleRecord> roles = roleMapper.findAllRoles();
        Map<Long, List<String>> permissionsByRoleId = new LinkedHashMap<>();
        for (RolePermissionCodePair pair : roleMapper.findAllRolePermissionPairs()) {
            permissionsByRoleId.computeIfAbsent(pair.roleId(), key -> new ArrayList<>()).add(pair.permissionCode());
        }

        return roles.stream()
                .map(role -> new RoleWithPermissionsResponse(
                        role.getId(),
                        role.getCode(),
                        role.getName(),
                        role.getDescription(),
                        permissionsByRoleId.getOrDefault(role.getId(), List.of()),
                        role.getUpdatedAt()))
                .toList();
    }

    /**
     * 查詢全系統既定功能權限碼字典（供前端角色權限矩陣勾選使用）。
     *
     * @return 功能權限碼字典清單
     */
    @Transactional(readOnly = true)
    public List<PermissionItemResponse> listPermissions() {
        return roleMapper.findAllPermissions().stream()
                .map(p -> new PermissionItemResponse(p.getId(), p.getCode(), p.getName(), p.getModule()))
                .toList();
    }

    /**
     * 整批更新指定角色之功能權限碼，並即時踢除所有持有該角色帳號之活躍 Session。
     *
     * @param roleId         角色主鍵 ID
     * @param request        更新權限請求 DTO
     * @param operatorUserId 操作管理員帳號 ID
     * @return 更新完成之角色與權限矩陣 DTO
     */
    @Transactional
    public RoleWithPermissionsResponse updateRolePermissions(
            Long roleId, UpdateRolePermissionsRequest request, Long operatorUserId) {
        RoleRecord role = roleMapper
                .findById(roleId)
                .orElseThrow(() -> new ResourceNotFoundException("查無指定角色"));
        // 鎖定目標角色列序列化整批刪插 role_permissions，避免併發更新同一角色觸發唯一鍵衝突
        roleMapper.findByCodeForUpdate(role.getCode());

        Set<String> requestedCodes = new LinkedHashSet<>();
        for (String code : request.permissionCodes()) {
            if (code != null && !code.isBlank()) {
                requestedCodes.add(code.trim());
            }
        }

        if (ADMIN_ROLE_CODE.equals(role.getCode()) && !requestedCodes.contains(PermissionCodes.SYSTEM_ADMIN)) {
            throw new BusinessException("資訊系統管理員（IT_ADMIN）角色必須保留 system:admin 權限，不可移除");
        }

        Map<String, Long> permissionIdByCode = new LinkedHashMap<>();
        for (PermissionRecord permission : roleMapper.findAllPermissions()) {
            permissionIdByCode.put(permission.getCode(), permission.getId());
        }

        List<Long> permissionIds = new ArrayList<>(requestedCodes.size());
        for (String code : requestedCodes) {
            Long permissionId = permissionIdByCode.get(code);
            if (permissionId == null) {
                throw new BusinessException("查無指定功能權限碼：" + code);
            }
            permissionIds.add(permissionId);
        }

        List<String> previousCodes = roleMapper.findPermissionCodesByRoleId(role.getId());

        roleMapper.deleteRolePermissionsByRoleId(role.getId());
        for (Long permissionId : permissionIds) {
            roleMapper.insertRolePermission(role.getId(), permissionId, operatorUserId);
        }
        roleMapper.touchRoleUpdatedAt(role.getId(), operatorUserId);

        List<String> affectedUsernames = userMapper.findUsernamesByRoleId(role.getId());
        for (String username : affectedUsernames) {
            sessionTerminationService.invalidateAllSessions(username);
        }

        auditLogService.record(AuditLogCommand.builder()
                .module(AuditModule.ADMIN_ROLE)
                .action(AuditAction.UPDATE_PERMISSIONS)
                .targetType("ROLE")
                .targetId(role.getId())
                .targetLabel(role.getCode())
                .beforeData(new RolePermissionsAuditSnapshot(role.getCode(), previousCodes))
                .afterData(new RolePermissionsAuditSnapshot(role.getCode(), List.copyOf(requestedCodes)))
                .actorUserId(operatorUserId)
                .build());

        log.info(
                "Admin role permissions updated: operatorUserId={}, roleId={}, roleCode={}, permissionCount={}, invalidatedUsers={}",
                operatorUserId,
                role.getId(),
                role.getCode(),
                permissionIds.size(),
                affectedUsernames.size());

        RoleRecord refreshed = roleMapper.findById(role.getId()).orElse(role);
        List<String> latestCodes = roleMapper.findPermissionCodesByRoleId(role.getId());
        return new RoleWithPermissionsResponse(
                refreshed.getId(),
                refreshed.getCode(),
                refreshed.getName(),
                refreshed.getDescription(),
                latestCodes,
                refreshed.getUpdatedAt());
    }

    private record RolePermissionsAuditSnapshot(
            @AuditField("角色代碼") String roleCode,
            @AuditField("功能權限碼") List<String> permissions) {
    }
}
