package com.staffhub.auth.controller;

import com.staffhub.auth.dto.AuthMetadataResponse;
import com.staffhub.auth.dto.ChangePasswordRequest;
import com.staffhub.auth.dto.CurrentUserResponse;
import com.staffhub.auth.dto.LoginRequest;
import com.staffhub.auth.security.StaffHubUserPrincipal;
import com.staffhub.auth.service.AuthService;
import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.api.ApiStatus;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 認證核心 REST 控制器，提供登入、登出與目前登入身分查詢端點（遵循 ADR-002 與 ADR-003）。
 */
@Tag(name = "認證與授權", description = "登入、登出、目前登入身分與角色權限 Metadata 查詢")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final SecurityContextRepository securityContextRepository;

    /**
     * 執行帳號密碼登入、防 Session Fixation 換發新 Session，並將 {@link SecurityContext} 持久化至 PostgreSQL Session。
     *
     * @param request      登入帳號與密碼請求 DTO
     * @param httpRequest  當前 HTTP 請求（用於管理 Session 換發）
     * @param httpResponse 當前 HTTP 回應（用於寫出安全 Session Cookie）
     * @return 成功信封（{@code status = "00"}）與目前使用者摘要（不含 {@code passwordHash}）
     */
    @PostMapping("/login")
    public ApiResponse<CurrentUserResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        AuthService.LoginResult loginResult = authService.login(request);

        // 防 Session Fixation：若請求原本帶有舊 Session，銷毀後建立全新 Session ID 以避免殘留舊狀態或遭固定攻擊
        HttpSession existingSession = httpRequest.getSession(false);
        if (existingSession != null) {
            existingSession.invalidate();
        }
        httpRequest.getSession(true);

        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(loginResult.authentication());
        SecurityContextHolder.setContext(securityContext);
        securityContextRepository.saveContext(securityContext, httpRequest, httpResponse);

        return ApiResponse.ok("登入成功", loginResult.currentUser());
    }

    /**
     * 查詢目前登入使用者的即時帳號狀態、角色代碼與細粒度功能權限碼。
     *
     * <p>操作者身分一律從後端 {@link SecurityContext} 取得；若資料庫查得帳號已非 {@code ACTIVE}，
     * 將立即銷毀當前 Session 並回傳 {@code HTTP 401} 與 {@code status = "401"}。
     *
     * @param authentication Spring Security 注入之目前登入認證物件
     * @param httpRequest    當前 HTTP 請求
     * @param httpResponse   當前 HTTP 回應
     * @return 啟用中回傳 {@code HTTP 200} 與使用者摘要；已停用／鎖定或失效則回傳 {@code HTTP 401}
     */
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<?>> me(
            Authentication authentication, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        return authService
                .findActiveCurrentUser(authentication)
                .<ResponseEntity<ApiResponse<?>>>map(user -> ResponseEntity.ok(ApiResponse.ok(user)))
                .orElseGet(() -> {
                    // 帳號遭停用或鎖定時立即銷毀 Session 與清空 SecurityContext，避免舊 Cookie 繼續存活
                    new SecurityContextLogoutHandler().logout(httpRequest, httpResponse, authentication);
                    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                            .body(ApiResponse.error(ApiStatus.UNAUTHORIZED));
                });
    }

    /**
     * 查詢全系統角色與功能權限碼之中文顯示 Metadata（非機密字典，供前端同步顯示名稱與說明）。
     *
     * @return 成功信封與角色／權限 Metadata DTO
     */
    @GetMapping("/metadata")
    public ApiResponse<AuthMetadataResponse> metadata() {
        return ApiResponse.ok(authService.getMetadata());
    }

    /**
     * 主動登出目前使用者，銷毀伺服器端 PostgreSQL Session 並清除安全上下文。
     *
     * @param authentication Spring Security 注入之目前登入認證物件
     * @param httpRequest    當前 HTTP 請求
     * @param httpResponse   當前 HTTP 回應
     * @return 成功信封（{@code status = "00"}，{@code data = null}）
     */
    @PostMapping("/logout")
    public ApiResponse<Void> logout(
            Authentication authentication, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        new SecurityContextLogoutHandler().logout(httpRequest, httpResponse, authentication);
        return ApiResponse.ok("登出成功", null);
    }

    /**
     * 本人自行修改密碼（驗證舊密碼、更新新密碼、清除 {@code must_change_password}），
     * 保留目前裝置 Session 並同步刷新 {@link SecurityContext}，同時踢除其他裝置的舊 Session。
     *
     * @param request        修改密碼請求 DTO
     * @param authentication 目前登入認證物件
     * @param httpRequest    當前 HTTP 請求
     * @param httpResponse   當前 HTTP 回應
     * @return 更新後的目前使用者摘要 DTO
     */
    @PostMapping("/change-password")
    public ApiResponse<CurrentUserResponse> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        if (authentication == null || !(authentication.getPrincipal() instanceof StaffHubUserPrincipal principal)) {
            throw new IllegalStateException("無法取得目前登入身分");
        }
        HttpSession currentSession = httpRequest.getSession(false);
        String currentSessionId = currentSession != null ? currentSession.getId() : null;

        AuthService.LoginResult result =
                authService.changeOwnPassword(principal.getUserId(), request, currentSessionId);

        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(result.authentication());
        SecurityContextHolder.setContext(securityContext);
        securityContextRepository.saveContext(securityContext, httpRequest, httpResponse);

        return ApiResponse.ok("密碼已更新", result.currentUser());
    }
}
