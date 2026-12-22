package com.staffhub.employee.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.apache.commons.lang3.StringUtils;

import java.time.LocalDate;
import java.util.Locale;

/**
 * 編輯員工主檔請求 DTO（強制攜帶 {@code version} 樂觀鎖版本號）。
 *
 * @param employeeNo   員工編號（2～32 字元，大寫英數、連字號與底線）
 * @param userId       綁定登入帳號 ID（選填，傳 {@code null} 表示解除綁定）
 * @param departmentId 所屬組織單位 ID
 * @param fullName     員工姓名
 * @param email        公司電子信箱
 * @param phone        聯絡電話或分機（選填）
 * @param jobTitle     職稱
 * @param hireDate     到職日期
 * @param version      預期樂觀鎖版本號
 */
public record UpdateEmployeeRequest(
        @NotBlank(message = "請輸入員工編號")
        @Size(min = 2, max = 32, message = "員工編號長度須介於 2 到 32 字元")
        @Pattern(
                regexp = "^[A-Z0-9][A-Z0-9_-]{1,31}$",
                message = "員工編號僅允許大寫英數字、連字號（-）與底線（_），且開頭須為英數字")
        String employeeNo,
        Long userId,
        @NotNull(message = "請選擇所屬組織單位") Long departmentId,
        @NotBlank(message = "請輸入員工姓名")
        @Size(max = 100, message = "員工姓名不可超過 100 字元")
        String fullName,
        @NotBlank(message = "請輸入公司電子信箱")
        @Email(message = "電子信箱格式不正確")
        @Size(max = 120, message = "電子信箱不可超過 120 字元")
        String email,
        @Size(max = 32, message = "聯絡電話不可超過 32 字元") String phone,
        @NotBlank(message = "請輸入職稱")
        @Size(max = 64, message = "職稱不可超過 64 字元")
        String jobTitle,
        @NotNull(message = "請選擇到職日期") LocalDate hireDate,
        @NotNull(message = "缺少版本號，請重新整理後再試")
        @PositiveOrZero(message = "版本號不可為負數")
        Long version) {

    /**
     * 正規化輸入欄位（去除前後空白、統一編號大寫與信箱小寫）。
     */
    public UpdateEmployeeRequest {
        employeeNo = employeeNo == null ? null : StringUtils.trim(employeeNo).toUpperCase(Locale.ROOT);
        fullName = StringUtils.trim(fullName);
        email = email == null ? null : StringUtils.trim(email).toLowerCase(Locale.ROOT);
        phone = StringUtils.trimToNull(phone);
        jobTitle = StringUtils.trim(jobTitle);
    }
}
