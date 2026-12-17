package com.staffhub.department.entity;

import com.staffhub.department.enums.DepartmentStatus;
import com.staffhub.department.enums.DepartmentUnitType;

import java.time.LocalDateTime;

/**
 * 對應 {@code departments} 資料表的不可變持久化查詢模型。
 *
 * <p>僅供後端組織服務與 Mapper 內部使用，嚴禁直接作為 Controller 對外回傳 DTO。
 *
 * @param id        組織單位技術主鍵 ID
 * @param code      組織代碼（全表唯一大寫代碼）
 * @param name      組織單位名稱
 * @param unitType  組織層級（公司／處／組）
 * @param parentId  上層組織單位 ID（邏輯關聯 {@code departments.id}，公司為 {@code null}）
 * @param status    組織業務狀態
 * @param version   樂觀鎖版本號
 * @param createdAt 資料建立時間（台灣時間 {@code Asia/Taipei}）
 * @param updatedAt 最後修改時間（台灣時間 {@code Asia/Taipei}）
 * @param createdBy 建立者帳號 ID（邏輯關聯 {@code users.id}）
 * @param updatedBy 最後修改者帳號 ID（邏輯關聯 {@code users.id}）
 */
public record Department(
        Long id,
        String code,
        String name,
        DepartmentUnitType unitType,
        Long parentId,
        DepartmentStatus status,
        Long version,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        Long createdBy,
        Long updatedBy) {
}
