package com.staffhub.auth.seed;

import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.enums.UserStatus;
import com.staffhub.auth.mapper.RoleMapper;
import com.staffhub.auth.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 本機開發環境專屬（{@code dev} Profile）測試帳號種子初始化器。
 *
 * <p>依 Spec-002 安全規範，測試帳號與密碼嚴禁寫入正式 Flyway Migration SQL；
 * 本元件僅在 {@code dev} 環境啟動時以冪等方式建立 {@code it-admin}／{@code boss}／{@code hr-manager}／
 * {@code hr-staff}／{@code manager}／{@code employee}／{@code super} 七組開發測試帳號，若帳號已存在則跳過且不覆寫，
 * 並嚴禁於日誌輸出任何明文密碼。
 * {@code super} 僅供本機開發測試使用，藉由疊加既有角色（不改動正式 RBAC 角色字典）取得全部 7 個權限碼。
 */
@Slf4j
@Component
@Profile("dev")
@RequiredArgsConstructor
public class DevDataSeeder implements ApplicationRunner {

    private static final List<SeedAccount> DEFAULT_ACCOUNTS = List.of(
            new SeedAccount("it-admin", List.of("IT_ADMIN", "EMPLOYEE")),
            new SeedAccount("boss", List.of("MANAGER", "EMPLOYEE")),
            new SeedAccount("hr-manager", List.of("HR_MANAGER", "MANAGER", "EMPLOYEE")),
            new SeedAccount("hr-staff", List.of("HR_STAFF", "EMPLOYEE")),
            new SeedAccount("manager", List.of("MANAGER", "EMPLOYEE")),
            new SeedAccount("employee", List.of("EMPLOYEE")),
            new SeedAccount("super", List.of("IT_ADMIN", "HR_MANAGER", "MANAGER", "EMPLOYEE")));

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final PasswordEncoder passwordEncoder;

    @Value("${staffhub.dev-seed.default-password:}")
    private String defaultPassword;

    /**
     * 於本機開發環境啟動完成後冪等建立預設測試帳號與對應角色關聯。
     *
     * <p>為避免程式碼硬編碼任何預設密碼，本初始化器強制從環境變數（{@code STAFFHUB_DEV_SEED_PASSWORD}）讀取密碼；
     * 若未設定或為空白則記錄警告並安全跳過。
     *
     * @param args 應用程式啟動參數
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (defaultPassword == null || defaultPassword.isBlank()) {
            log.warn(
                    "DevDataSeeder skipped: set STAFFHUB_DEV_SEED_PASSWORD in local .env to seed default dev accounts");
            return;
        }
        int createdCount = 0;
        for (SeedAccount account : DEFAULT_ACCOUNTS) {
            if (seedAccountIfAbsent(account.username(), account.roleCodes())) {
                createdCount++;
            }
        }
        if (createdCount > 0) {
            log.info("DevDataSeeder initialized {} default local development account(s)", createdCount);
        } else {
            log.debug("DevDataSeeder skipped: all default development accounts already exist");
        }
    }

    private boolean seedAccountIfAbsent(String username, List<String> roleCodes) {
        if (userMapper.findByUsername(username).isPresent()) {
            return false;
        }
        // 無物理外鍵護欄：寫入 user_roles 前先確認對應角色父紀錄皆存在
        List<Long> roleIds = roleCodes.stream()
                .map(roleCode -> roleMapper
                        .findIdByCode(roleCode)
                        .orElseThrow(
                                () -> new IllegalStateException("Missing required initial role in database: " + roleCode)))
                .toList();

        String passwordHash = passwordEncoder.encode(defaultPassword);
        UserRecord newUser = UserRecord.builder()
                .username(username)
                .passwordHash(passwordHash)
                .status(UserStatus.ACTIVE)
                .build();
        userMapper.insertUser(newUser);
        UserRecord createdUser = userMapper
                .findByUsername(username)
                .orElseThrow(() -> new IllegalStateException("Failed to load newly seeded user: " + username));
        for (Long roleId : roleIds) {
            userMapper.insertUserRole(createdUser.getId(), roleId);
        }
        return true;
    }

    private record SeedAccount(String username, List<String> roleCodes) {
    }
}
