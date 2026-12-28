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
 * 人資年度批次初始化假別額度請求 DTO（已存在紀錄預設略過不覆蓋）。
 */
public record BatchInitLeaveBalanceRequest(
        @NotNull(message = "請指定年度")
        @Min(value = 2000, message = "年度不可小於 2000")
        @Max(value = 2100, message = "年度不可大於 2100")
        Integer year,
        @NotBlank(message = "請選擇假別")
        @Size(max = 32, message = "假別代碼長度不可超過 32 字")
        String leaveType,
        @NotNull(message = "請輸入預設核給天數")
        @DecimalMin(value = "0.0", message = "預設核給天數不可小於 0")
        @DecimalMax(value = "9999.9", message = "預設核給天數不可超過 9999.9")
        @Digits(integer = 4, fraction = 1, message = "預設核給天數最多一位小數")
        BigDecimal defaultEntitledDays,
        Long departmentId,
        @Size(max = 300, message = "備註不可超過 300 字")
        String reason) {}
