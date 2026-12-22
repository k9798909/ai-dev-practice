package com.staffhub.auth.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 帳號登入安全策略設定（對應 {@code staffhub.security.login.*}）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "staffhub.security.login")
public class LoginSecurityProperties {

    /** 單一帳號連續密碼錯誤達此閾值即自動暫時鎖定（預設 5 次）。 */
    private int maxFailedAttempts = 5;

    /** 自動暫時鎖定持續分鐘數（預設 15 分鐘）。 */
    private int lockDurationMinutes = 15;
}
