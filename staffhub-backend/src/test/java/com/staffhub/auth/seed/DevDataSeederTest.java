package com.staffhub.auth.seed;

import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.enums.UserStatus;
import com.staffhub.auth.mapper.RoleMapper;
import com.staffhub.auth.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link DevDataSeeder} 單元測試。
 *
 * <p>驗證本機開發環境種子初始化器能冪等建立 4 組預設帳號（{@code admin}／{@code hr}／{@code manager}／{@code employee}）
 * 與對應角色關聯，重複啟動時不會重複寫入資料。
 */
@DisplayName("DevDataSeeder 開發環境種子資料單元測試")
class DevDataSeederTest {

    private UserMapper userMapper;
    private RoleMapper roleMapper;
    private PasswordEncoder passwordEncoder;
    private DevDataSeeder seeder;

    @BeforeEach
    void setUp() {
        userMapper = mock(UserMapper.class);
        roleMapper = mock(RoleMapper.class);
        passwordEncoder = new BCryptPasswordEncoder();
        seeder = new DevDataSeeder(userMapper, roleMapper, passwordEncoder);
        String randomSeedValue = UUID.randomUUID().toString();
        ReflectionTestUtils.setField(seeder, "defaultPassword", randomSeedValue);
    }

    /**
     * 驗證連續執行兩次 {@link DevDataSeeder#run} 時，僅於第一次建立 4 組預設帳號與角色關聯，
     * 第二次因帳號已存在而完全跳過（符合冪等性要求）。
     */
    @Test
    @DisplayName("重複執行時僅建立一次 4 組預設開發帳號並維持冪等")
    void run_createsFourDefaultAccountsWhenAbsentAndSkipsWhenAlreadyPresent() {
        Map<String, UserRecord> storedUsers = new HashMap<>();
        Map<String, Long> roleIds = Map.of("ADMIN", 1L, "HR", 2L, "MANAGER", 3L, "EMPLOYEE", 4L);

        when(userMapper.findByUsername(anyString()))
                .thenAnswer(inv -> Optional.ofNullable(storedUsers.get(inv.getArgument(0))));
        when(roleMapper.findIdByCode(anyString()))
                .thenAnswer(inv -> Optional.ofNullable(roleIds.get(inv.getArgument(0))));
        when(userMapper.insertUser(anyString(), anyString(), eq(UserStatus.ACTIVE)))
                .thenAnswer(inv -> {
                    String username = inv.getArgument(0);
                    String passwordHash = inv.getArgument(1);
                    long id = storedUsers.size() + 10L;
                    LocalDateTime now = LocalDateTime.now();
                    storedUsers.put(
                            username,
                            new UserRecord(id, username, passwordHash, UserStatus.ACTIVE, null, 0L, now, now));
                    return 1;
                });

        seeder.run(new DefaultApplicationArguments());
        // 第二次執行應保持冪等，不得重複寫入帳號或角色關聯
        seeder.run(new DefaultApplicationArguments());

        verify(userMapper, times(4)).insertUser(anyString(), anyString(), eq(UserStatus.ACTIVE));
        verify(userMapper, times(4)).insertUserRole(anyLong(), anyLong());
        verify(userMapper, times(1)).insertUser(eq("admin"), any(), eq(UserStatus.ACTIVE));
        verify(userMapper, times(1)).insertUser(eq("hr"), any(), eq(UserStatus.ACTIVE));
        verify(userMapper, times(1)).insertUser(eq("manager"), any(), eq(UserStatus.ACTIVE));
        verify(userMapper, times(1)).insertUser(eq("employee"), any(), eq(UserStatus.ACTIVE));
    }

    /**
     * 驗證當本機未設定 {@code STAFFHUB_DEV_SEED_PASSWORD}（為空白或 null）時，
     * 初始化器應安全略過且不對資料庫執行任何寫入。
     */
    @Test
    @DisplayName("未設定種子密碼環境變數時安全跳過且不寫入任何帳號")
    void run_skipsSeedingWhenDefaultPasswordIsBlank() {
        String blankValue = "   ";
        ReflectionTestUtils.setField(seeder, "defaultPassword", blankValue);

        seeder.run(new DefaultApplicationArguments());

        verifyNoInteractions(userMapper, roleMapper);
    }
}
