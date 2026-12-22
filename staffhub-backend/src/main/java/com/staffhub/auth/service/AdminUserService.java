package com.staffhub.auth.service;

import com.staffhub.audit.annotation.AuditField;
import com.staffhub.audit.dto.AuditLogCommand;
import com.staffhub.audit.enums.AuditAction;
import com.staffhub.audit.enums.AuditModule;
import com.staffhub.audit.service.AuditLogService;
import com.staffhub.auth.converter.AdminUserConverter;
import com.staffhub.auth.dto.AdminUserDetailResponse;
import com.staffhub.auth.dto.AdminUserListItemResponse;
import com.staffhub.auth.dto.AdminUserQueryRequest;
import com.staffhub.auth.dto.AvailableEmployeeOptionResponse;
import com.staffhub.auth.dto.CreateAdminUserRequest;
import com.staffhub.auth.dto.ResetUserPasswordRequest;
import com.staffhub.auth.dto.UpdateUserRolesRequest;
import com.staffhub.auth.dto.UpdateUserStatusRequest;
import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.enums.UserStatus;
import com.staffhub.auth.mapper.AdminUserRow;
import com.staffhub.auth.mapper.RoleMapper;
import com.staffhub.auth.mapper.UserMapper;
import com.staffhub.auth.mapper.UserRoleCodePair;
import com.staffhub.common.dto.PageResponse;
import com.staffhub.common.exception.BusinessException;
import com.staffhub.common.exception.ResourceNotFoundException;
import com.staffhub.employee.entity.Employee;
import com.staffhub.employee.mapper.EmployeeMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 系統管理員帳號生命週期服務（對應 Spec-005）。
 *
 * <p>負責全系統帳號分頁查詢、開通新帳號（含選填綁定未綁定員工）、啟停／鎖定狀態切換、角色指派與重設密碼。
 * 所有寫入操作皆遵循無物理外鍵應用層交易檢核、樂觀鎖防覆寫、防自停／防最後一位有效 {@code IT_ADMIN} 鎖死護欄，
 * 並於停用、鎖定、重設密碼或角色異動後透過 {@link SessionTerminationService} 即時終止目標帳號之活躍 Session。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private static final String ADMIN_ROLE_CODE = "IT_ADMIN";
    private static final String OPTIMISTIC_LOCK_MESSAGE = "帳號資料已被其他人更新，請重新整理後再試";

    private final UserMapper userMapper;
    private final AdminUserConverter adminUserConverter;
    private final RoleMapper roleMapper;
    private final EmployeeMapper employeeMapper;
    private final PasswordEncoder passwordEncoder;
    private final SessionTerminationService sessionTerminationService;
    private final AuditLogService auditLogService;

    /**
     * 依條件分頁查詢系統帳號清單（批次載入角色以避免 N+1，嚴格不含密碼雜湊）。
     *
     * @param query 查詢與分頁條件
     * @return 分頁帳號清單 DTO
     */
    @Transactional(readOnly = true)
    public PageResponse<AdminUserListItemResponse> listUsers(AdminUserQueryRequest query) {
        long total = userMapper.countAdminUsers(query.keyword(), query.status(), query.roleCode());
        if (total == 0) {
            return PageResponse.empty(query.page(), query.size());
        }

        int offset = (query.page() - 1) * query.size();
        List<AdminUserRow> rows =
                userMapper.findAdminUserPage(query.keyword(), query.status(), query.roleCode(), query.size(), offset);
        if (rows.isEmpty()) {
            return PageResponse.of(List.of(), query.page(), query.size(), total);
        }

        List<Long> userIds = rows.stream().map(AdminUserRow::id).toList();
        Map<Long, List<String>> rolesByUserId = new LinkedHashMap<>();
        for (UserRoleCodePair pair : userMapper.findRolePairsByUserIds(userIds)) {
            rolesByUserId.computeIfAbsent(pair.userId(), key -> new ArrayList<>()).add(pair.roleCode());
        }

        List<AdminUserListItemResponse> items = rows.stream()
                .map(row -> new AdminUserListItemResponse(
                        row.id(),
                        row.username(),
                        row.status(),
                        rolesByUserId.getOrDefault(row.id(), List.of()),
                        adminUserConverter.toEmployeeSummary(row),
                        row.lastLoginAt(),
                        Boolean.TRUE.equals(row.mustChangePassword()),
                        row.lockedUntil(),
                        row.version(),
                        row.createdAt(),
                        row.updatedAt()))
                .toList();

        return PageResponse.of(items, query.page(), query.size(), total);
    }

    /**
     * 查詢單一帳號詳情（含角色、展開權限碼與關聯員工摘要，嚴格不含密碼雜湊）。
     *
     * @param id 帳號主鍵 ID
     * @return 帳號詳情 DTO
     * @throws ResourceNotFoundException 查無該帳號時拋出
     */
    @Transactional(readOnly = true)
    public AdminUserDetailResponse getUserById(Long id) {
        AdminUserRow row = userMapper
                .findAdminUserById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此登入帳號"));
        return toDetailResponse(row);
    }

    /**
     * 查詢尚未綁定登入帳號之員工選項清單（供開通帳號表單選填綁定）。
     *
     * @return 未綁定員工選項清單
     */
    @Transactional(readOnly = true)
    public List<AvailableEmployeeOptionResponse> listAvailableEmployees() {
        return employeeMapper.findAvailableEmployees();
    }

    /**
     * 開通新系統帳號並指派角色，必要時於同一交易內綁定既有未綁定員工。
     *
     * @param request        開通帳號請求 DTO
     * @param operatorUserId 操作管理員帳號 ID（取自後端安全上下文）
     * @return 新建完成之帳號詳情 DTO
     */
    @Transactional
    public AdminUserDetailResponse createUser(CreateAdminUserRequest request, Long operatorUserId) {
        String username = request.username();
        if (userMapper.findByUsername(username).isPresent()) {
            throw new BusinessException("登入帳號已存在");
        }

        List<Long> roleIds = resolveAndValidateRoleIds(request.roleCodes());
        validateBindableEmployee(request.employeeId());

        UserRecord newUser = UserRecord.builder()
                .username(username)
                .passwordHash(passwordEncoder.encode(request.initialPassword()))
                .status(UserStatus.ACTIVE)
                .mustChangePassword(Boolean.TRUE)
                .createdBy(operatorUserId)
                .updatedBy(operatorUserId)
                .build();
        try {
            userMapper.insertUser(newUser);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("登入帳號已存在");
        }

        for (Long roleId : roleIds) {
            userMapper.insertUserRoleWithAudit(newUser.getId(), roleId, operatorUserId);
        }

        if (request.employeeId() != null) {
            int bound = employeeMapper.bindUserIfUnbound(request.employeeId(), newUser.getId(), operatorUserId);
            if (bound == 0) {
                throw new BusinessException("指定員工不存在或已綁定其他登入帳號");
            }
        }

        log.info(
                "Admin user created: operatorUserId={}, targetUserId={}, username={}, employeeId={}",
                operatorUserId,
                newUser.getId(),
                username,
                request.employeeId());

        AdminUserDetailResponse created = getUserById(newUser.getId());
        auditLogService.record(AuditLogCommand.builder()
                .module(AuditModule.ADMIN_USER)
                .action(AuditAction.CREATE)
                .targetType("USER")
                .targetId(created.id())
                .targetLabel(created.username())
                .afterData(created)
                .actorUserId(operatorUserId)
                .build());
        return created;
    }

    /**
     * 變更帳號狀態（{@code ACTIVE} / {@code DISABLED} / {@code LOCKED}）。
     *
     * <p>具禁止自停／自鎖、防最後一位有效 {@code IT_ADMIN} 鎖死與樂觀鎖護欄；轉為非 {@code ACTIVE} 後立即踢除活躍 Session。
     *
     * @param id             目標帳號 ID
     * @param request        狀態變更請求 DTO（含樂觀鎖版本號）
     * @param operatorUserId 操作管理員帳號 ID
     * @return 更新完成之帳號詳情 DTO
     */
    @Transactional
    public AdminUserDetailResponse updateUserStatus(
            Long id, UpdateUserStatusRequest request, Long operatorUserId) {
        UserRecord target = userMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此登入帳號"));

        UserStatus nextStatus = request.status();
        boolean disablingOrLocking = !nextStatus.isActive();

        if (disablingOrLocking && target.getId().equals(operatorUserId)) {
            throw new BusinessException("不可停用或鎖定目前登入中的自身帳號");
        }

        if (disablingOrLocking && target.getStatus().isActive()) {
            List<String> currentRoles = userMapper.findRoleCodesByUserId(target.getId());
            if (currentRoles.contains(ADMIN_ROLE_CODE)) {
                // 鎖定 IT_ADMIN 角色列以序列化併發防鎖死檢核，避免兩位 IT_ADMIN 同時互相停用
                roleMapper.findByCodeForUpdate(ADMIN_ROLE_CODE);
                long activeAdminCount = userMapper.countActiveUsersByRoleCode(ADMIN_ROLE_CODE);
                if (activeAdminCount <= 1) {
                    throw new BusinessException("系統至少須保留一位啟用中的資訊系統管理員（IT_ADMIN），不可停用或鎖定");
                }
            }
        }

        UserRecord updatePayload = UserRecord.builder()
                .id(target.getId())
                .status(nextStatus)
                .version(request.version())
                .updatedBy(operatorUserId)
                .build();
        int updated = userMapper.updateStatusWithOptimisticLock(updatePayload);
        if (updated == 0) {
            throw new BusinessException(OPTIMISTIC_LOCK_MESSAGE);
        }

        if (disablingOrLocking) {
            sessionTerminationService.invalidateAllSessions(target.getUsername());
        }

        auditLogService.record(AuditLogCommand.builder()
                .module(AuditModule.ADMIN_USER)
                .action(AuditAction.STATUS_CHANGE)
                .targetType("USER")
                .targetId(target.getId())
                .targetLabel(target.getUsername())
                .beforeData(new UserStatusAuditSnapshot(target.getStatus().name()))
                .afterData(new UserStatusAuditSnapshot(nextStatus.name()))
                .actorUserId(operatorUserId)
                .build());

        log.info(
                "Admin user status updated: operatorUserId={}, targetUserId={}, fromStatus={}, toStatus={}",
                operatorUserId,
                target.getId(),
                target.getStatus(),
                nextStatus);

        return getUserById(target.getId());
    }

    /**
     * 整批更新帳號持有之角色，並於異動完成後立即踢除該帳號之活躍 Session。
     *
     * @param id             目標帳號 ID
     * @param request        角色指派請求 DTO（含樂觀鎖版本號）
     * @param operatorUserId 操作管理員帳號 ID
     * @return 更新完成之帳號詳情 DTO
     */
    @Transactional
    public AdminUserDetailResponse updateUserRoles(
            Long id, UpdateUserRolesRequest request, Long operatorUserId) {
        UserRecord target = userMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此登入帳號"));

        Set<String> normalizedCodes = normalizeCodes(request.roleCodes());
        List<Long> roleIds = resolveAndValidateRoleIds(new ArrayList<>(normalizedCodes));

        List<String> currentRoles = userMapper.findRoleCodesByUserId(target.getId());
        boolean removingAdminFromActiveUser = target.getStatus().isActive()
                && currentRoles.contains(ADMIN_ROLE_CODE)
                && !normalizedCodes.contains(ADMIN_ROLE_CODE);
        if (removingAdminFromActiveUser) {
            roleMapper.findByCodeForUpdate(ADMIN_ROLE_CODE);
            long activeAdminCount = userMapper.countActiveUsersByRoleCode(ADMIN_ROLE_CODE);
            if (activeAdminCount <= 1) {
                throw new BusinessException("系統至少須保留一位啟用中的資訊系統管理員（IT_ADMIN），不可移除其管理員角色");
            }
        }

        UserRecord versionPayload = UserRecord.builder()
                .id(target.getId())
                .version(request.version())
                .updatedBy(operatorUserId)
                .build();
        int updated = userMapper.bumpVersionWithOptimisticLock(versionPayload);
        if (updated == 0) {
            throw new BusinessException(OPTIMISTIC_LOCK_MESSAGE);
        }

        userMapper.deleteUserRolesByUserId(target.getId());
        for (Long roleId : roleIds) {
            userMapper.insertUserRoleWithAudit(target.getId(), roleId, operatorUserId);
        }

        sessionTerminationService.invalidateAllSessions(target.getUsername());

        auditLogService.record(AuditLogCommand.builder()
                .module(AuditModule.ADMIN_USER)
                .action(AuditAction.UPDATE_ROLES)
                .targetType("USER")
                .targetId(target.getId())
                .targetLabel(target.getUsername())
                .beforeData(new UserRolesAuditSnapshot(currentRoles))
                .afterData(new UserRolesAuditSnapshot(List.copyOf(normalizedCodes)))
                .actorUserId(operatorUserId)
                .build());

        log.info(
                "Admin user roles updated: operatorUserId={}, targetUserId={}, roleCodes={}",
                operatorUserId,
                target.getId(),
                normalizedCodes);

        return getUserById(target.getId());
    }

    /**
     * 管理員重設目標帳號密碼（BCrypt 雜湊儲存），並立即踢除該帳號全部活躍 Session。
     *
     * @param id             目標帳號 ID
     * @param request        重設密碼請求 DTO（含樂觀鎖版本號）
     * @param operatorUserId 操作管理員帳號 ID
     * @return 更新完成之帳號詳情 DTO
     */
    @Transactional
    public AdminUserDetailResponse resetUserPassword(
            Long id, ResetUserPasswordRequest request, Long operatorUserId) {
        UserRecord target = userMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此登入帳號"));

        UserRecord updatePayload = UserRecord.builder()
                .id(target.getId())
                .passwordHash(passwordEncoder.encode(request.newPassword()))
                .version(request.version())
                .updatedBy(operatorUserId)
                .build();
        int updated = userMapper.updatePasswordWithOptimisticLock(updatePayload);
        if (updated == 0) {
            throw new BusinessException(OPTIMISTIC_LOCK_MESSAGE);
        }

        int sessionsRevoked = sessionTerminationService.invalidateAllSessions(target.getUsername());

        auditLogService.record(AuditLogCommand.builder()
                .module(AuditModule.ADMIN_USER)
                .action(AuditAction.RESET_PASSWORD)
                .targetType("USER")
                .targetId(target.getId())
                .targetLabel(target.getUsername())
                .afterData(new PasswordResetAuditSnapshot(true, sessionsRevoked))
                .actorUserId(operatorUserId)
                .build());

        // 嚴禁記錄明文密碼或 passwordHash
        log.info("Admin user password reset: operatorUserId={}, targetUserId={}", operatorUserId, target.getId());

        return getUserById(target.getId());
    }

    /**
     * 提前解除帳號的自動暫時鎖定（清零 {@code failed_login_count} 與 {@code locked_until}，不變更 {@code status}）。
     *
     * @param id             目標帳號 ID
     * @param operatorUserId 操作管理員帳號 ID
     * @return 更新完成之帳號詳情 DTO
     */
    @Transactional
    public AdminUserDetailResponse unlockUser(Long id, Long operatorUserId) {
        UserRecord target = userMapper
                .findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("查無此登入帳號"));

        userMapper.unlockTemporaryLock(target.getId(), operatorUserId);

        auditLogService.record(AuditLogCommand.builder()
                .module(AuditModule.ADMIN_USER)
                .action(AuditAction.UNLOCK)
                .targetType("USER")
                .targetId(target.getId())
                .targetLabel(target.getUsername())
                .beforeData(new UserUnlockAuditSnapshot(
                        target.getFailedLoginCount() == null ? 0 : target.getFailedLoginCount(),
                        target.getLockedUntil() == null ? "" : target.getLockedUntil().toString()))
                .afterData(new UserUnlockAuditSnapshot(0, ""))
                .actorUserId(operatorUserId)
                .build());

        log.info("Admin user temporary lock cleared: operatorUserId={}, targetUserId={}", operatorUserId, target.getId());
        return getUserById(target.getId());
    }

    private List<Long> resolveAndValidateRoleIds(List<String> roleCodes) {
        Set<String> normalized = normalizeCodes(roleCodes);
        if (normalized.isEmpty()) {
            throw new BusinessException("至少須指派一個有效角色");
        }
        List<Long> roleIds = new ArrayList<>(normalized.size());
        for (String roleCode : normalized) {
            Long roleId = roleMapper
                    .findIdByCode(roleCode)
                    .orElseThrow(() -> new BusinessException("查無指定角色代碼：" + roleCode));
            roleIds.add(roleId);
        }
        return roleIds;
    }

    private void validateBindableEmployee(Long employeeId) {
        if (employeeId == null) {
            return;
        }
        Employee employee = employeeMapper
                .findById(employeeId)
                .orElseThrow(() -> new BusinessException("查無指定員工主檔"));
        if (employee.getUserId() != null) {
            throw new BusinessException("該員工已綁定其他登入帳號");
        }
    }

    private Set<String> normalizeCodes(List<String> rawCodes) {
        Set<String> result = new LinkedHashSet<>();
        if (rawCodes != null) {
            for (String code : rawCodes) {
                if (code != null && !code.isBlank()) {
                    result.add(code.trim());
                }
            }
        }
        return result;
    }

    private AdminUserDetailResponse toDetailResponse(AdminUserRow row) {
        List<String> roles = userMapper.findRoleCodesByUserId(row.id());
        List<String> permissions = userMapper.findPermissionCodesByUserId(row.id());
        return adminUserConverter.toDetailResponse(row, roles, permissions);
    }

    private record UserStatusAuditSnapshot(@AuditField("帳號狀態") String status) {
    }

    private record UserRolesAuditSnapshot(@AuditField("持有角色") List<String> roles) {
    }

    private record PasswordResetAuditSnapshot(
            @AuditField("密碼已重設") boolean passwordReset,
            @AuditField("已撤銷工作階段") int sessionsRevoked) {
    }

    private record UserUnlockAuditSnapshot(
            @AuditField("連續登入失敗次數") int failedLoginCount,
            @AuditField("鎖定截止時間") String lockedUntil) {
    }
}
