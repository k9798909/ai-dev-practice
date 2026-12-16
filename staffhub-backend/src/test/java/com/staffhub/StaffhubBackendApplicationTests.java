package com.staffhub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class StaffhubBackendApplicationTests {

	@Autowired
	private DataSource dataSource;

	@Test
	void contextLoadsAndConnectsToTestDatabase() throws Exception {
		try (Connection connection = dataSource.getConnection()) {
			assertTrue(connection.isValid(2));
			assertEquals("staffhub_test", connection.getCatalog());
		}
	}

}
