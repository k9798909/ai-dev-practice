package com.staffhub.infra;

import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.exception.BusinessException;
import com.staffhub.common.exception.ResourceNotFoundException;
import com.staffhub.common.web.TraceIdContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

@TestComponent
@RestController
@RequestMapping("/api")
public class CoreInfraProbeController {

    public record SampleDto(Long id, String name, String observedMdcTraceId) {
    }

    public record ValidationProbeRequest(
            @NotBlank(message = "姓名不可為空") String name,

            @NotBlank(message = "Email 不可為空") @Email(message = "Email 格式不正確")
            String email) {
    }

    public record SessionProbeResponse(String sessionId, String username) {
    }

    private final HttpSessionSecurityContextRepository securityContextRepository =
            new HttpSessionSecurityContextRepository();

    private final Validator validator;

    public CoreInfraProbeController(Validator validator) {
        this.validator = validator;
    }

    @GetMapping("/test/ok")
    public ApiResponse<SampleDto> ok() {
        return ApiResponse.ok(new SampleDto(101L, "王小明", TraceIdContext.current()));
    }

    @GetMapping("/test/not-found")
    public ApiResponse<SampleDto> notFound() {
        throw new ResourceNotFoundException("查無員工編號 999");
    }

    @PostMapping("/test/validate")
    public ApiResponse<SampleDto> validate(@Valid @RequestBody ValidationProbeRequest request) {
        return ApiResponse.ok(new SampleDto(1L, request.name(), TraceIdContext.current()));
    }

    @GetMapping("/test/missing-param")
    public ApiResponse<String> missingParam(@RequestParam("keyword") String keyword) {
        return ApiResponse.ok(keyword);
    }

    @GetMapping("/test/type-mismatch/{id}")
    public ApiResponse<Long> typeMismatch(@PathVariable("id") Long id) {
        return ApiResponse.ok(id);
    }

    @GetMapping("/test/method-validation")
    public ApiResponse<Integer> methodValidation(
            @RequestParam("page") @Min(value = 1, message = "頁碼必須大於等於 1") int page) {
        return ApiResponse.ok(page);
    }

    @GetMapping("/test/constraint-violation")
    public ApiResponse<Void> constraintViolation() {
        Set<ConstraintViolation<ValidationProbeRequest>> violations =
                validator.validate(new ValidationProbeRequest("", "invalid-email"));
        throw new ConstraintViolationException(violations);
    }

    @GetMapping("/test/business-error")
    public ApiResponse<Void> businessError() {
        throw new BusinessException("特休餘額不足，無法送出申請");
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/test/admin-only")
    public ApiResponse<SampleDto> adminOnly() {
        return ApiResponse.ok(new SampleDto(999L, "管理員專區", TraceIdContext.current()));
    }

    @PostMapping("/test/mutate")
    public ApiResponse<SampleDto> mutate() {
        return ApiResponse.ok(new SampleDto(202L, "變更成功", TraceIdContext.current()));
    }

    @GetMapping("/test/unexpected-error")
    public ApiResponse<Void> unexpectedError() {
        throw new IllegalStateException(
                "SENSITIVE_SQL: SELECT password_hash FROM users WHERE ssn='A123456789' on 10.0.0.55:5432");
    }

    /**
     * Test-only probe mounted on the SecurityConfig-whitelisted POST /api/auth/login
     * to trigger real HttpSession creation and SecurityContext persistence through
     * Spring Session's SessionRepositoryFilter without modifying src/main.
     */
    @PostMapping("/auth/login")
    public ApiResponse<SessionProbeResponse> probeLogin(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(true);
        session.setAttribute("probeMarker", "staffhub-qa-session-test");

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "qa-employee", null, List.of(new SimpleGrantedAuthority("ROLE_EMPLOYEE"))));
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);

        return ApiResponse.ok(new SessionProbeResponse(session.getId(), "qa-employee"));
    }
}
