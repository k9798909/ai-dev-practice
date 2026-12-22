package com.staffhub.config;

import com.staffhub.auth.constant.PermissionCodes;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AccountExpiredException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.config.annotation.web.configurers.SessionManagementConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import tools.jackson.databind.json.JsonMapper;

/**
 * StaffHub 後端安全組態（遵循 ADR-002 與 ADR-003）。
 *
 * <p>核心安全策略：預設拒絕（Deny by Default）、Stateful Session Cookie 搭配 Session Fixation 防護、
 * SPA CSRF 防護（{@code XSRF-TOKEN} 非 HttpOnly ＋ {@code SameSite=Lax}）、BCrypt 密碼雜湊、
 * 先驗證密碼後檢查帳號狀態之防帳號枚舉策略，以及統一 JSON 格式之 {@code 401}／{@code 403} 錯誤回應。
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    /**
     * 註冊密碼雜湊器，統一採用 {@link BCryptPasswordEncoder}。
     *
     * @return BCrypt 密碼編碼器
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * 顯式註冊 {@link DaoAuthenticationProvider}，將帳號鎖定與停用檢查延後至 BCrypt 密碼驗證通過後執行。
     *
     * <p>若保留預設前檢查（Pre-Authentication Checks），攻擊者對 {@code DISABLED}／{@code LOCKED} 帳號嘗試錯誤密碼時
     * 會收到異於「帳號或密碼錯誤」之訊息而導致帳號枚舉漏洞；改為密碼比對通過後再執行狀態檢查即可徹底堵住此風險。
     *
     * @param userDetailsService StaffHub 自訂使用者載入服務
     * @param passwordEncoder    BCrypt 密碼編碼器
     * @return 具防帳號枚舉檢查順序的 {@link DaoAuthenticationProvider}
     */
    @Bean
    public DaoAuthenticationProvider daoAuthenticationProvider(
            UserDetailsService userDetailsService, PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        // 跳過密碼比對前的帳號狀態檢查，避免錯誤密碼揭露停用或鎖定帳號的存在性
        provider.setPreAuthenticationChecks(user -> {});
        provider.setPostAuthenticationChecks(user -> {
            if (!user.isAccountNonLocked()) {
                throw new LockedException("User account is locked");
            }
            if (!user.isEnabled()) {
                throw new DisabledException("User account is disabled");
            }
            if (!user.isAccountNonExpired()) {
                throw new AccountExpiredException("User account has expired");
            }
            if (!user.isCredentialsNonExpired()) {
                throw new CredentialsExpiredException("User credentials have expired");
            }
        });
        return provider;
    }

    /**
     * 暴露 Spring Security {@link AuthenticationManager} Bean，供 REST 登入服務驗證帳號密碼。
     *
     * @param authenticationConfiguration Spring Security 認證組態
     * @return 系統共用 {@link AuthenticationManager}
     * @throws Exception 取得認證管理器失敗時拋出
     */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authenticationConfiguration)
            throws Exception {
        return authenticationConfiguration.getAuthenticationManager();
    }

    /**
     * 顯式註冊 {@link HttpSessionSecurityContextRepository}，供安全過濾鏈與登入控制器共用並持久化
     * {@code SecurityContext} 至 Spring Session JDBC。
     *
     * @return 基於 {@code HttpSession} 之安全上下文儲存庫
     */
    @Bean
    public SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /**
     * 建立主 HTTP 安全過濾鏈。
     *
     * @param http                      Spring Security HTTP 組態建構器
     * @param authenticationEntryPoint  未登入 {@code 401} JSON 處理器
     * @param accessDeniedHandler       無權限／CSRF 失敗 {@code 403} JSON 處理器
     * @param securityContextRepository 共用安全上下文儲存庫
     * @return 組態完成的 {@link SecurityFilterChain}
     * @throws Exception 安全過濾鏈建立失敗時拋出
     */
    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            ApiAuthenticationEntryPoint authenticationEntryPoint,
            ApiAccessDeniedHandler accessDeniedHandler,
            SecurityContextRepository securityContextRepository,
            JsonMapper jsonMapper,
            @Value("${springdoc.api-docs.enabled:false}") boolean openApiEnabled)
            throws Exception {
        // SPA 前端須讀取 XSRF-TOKEN Cookie 並於變更類請求帶入 X-XSRF-TOKEN Header，同時顯式鎖定 SameSite=Lax
        CookieCsrfTokenRepository csrfTokenRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfTokenRepository.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));

        return http.csrf(csrf -> csrf.csrfTokenRepository(csrfTokenRepository)
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
                // 掛載於 BasicAuthenticationFilter 之後（位於 CsrfFilter 之後），確保請求處理前即強制觸發 XSRF-TOKEN Cookie 下發
                .addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class)
                // 強制改密後端護欄：mustChangePassword=true 時僅放行白名單認證端點
                .addFilterAfter(new MustChangePasswordFilter(jsonMapper), CsrfCookieFilter.class)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                // 純 REST API 無表單登入跳轉，停用 RequestCache 避免未登入 401 請求寫入無用匿名 Session（防 Session 膨脹）
                .requestCache(RequestCacheConfigurer::disable)
                .securityContext(sc -> sc.securityContextRepository(securityContextRepository))
                .sessionManagement(session ->
                        session.sessionFixation(SessionManagementConfigurer.SessionFixationConfigurer::changeSessionId))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(HttpMethod.GET, "/api/auth/csrf")
                            .permitAll()
                            .requestMatchers(HttpMethod.POST, "/api/auth/login")
                            .permitAll();
                    // 僅於 dev / test（springdoc.api-docs.enabled=true）暴露 OpenAPI 與 Swagger UI；prod 嚴格關閉
                    if (openApiEnabled) {
                        auth.requestMatchers(
                                        HttpMethod.GET,
                                        "/v3/api-docs",
                                        "/v3/api-docs/**",
                                        "/swagger-ui.html",
                                        "/swagger-ui/**")
                                .permitAll();
                    }
                    // 稽核日誌查詢改以獨立權限碼 audit:read 把關（必須置於 /api/admin/** 之前）
                    auth.requestMatchers(HttpMethod.GET, "/api/admin/audit-logs", "/api/admin/audit-logs/**")
                            .hasAuthority(PermissionCodes.AUDIT_READ)
                            .requestMatchers("/api/admin/**")
                            .hasAuthority(PermissionCodes.SYSTEM_ADMIN)
                            .anyRequest()
                            .authenticated();
                })
                .exceptionHandling(ex ->
                        ex.authenticationEntryPoint(authenticationEntryPoint).accessDeniedHandler(accessDeniedHandler))
                .build();
    }
}
