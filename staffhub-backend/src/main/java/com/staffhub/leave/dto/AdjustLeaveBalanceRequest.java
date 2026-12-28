package com.staffhub.leave.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 人資單筆核給或調整員工年度假別額度請求 DTO。
 */
public record AdjustLeaveBalanceRequest(
        @NotNull(message = "請指定員工 ID")
        Long employeeId,
        @NotNull(message = "請指定年度")
        @Min(value = 2000, message = "年度不可小於 2000")
        @Max(value = 2100, message = "年度不可大於 2100")
        Integer year,
        @NotBlank(message = "請選擇假別")
        @Size(max = 32, message = "假別代碼長度不可超過 32 字")
        String leaveType,
        @NotNull(message = "請輸入核給總天數")
        @DecimalMin(value = "0.0", message = "核給天數不可小於 0")
        @DecimalMax(value = "9999.9", message = "核給天數不可超過 9999.9")
        @Digits(integer = 4, fraction = 1, message = "核給天數最多一位小數")
        BigDecimal entitledDays,
        @NotBlank(message = "請填寫核給或調整原因")
        @Size(max = 300, message = "原因不可超過 300 字")
        String reason,
        Integer expectedVersion) {}
