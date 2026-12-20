package com.leetcode150.analytics;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression test for brief P3-0 (closes follow-up F4b; standing migration
 * sweep is finding F12). Boot 4 split autoconfiguration means Flyway only
 * runs when {@code spring-boot-flyway} is on the classpath. This test boots
 * the full analytics application context against an empty Postgres 17
 * container — if the context fails to start (or Flyway does not migrate),
 * the test fails during Spring test preparation or in the assertions below.
 *
 * <p>No dependency injection into the test instance is used (per the
 * no-{@code @Autowired} rule); the database is queried with plain JDBC
 * against the same Testcontainers instance the application booted on.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Tag("integration")
class AnalyticsMigrationIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("ldb_analytics")
            .withUsername("test")
            .withPassword("test");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    void flywayMigratesAnalyticsSchemaOnContextBoot() throws SQLException {
        try (Connection connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(),
                POSTGRES.getUsername(), POSTGRES.getPassword())) {

            // History table exists and V1 applied successfully.
            assertEquals(List.of("1"),
                    queryColumn(connection,
                            "select version from analytics.flyway_schema_history where type = 'SQL' order by installed_rank"));
            assertEquals(0, queryCount(connection,
                    "select count(*) from analytics.flyway_schema_history where success = false"));

            // V1 baseline tables exist.
            List<String> tables = queryColumn(connection,
                    "select table_name from information_schema.tables where table_schema = 'analytics'");
            assertTrue(tables.containsAll(List.of("event_rollup_daily", "user_activity_daily",
                    "problem_stats", "flyway_schema_history")),
                    "analytics schema tables: " + tables);
        }
    }

    private static List<String> queryColumn(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(sql)) {
            List<String> values = new ArrayList<>();
            while (resultSet.next()) {
                values.add(resultSet.getString(1));
            }
            return values;
        }
    }

    private static int queryCount(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getInt(1);
        }
    }
}