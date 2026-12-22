package com.staffhub.auth.entity;

import com.staffhub.auth.enums.UserStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.time.LocalDateTime;

/**
 * 對應 {@code users} 資料表的持久化實體模型。
 *
 * <p>僅供後端認證與權限服務內部讀寫使用（支援 MyBatis 物件參數綁定與 {@code useGeneratedKeys} 主鍵回填），
 * 嚴禁直接作為 Controller 對外回傳 DTO，並透過 {@code @ToString(exclude = "passwordHash")} 避免日誌洩漏密碼雜湊。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = "passwordHash")
public class UserRecord {

    private Long id;
    private String username;
    private String passwordHash;
    private UserStatus status;
    private LocalDateTime lastLoginAt;
    private Boolean mustChangePassword;
    private LocalDateTime passwordChangedAt;
    private Integer failedLoginCount;
    private LocalDateTime lockedUntil;
    private Long version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long createdBy;
    private Long updatedBy;
}
