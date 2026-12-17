package com.staffhub.infra;

import com.staffhub.common.api.ApiResponse;
import com.staffhub.common.exception.BusinessException;
import com.staffhub.common.exception.ResourceNotFoundException;
import com.staffhub.common.web.TraceIdContext;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

/**
 * Spec-001 核心基礎設施整合測試專用探針控制器。
 */
@TestComponent
@RestController
@RequestMapping("/api")
public class CoreInfraProbeController {

    /**
     * 範例成功回應測試 DTO。
     *
     * @param id               編號
     * @param name             名稱
     * @param observedMdcTraceId 控制器內觀察到的 MDC traceId
     */
    public record SampleDto(Long id, String name, String observedMdcTraceId) {
    }

    /**
     * 參數驗證探針請求 DTO。
     *
     * @param name  姓名
     * @param email 電子信箱
     */
    public record ValidationProbeRequest(
            @NotBlank(message = "姓名不可為空") String name,
            @NotBlank(message = "Email 不可為空") @Email(message = "Email 格式不正確") String email) {
    }

    private final Validator validator;

    /**
     * 建立探針控制器。
     *
     * @param validator Bean Validation 驗證器
     */
    public CoreInfraProbeController(Validator validator) {
        this.validator = validator;
    }

    /**
     * 回傳成功測試回應。
     *
     * @return 成功信封
     */
    @GetMapping("/test/ok")
    public ApiResponse<SampleDto> ok() {
        return ApiResponse.ok(new SampleDto(101L, "王小明", TraceIdContext.current()));
    }

    /**
     * 觸發查無業務資料例外。
     *
     * @return 不會正常回傳
     */
    @GetMapping("/test/not-found")
    public ApiResponse<SampleDto> notFound() {
        throw new ResourceNotFoundException("查無員工編號 999");
    }

    /**
     * 測試請求 Body 參數驗證。
     *
     * @param request 驗證請求
     * @return 成功信封
     */
    @PostMapping("/test/validate")
    public ApiResponse<SampleDto> validate(@Valid @RequestBody ValidationProbeRequest request) {
        return ApiResponse.ok(new SampleDto(1L, request.name(), TraceIdContext.current()));
    }

    /**
     * 測試缺少必要查詢參數。
     *
     * @param keyword 關鍵字
     * @return 成功信封
     */
    @GetMapping("/test/missing-param")
    public ApiResponse<String> missingParam(@RequestParam("keyword") String keyword) {
        return ApiResponse.ok(keyword);
    }

    /**
     * 測試路徑參數型別轉換錯誤。
     *
     * @param id 編號
     * @return 成功信封
     */
    @GetMapping("/test/type-mismatch/{id}")
    public ApiResponse<Long> typeMismatch(@PathVariable("id") Long id) {
        return ApiResponse.ok(id);
    }

    /**
     * 測試方法層級參數驗證。
     *
     * @param page 頁碼
     * @return 成功信封
     */
    @GetMapping("/test/method-validation")
    public ApiResponse<Integer> methodValidation(
            @RequestParam("page") @Min(value = 1, message = "頁碼必須大於等於 1") int page) {
        return ApiResponse.ok(page);
    }

    /**
     * 測試 ConstraintViolationException 處理。
     *
     * @return 不會正常回傳
     */
    @GetMapping("/test/constraint-violation")
    public ApiResponse<Void> constraintViolation() {
        Set<ConstraintViolation<ValidationProbeRequest>> violations =
                validator.validate(new ValidationProbeRequest("", "invalid-email"));
        throw new ConstraintViolationException(violations);
    }

    /**
     * 測試業務規則例外。
     *
     * @return 不會正常回傳
     */
    @GetMapping("/test/business-error")
    public ApiResponse<Void> businessError() {
        throw new BusinessException("特休餘額不足，無法送出申請");
    }

    /**
     * 測試 {@code hasRole('ADMIN')} 方法授權保護。
     *
     * @return 成功信封
     */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/test/admin-only")
    public ApiResponse<SampleDto> adminOnly() {
        return ApiResponse.ok(new SampleDto(999L, "管理員專區", TraceIdContext.current()));
    }

    /**
     * 測試需 CSRF 保護之變更端點。
     *
     * @return 成功信封
     */
    @PostMapping("/test/mutate")
    public ApiResponse<SampleDto> mutate() {
        return ApiResponse.ok(new SampleDto(202L, "變更成功", TraceIdContext.current()));
    }

    /**
     * 測試未預期系統例外脫敏輸出。
     *
     * @return 不會正常回傳
     */
    @GetMapping("/test/unexpected-error")
    public ApiResponse<Void> unexpectedError() {
        throw new IllegalStateException(
                "SENSITIVE_SQL: SELECT password_hash FROM users WHERE ssn='A123456789' on 10.0.0.55:5432");
    }
}
