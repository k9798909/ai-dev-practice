package com.staffhub.config;

import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.api.ApiStatus;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 強制改密安全過濾器（對應 Spec-008）。
 *
 * <p>當已登入帳號的 {@code mustChangePassword = true} 時，除白名單端點外，
 * 一律於後端強制回傳 {@code HTTP 403} JSON 信封，避免繞過前端路由守衛直接呼叫業務 API。
 */
@RequiredArgsConstructor
public class MustChangePasswordFilter extends OncePerRequestFilter {

    private static final String FORCE_CHANGE_MESSAGE = "請先修改初始密碼後再繼續操作";

    private final JsonMapper jsonMapper;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String path = request.getServletPath();
        if (path != null && path.startsWith("/api/") && !isAllowedPath(request.getMethod(), path)) {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication != null
                    && authentication.isAuthenticated()
                    && authentication.getPrincipal() instanceof StaffHubUserPrincipal principal
                    && principal.isMustChangePassword()) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                jsonMapper.writeValue(
                        response.getWriter(), ApiResponse.error(ApiStatus.FORBIDDEN, FORCE_CHANGE_MESSAGE));
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private static boolean isAllowedPath(String method, String path) {
        if (HttpMethod.GET.matches(method)) {
            return "/api/auth/me".equals(path) || "/api/auth/csrf".equals(path);
        }
        if (HttpMethod.POST.matches(method)) {
            return "/api/auth/change-password".equals(path)
                    || "/api/auth/logout".equals(path)
                    || "/api/auth/login".equals(path);
        }
        return false;
    }
}
