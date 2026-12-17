package com.staffhub;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;

import java.sql.Connection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spring Boot 應用程式啟動與測試資料庫連線基本煙霧測試（Smoke Test）。
 */
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("應用程式啟動與測試資料庫連線測試")
class StaffhubBackendApplicationTests {

    @Autowired
    private DataSource dataSource;

    /**
     * 驗證在 {@code test} Profile 下 Spring Context 可正常載入，且連線目標確實為 {@code staffhub_test} 測試庫。
     */
    @Test
    @DisplayName("啟動 Spring Context 並驗證正確連線至 staffhub_test 測試資料庫")
    void contextLoadsAndConnectsToTestDatabase() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            assertTrue(connection.isValid(2));
            assertEquals("staffhub_test", connection.getCatalog());
        }
    }
}
