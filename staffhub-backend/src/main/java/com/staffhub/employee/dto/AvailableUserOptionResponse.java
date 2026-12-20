package com.staffhub.employee.dto;

import com.staffhub.auth.enums.UserStatus;

/**
 * 尚未綁定員工主檔之可選登入帳號下拉選項 DTO（嚴格隔離 {@code password_hash} 等機密欄位）。
 *
 * @param id       帳號主鍵 ID
 * @param username 登入帳號名稱
 * @param status   帳號狀態
 */
public record AvailableUserOptionResponse(Long id, String username, UserStatus status) {
}
