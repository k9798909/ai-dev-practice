package com.staffhub.auth.mapper;

import com.staffhub.auth.constant.PermissionCodes;
import com.staffhub.auth.entity.UserRecord;
import com.staffhub.auth.enums.UserStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link UserMapper} 與 {@link RoleMapper} 真實 PostgreSQL 整合測試（對應 Spec-002 AC-10）。
 *
 * <p>驗證 MyBatis XML 映射、帳號新增／查詢／更新登入時間、多角色去重權限碼查詢，
 * 以及全專案 Mapper XML 嚴格遵守 100% {@code #{}} 參數綁定（零 {@code ${}} 字串拼接）。
 */
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("UserMapper 與 RoleMapper 資料庫整合測試")
class UserAndRoleMapperIntegrationTest {

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private RoleMapper roleMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanUpTestUsers() {
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM user_roles WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
        createdUserIds.clear();
    }

    /**
     * 驗證 {@link UserMapper} 的帳號新增、依帳號與 ID 查詢（含查無回傳 empty），
     * 以及 {@code updateLastLoginAt} 正確更新資料庫時間欄位。
     */
    @Test
    @DisplayName("AC-10：UserMapper 帳號新增、查詢與更新 last_login_at 皆正確對應真實 PostgreSQL")
    void ac10_insertFindAndUpdateLastLoginAt_workAgainstRealPostgresSchema() {
        String username = "mapper-test-user";
        String passwordHash = passwordEncoder.encode(UUID.randomUUID().toString());

        UserRecord newUser = UserRecord.builder()
                .username(username)
                .passwordHash(passwordHash)
                .status(UserStatus.ACTIVE)
                .build();
        int inserted = userMapper.insertUser(newUser);
        assertEquals(1, inserted);
        assertNotNull(newUser.getId(), "useGeneratedKeys must populate generated user id");

        Optional<UserRecord> foundByUsername = userMapper.findByUsername(username);
        assertTrue(foundByUsername.isPresent());
        UserRecord user = foundByUsername.get();
        createdUserIds.add(user.getId());

        assertEquals(newUser.getId(), user.getId());
        assertEquals(username, user.getUsername());
        assertEquals(passwordHash, user.getPasswordHash());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
        assertNull(user.getLastLoginAt());
        assertEquals(0L, user.getVersion());
        assertNotNull(user.getCreatedAt());
        assertNotNull(user.getUpdatedAt());

        Optional<UserRecord> foundById = userMapper.findById(user.getId());
        assertTrue(foundById.isPresent());
        assertEquals(user.getId(), foundById.get().getId());

        assertTrue(userMapper.findByUsername("mapper-non-existent").isEmpty());
        assertTrue(userMapper.findById(-9999L).isEmpty());

        int updated = userMapper.updateLastLoginAt(user.getId());
        assertEquals(1, updated);

        UserRecord afterLogin = userMapper.findById(user.getId()).orElseThrow();
        assertNotNull(afterLogin.getLastLoginAt(), "last_login_at must be populated after updateLastLoginAt");
    }

    /**
     * 驗證單一角色（HR）與多重角色（EMPLOYEE＋MANAGER＋ADMIN）透過 {@link UserMapper} 查詢時，
     * 角色代碼與功能權限碼皆正確去重並依字母升冪排序；同時驗證 {@link RoleMapper#findIdByCode} 查無時回傳 empty。
     */
    @Test
    @DisplayName("AC-10：單角色與多角色權限碼查詢正確去重升冪排序，且查無角色回傳 empty")
    void ac10_findRoleCodesAndPermissionCodesByUserId_returnsExactSortedRbacMappings() {
        UserRecord hrUser = createUserWithRoles("mapper-hr", List.of("HR_MANAGER"));
        assertEquals(List.of("HR_MANAGER"), userMapper.findRoleCodesByUserId(hrUser.getId()));
        assertEquals(
                List.of(
                        PermissionCodes.DEPARTMENT_MANAGE,
                        PermissionCodes.DEPARTMENT_READ,
                        PermissionCodes.EMPLOYEE_READ,
                        PermissionCodes.EMPLOYEE_SELF,
                        PermissionCodes.EMPLOYEE_WRITE,
                        PermissionCodes.LEAVE_MANAGE,
                        PermissionCodes.LEAVE_READ,
                        PermissionCodes.LEAVE_SELF),
                userMapper.findPermissionCodesByUserId(hrUser.getId()));

        UserRecord multiRoleUser = createUserWithRoles("mapper-multi", List.of("EMPLOYEE", "MANAGER", "IT_ADMIN"));
        assertEquals(
                List.of("EMPLOYEE", "IT_ADMIN", "MANAGER"), userMapper.findRoleCodesByUserId(multiRoleUser.getId()));
        assertEquals(
                List.of(
                        PermissionCodes.AUDIT_READ,
                        PermissionCodes.EMPLOYEE_DEPT,
                        PermissionCodes.EMPLOYEE_SELF,
                        PermissionCodes.LEAVE_APPROVE,
                        PermissionCodes.LEAVE_SELF,
                        PermissionCodes.SYSTEM_ADMIN),
                userMapper.findPermissionCodesByUserId(multiRoleUser.getId()));

        assertTrue(roleMapper.findIdByCode("NON_EXISTENT_ROLE").isEmpty());
    }

    /**
     * 靜態安全掃描測試：遍歷 {@code src/main/resources/mapper} 下所有 MyBatis XML 檔案，
     * 確認全部僅使用 {@code #{}} 參數綁定、絕無任何 {@code ${}} SQL 注入風險。
     */
    @Test
    @DisplayName("AC-10 資安檢查：所有 MyBatis Mapper XML 僅使用 #{} 參數綁定且嚴禁 ${} 拼接")
    void ac10_allMyBatisMapperXmlFilesUseParameterizedBindingsOnlyWithoutDollarInterpolation() throws Exception {
        Path mapperRoot = Path.of("src/main/resources/mapper");
        assertTrue(Files.exists(mapperRoot), "Mapper directory must exist: " + mapperRoot.toAbsolutePath());

        List<Path> xmlFiles;
        try (Stream<Path> stream = Files.walk(mapperRoot)) {
            xmlFiles = stream.filter(path -> path.toString().endsWith(".xml")).toList();
        }
        assertFalse(xmlFiles.isEmpty(), "At least one MyBatis XML mapper file must exist");

        for (Path xmlFile : xmlFiles) {
            String content = Files.readString(xmlFile);
            assertFalse(
                    content.contains("${"),
                    "MyBatis XML mapper must NEVER use ${} interpolation (SQL injection risk): " + xmlFile);
            assertTrue(content.contains("#{"), "MyBatis XML mapper should use #{} parameter binding: " + xmlFile);
        }
    }

    private UserRecord createUserWithRoles(String username, List<String> roleCodes) {
        UserRecord toInsert = UserRecord.builder()
                .username(username)
                .passwordHash(passwordEncoder.encode(UUID.randomUUID().toString()))
                .status(UserStatus.ACTIVE)
                .build();
        userMapper.insertUser(toInsert);
        UserRecord user = userMapper.findById(toInsert.getId()).orElseThrow();
        createdUserIds.add(user.getId());
        for (String roleCode : roleCodes) {
            Long roleId = roleMapper.findIdByCode(roleCode).orElseThrow();
            userMapper.insertUserRole(user.getId(), roleId);
        }
        return user;
    }
}
