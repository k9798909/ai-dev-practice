package com.staffhub.auth.security;

import com.staffhub.auth.enums.UserStatus;
import lombok.Getter;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * StaffHub 已認證使用者的安全主體（Principal），實作 {@link UserDetails}、{@link CredentialsContainer} 與 {@link Serializable}。
 *
 * <p>本物件會隨 {@code SecurityContext} 序列化存入 PostgreSQL {@code SPRING_SESSION_ATTRIBUTES}，因此固定宣告
 * {@code serialVersionUID}，並透過 {@link #eraseCredentials()} 在認證完成後立即清除記憶體中的密碼雜湊，避免雜湊殘留於 Session。
 * 授權集合同時載入功能權限碼（如 {@code employee:read}）與 {@code ROLE_<角色代碼>}（如 {@code ROLE_IT_ADMIN}），
 * 兼顧新式 {@code hasAuthority(...)} 與相容既有 {@code hasRole(...)} 檢查。
 */
public final class StaffHubUserPrincipal implements UserDetails, CredentialsContainer, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Getter
    private final Long userId;

    private final String username;

    private String password;

    @Getter
    private final UserStatus status;

    @Getter
    private final boolean mustChangePassword;

    @Getter
    private final List<String> roles;

    @Getter
    private final List<String> permissions;

    private final List<GrantedAuthority> authorities;

    /**
     * 建立不可變權限集合的 StaffHub 安全主體。
     *
     * @param userId      帳號主鍵 ID
     * @param username    登入帳號名稱
     * @param password    BCrypt 密碼雜湊值（認證完成後將由 {@link #eraseCredentials()} 清除）
     * @param status      帳號狀態
     * @param roles       角色代碼清單（如 {@code IT_ADMIN}、{@code HR_MANAGER}）
     * @param permissions 功能權限碼清單（如 {@code employee:read}）
     */
    public StaffHubUserPrincipal(
            Long userId,
            String username,
            String password,
            UserStatus status,
            List<String> roles,
            List<String> permissions) {
        this(userId, username, password, status, false, roles, permissions);
    }

    /**
     * 建立含強制改密旗標之不可變權限集合安全主體。
     *
     * @param userId             帳號主鍵 ID
     * @param username           登入帳號名稱
     * @param password           BCrypt 密碼雜湊值（認證完成後將由 {@link #eraseCredentials()} 清除）
     * @param status             帳號狀態
     * @param mustChangePassword 是否必須先修改密碼
     * @param roles              角色代碼清單（如 {@code IT_ADMIN}、{@code HR_MANAGER}）
     * @param permissions        功能權限碼清單（如 {@code employee:read}）
     */
    public StaffHubUserPrincipal(
            Long userId,
            String username,
            String password,
            UserStatus status,
            boolean mustChangePassword,
            List<String> roles,
            List<String> permissions) {
        this.userId = Objects.requireNonNull(userId, "userId must not be null");
        this.username = Objects.requireNonNull(username, "username must not be null");
        this.password = password;
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.mustChangePassword = mustChangePassword;
        this.roles = (roles == null) ? List.of() : List.copyOf(roles);
        this.permissions = (permissions == null) ? List.of() : List.copyOf(permissions);
        this.authorities = buildAuthorities(this.roles, this.permissions);
    }

    /**
     * 回傳此使用者同時包含功能權限碼與 {@code ROLE_<代碼>} 的不可變授權集合。
     *
     * @return 不可變 {@link GrantedAuthority} 集合
     */
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    /**
     * 回傳供認證比對使用之密碼雜湊；認證完成後會被清除為 {@code null}。
     *
     * @return 密碼雜湊值或 {@code null}
     */
    @Override
    public String getPassword() {
        return password;
    }

    /**
     * 回傳登入帳號名稱（同時供 Spring Session JDBC 寫入 {@code SPRING_SESSION.PRINCIPAL_NAME}）。
     *
     * @return 登入帳號名稱
     */
    @Override
    public String getUsername() {
        return username;
    }

    /**
     * 回傳帳號是否未過期（目前無帳號到期機制，固定回傳 {@code true}）。
     *
     * @return 固定 {@code true}
     */
    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    /**
     * 檢查帳號是否未被鎖定（狀態不為 {@link UserStatus#LOCKED}）。
     *
     * @return 未鎖定回傳 {@code true}，已鎖定回傳 {@code false}
     */
    @Override
    public boolean isAccountNonLocked() {
        return status != UserStatus.LOCKED;
    }

    /**
     * 回傳密碼憑證是否未過期（目前無密碼強制定期失效機制，固定回傳 {@code true}）。
     *
     * @return 固定 {@code true}
     */
    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    /**
     * 檢查帳號是否未遭停用（狀態不為 {@link UserStatus#DISABLED}）。
     *
     * @return 未停用回傳 {@code true}，已停用回傳 {@code false}
     */
    @Override
    public boolean isEnabled() {
        return status != UserStatus.DISABLED;
    }

    /**
     * 於認證通過後立即清除密碼欄位，防止密碼雜湊被序列化寫入 PostgreSQL Session。
     */
    @Override
    public void eraseCredentials() {
        this.password = null;
    }

    /**
     * 覆寫字串表示法，確保不包含任何密碼或憑證資訊。
     *
     * @return 不含密碼的安全主體摘要
     */
    @Override
    public String toString() {
        return "StaffHubUserPrincipal[userId=" + userId + ", username=" + username + ", status=" + status + ", roles="
                + roles + "]";
    }

    private static List<GrantedAuthority> buildAuthorities(List<String> roles, List<String> permissions) {
        List<GrantedAuthority> combined = new ArrayList<>(roles.size() + permissions.size());
        // 同時注入功能權限碼與 ROLE_<角色代碼>，支援 @PreAuthorize("hasAuthority(...)") 與 hasRole(...)
        for (String permission : permissions) {
            combined.add(new SimpleGrantedAuthority(permission));
        }
        for (String role : roles) {
            combined.add(new SimpleGrantedAuthority("ROLE_" + role));
        }
        return List.copyOf(combined);
    }
}
