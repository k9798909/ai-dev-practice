package com.staffhub.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.SessionManagementConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

/**
 * StaffHub 後端安全組態（遵循 ADR-002 與 ADR-003）。
 *
 * <p>核心安全策略：預設拒絕（Deny by Default）、Stateful Session Cookie 搭配 Session Fixation 防護、
 * SPA CSRF 防護（{@code XSRF-TOKEN} 非 HttpOnly ＋ {@code SameSite=Lax}）、BCrypt 密碼雜湊，
 * 以及統一 JSON 格式之 {@code 401}／{@code 403} 錯誤回應。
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
     * 建立主 HTTP 安全過濾鏈。
     *
     * @param http                     Spring Security HTTP 組態建構器
     * @param authenticationEntryPoint 未登入 {@code 401} JSON 處理器
     * @param accessDeniedHandler      無權限／CSRF 失敗 {@code 403} JSON 處理器
     * @return 組態完成的 {@link SecurityFilterChain}
     * @throws Exception 安全過濾鏈建立失敗時拋出
     */
    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            ApiAuthenticationEntryPoint authenticationEntryPoint,
            ApiAccessDeniedHandler accessDeniedHandler)
            throws Exception {
        // SPA 前端須讀取 XSRF-TOKEN Cookie 並於變更類請求帶入 X-XSRF-TOKEN Header，同時顯式鎖定 SameSite=Lax
        CookieCsrfTokenRepository csrfTokenRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfTokenRepository.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));

        return http.csrf(csrf -> csrf.csrfTokenRepository(csrfTokenRepository)
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionFixation(SessionManagementConfigurer.SessionFixationConfigurer::changeSessionId))
                .authorizeHttpRequests(auth -> auth.requestMatchers(HttpMethod.GET, "/api/auth/csrf")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .exceptionHandling(ex ->
                        ex.authenticationEntryPoint(authenticationEntryPoint).accessDeniedHandler(accessDeniedHandler))
                .build();
    }
}
