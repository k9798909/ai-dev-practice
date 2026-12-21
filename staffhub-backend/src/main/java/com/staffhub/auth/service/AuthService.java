package com.staffhub.auth.service;

import com.staffhub.auth.dto.AuthMetadataResponse;
import com.staffhub.auth.dto.CurrentUserResponse;
import com.staffhub.auth.dto.LoginRequest;
import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.mapper.RoleMapper;
import com.staffhub.auth.mapper.UserMapper;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 認證核心業務服務，負責帳密驗證、防帳號枚舉、帳號狀態攔截、最後登入時間更新與目前使用者即時查詢。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    /**
     * 帳號不存在或密碼錯誤時統一對外回傳之模糊訊息（防帳號枚舉）。
     */
    public static final String INVALID_CREDENTIALS_MESSAGE = "帳號或密碼錯誤";

    /**
     * 帳號遭停用或鎖定時對外回傳之業務提示訊息。
     */
    public static final String ACCOUNT_UNAVAILABLE_MESSAGE = "帳號已停用或鎖定，請聯繫系統管理員";

    private static final Pattern CONTROL_CHAR_PATTERN = Pattern.compile("[\\r\\n\\p{Cntrl}]");

    private final AuthenticationManager authenticationManager;
    private final UserMapper userMapper;
    private final RoleMapper roleMapper;

    /**
     * 封裝登入認證通過後之安全憑證與對外使用者摘要。
     *
     * @param authentication 已通過認證之 Spring Security {@link Authentication}
     * @param currentUser    不含機密欄位之目前使用者回應 DTO
     */
    public record LoginResult(Authentication authentication, CurrentUserResponse currentUser) {
    }

    /**
     * 驗證登入帳號密碼、檢查帳號狀態並更新 {@code users.last_login_at}。
     *
     * <p>業務與併發安全規則：
     * <ul>
     *   <li>{@code username} 去除前後空白後驗證。</li>
     *   <li>帳號不存在或密碼不符（含停用／鎖定帳號輸入錯誤密碼）一律拋出相同訊息之 {@link BusinessException}，防止帳號枚舉。</li>
     *   <li>僅於密碼驗證通過後，若帳號狀態為 {@code DISABLED} 或 {@code LOCKED} 才明確拒絕登入。</li>
     *   <li>刻意不加 {@code @Transactional}，避免 CPU 密集型 BCrypt 雜湊運算全程佔用資料庫連線池連線。</li>
     * </ul>
     *
     * @param request 登入請求 DTO
     * @return 包含已認證憑證與使用者摘要之 {@link LoginResult}
     * @throws BusinessException 當帳密不符、帳號不存在或帳號已停用／鎖定時拋出
     */
    public LoginResult login(LoginRequest request) {
        // 統一轉小寫與去空白，對齊帳號開通規則並確保 SessionTerminationService 的 principalName 一致
        String normalizedUsername = request.username().trim().toLowerCase(Locale.ROOT);
        String safeLogUsername = sanitizeForLog(normalizedUsername);
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(normalizedUsername, request.password()));
        } catch (DisabledException | LockedException ex) {
            log.warn("Login rejected for unavailable account: username={}", safeLogUsername);
            throw new BusinessException(ACCOUNT_UNAVAILABLE_MESSAGE);
        } catch (AuthenticationException ex) {
            // 防帳號枚舉：帳號不存在與任何密碼錯誤情境統一回傳相同模糊錯誤訊息
            log.warn("Login failed due to invalid credentials: username={}", safeLogUsername);
            throw new BusinessException(INVALID_CREDENTIALS_MESSAGE);
        }

        if (!(authentication.getPrincipal() instanceof StaffHubUserPrincipal principal)) {
            throw new IllegalStateException("Unexpected authenticated principal type");
        }
        userMapper.updateLastLoginAt(principal.getUserId());
        log.info(
                "User authenticated successfully: userId={}, username={}",
                principal.getUserId(),
                sanitizeForLog(principal.getUsername()));

        CurrentUserResponse currentUser = new CurrentUserResponse(
                principal.getUserId(),
                principal.getUsername(),
                principal.getStatus(),
                principal.getRoles(),
                principal.getPermissions());
        return new LoginResult(authentication, currentUser);
    }

    /**
     * 依據後端 {@link Authentication} 即時向資料庫查詢目前登入使用者的最新狀態、角色與權限碼。
     *
     * <p>若帳號在資料庫中已不存在或已非 {@code ACTIVE}（例如剛遭停用或鎖定），回傳 {@link Optional#empty()}
     * 供呼叫端立即銷毀 Session 並回傳 {@code HTTP 401}。
     *
     * @param authentication 當前請求之 Spring Security 認證物件
     * @return 若帳號仍為啟用狀態則回傳最新 {@link CurrentUserResponse}，否則回傳 {@link Optional#empty()}
     */
    @Transactional(readOnly = true)
    public Optional<CurrentUserResponse> findActiveCurrentUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return Optional.empty();
        }

        Optional<UserRecord> userRecord;
        if (authentication.getPrincipal() instanceof StaffHubUserPrincipal principal) {
            userRecord = userMapper.findById(principal.getUserId());
        } else if (authentication.getName() != null && !authentication.getName().isBlank()) {
            userRecord = userMapper.findByUsername(authentication.getName());
        } else {
            return Optional.empty();
        }

        if (userRecord.isEmpty() || !userRecord.get().getStatus().isActive()) {
            return Optional.empty();
        }

        UserRecord activeUser = userRecord.get();
        List<String> roles = userMapper.findRoleCodesByUserId(activeUser.getId());
        List<String> permissions = userMapper.findPermissionCodesByUserId(activeUser.getId());
        return Optional.of(new CurrentUserResponse(
                activeUser.getId(), activeUser.getUsername(), activeUser.getStatus(), roles, permissions));
    }

    /**
     * 查詢全系統所有角色與功能權限碼的中文顯示 Metadata（供前端同步顯示，不含敏感資料）。
     *
     * @return 角色與權限 Metadata DTO
     */
    @Transactional(readOnly = true)
    public AuthMetadataResponse getMetadata() {
        List<AuthMetadataResponse.RoleMetadataItem> roles = roleMapper.findAllRoles().stream()
                .map(role -> new AuthMetadataResponse.RoleMetadataItem(
                        role.getCode(), role.getName(), role.getDescription()))
                .toList();
        List<AuthMetadataResponse.PermissionMetadataItem> permissions = roleMapper.findAllPermissions().stream()
                .map(perm -> new AuthMetadataResponse.PermissionMetadataItem(
                        perm.getCode(), perm.getName(), resolveModuleDescription(perm.getModule())))
                .toList();
        return new AuthMetadataResponse(roles, permissions);
    }

    private static String resolveModuleDescription(String module) {
        if (module == null || module.isBlank()) {
            return "";
        }
        return switch (module) {
            case "employee" -> "員工資料與組織範圍模組";
            case "department" -> "組織架構與部門主管模組";
            case "system" -> "系統帳號、角色與參數管理模組";
            default -> module;
        };
    }

    private static String sanitizeForLog(String value) {
        if (value == null) {
            return "";
        }
        // 移除換行與控制字元以防止 Log Forging 偽造日誌紀錄
        return CONTROL_CHAR_PATTERN.matcher(value).replaceAll("_");
    }
}
