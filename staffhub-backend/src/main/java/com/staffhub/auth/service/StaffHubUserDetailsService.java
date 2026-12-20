package com.staffhub.auth.service;

import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.mapper.UserMapper;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/**
 * StaffHub 自訂 {@link UserDetailsService} 實作，從 PostgreSQL 載入帳號、角色與細粒度權限碼。
 *
 * <p>此服務註冊為正式 {@link UserDetailsService} Bean 後，即取代 Spring Boot 預設記憶體測試帳號機制。
 */
@Service
@RequiredArgsConstructor
public class StaffHubUserDetailsService implements UserDetailsService {

    private final UserMapper userMapper;

    /**
     * 依登入帳號查詢使用者主檔並組裝含角色與功能權限碼的 {@link StaffHubUserPrincipal}。
     *
     * @param username 登入帳號（前後空白會先正規化移除）
     * @return 可供 Spring Security 認證與序列化存 Session 的 {@link StaffHubUserPrincipal}
     * @throws UsernameNotFoundException 當帳號為空白或查無對應帳號時拋出
     */
    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        if (username == null || username.isBlank()) {
            throw new UsernameNotFoundException("帳號不可為空");
        }
        String normalizedUsername = username.trim().toLowerCase(Locale.ROOT);
        UserRecord user = userMapper
                .findByUsername(normalizedUsername)
                .orElseThrow(() -> new UsernameNotFoundException("查無登入帳號"));
        List<String> roles = userMapper.findRoleCodesByUserId(user.getId());
        List<String> permissions = userMapper.findPermissionCodesByUserId(user.getId());
        return new StaffHubUserPrincipal(
                user.getId(), user.getUsername(), user.getPasswordHash(), user.getStatus(), roles, permissions);
    }
}
