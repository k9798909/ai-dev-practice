package com.staffhub.auth.service;

import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.mapper.UserMapper;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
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
        boolean tempLocked = user.getLockedUntil() != null && user.getLockedUntil().isAfter(LocalDateTime.now());
        boolean mustChangePassword = Boolean.TRUE.equals(user.getMustChangePassword());
        StaffHubUserPrincipal principal = new StaffHubUserPrincipal(
                user.getId(),
                user.getUsername(),
                user.getPasswordHash(),
                user.getStatus(),
                mustChangePassword,
                roles,
                permissions);
        if (tempLocked) {
            return new TempLockedUserPrincipal(principal);
        }
        return principal;
    }

    /**
     * 暫時鎖定包裝類：維持與 {@link StaffHubUserPrincipal} 相同密碼驗證流程，僅於密碼正確後觸發鎖定例外。
     */
    public static final class TempLockedUserPrincipal implements UserDetails, org.springframework.security.core.CredentialsContainer {
        private final StaffHubUserPrincipal delegate;

        public TempLockedUserPrincipal(StaffHubUserPrincipal delegate) {
            this.delegate = delegate;
        }

        public StaffHubUserPrincipal getDelegate() {
            return delegate;
        }

        @Override
        public java.util.Collection<? extends org.springframework.security.core.GrantedAuthority> getAuthorities() {
            return delegate.getAuthorities();
        }

        @Override
        public String getPassword() {
            return delegate.getPassword();
        }

        @Override
        public String getUsername() {
            return delegate.getUsername();
        }

        @Override
        public boolean isAccountNonExpired() {
            return delegate.isAccountNonExpired();
        }

        @Override
        public boolean isAccountNonLocked() {
            return false;
        }

        @Override
        public boolean isCredentialsNonExpired() {
            return delegate.isCredentialsNonExpired();
        }

        @Override
        public boolean isEnabled() {
            return delegate.isEnabled();
        }

        @Override
        public void eraseCredentials() {
            delegate.eraseCredentials();
        }
    }
}
