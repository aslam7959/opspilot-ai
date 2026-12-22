package com.opspilot.ai;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.EntityType;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationInfoService;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("postgres")
@EnabledIf("hasPostgresTestCredentials")
@SpringBootTest
@ActiveProfiles("postgres-test")
class PostgresProfileStartupTest {

    private static final String EXPECTED_DATABASE = "opspilot_test_db";
    private static final String FORBIDDEN_DEV_DATABASE = "opspilot_db";
    private static final int EXPECTED_MIGRATION_COUNT = 15;

    static boolean hasPostgresTestCredentials() {
        String username = System.getenv("POSTGRES_TEST_USERNAME");
        String password = System.getenv("POSTGRES_TEST_PASSWORD");

        return username != null && !username.isBlank()
                && password != null && !password.isBlank();
    }

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private Flyway flyway;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void shouldStartContextAgainstPostgresTestDatabaseWithFlywayV1ToV15AndValidatedSchema() throws Exception {
        // 1. Verify Spring application context started
        assertNotNull(applicationContext);

        // 2. Verify DataSource connects strictly to PostgreSQL opspilot_test_db
        assertNotNull(dataSource);
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            assertEquals("PostgreSQL", metaData.getDatabaseProductName());

            try (PreparedStatement stmt = connection.prepareStatement("SELECT current_database()");
                 ResultSet rs = stmt.executeQuery()) {
                assertTrue(rs.next());
                String currentDatabase = rs.getString(1);
                assertEquals(EXPECTED_DATABASE, currentDatabase);
                assertNotEquals(FORBIDDEN_DEV_DATABASE, currentDatabase);
            }

            // Confirm flyway_schema_history recorded 15 successful migrations
            try (PreparedStatement stmt = connection.prepareStatement(
                    "SELECT count(*), count(*) FILTER (WHERE success) FROM flyway_schema_history");
                 ResultSet rs = stmt.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(EXPECTED_MIGRATION_COUNT, rs.getInt(1));
                assertEquals(EXPECTED_MIGRATION_COUNT, rs.getInt(2));
            }
        }

        // 3. Verify Flyway reports V1-V15 applied successfully with zero pending migrations
        assertNotNull(flyway);
        MigrationInfoService migrationInfo = flyway.info();
        MigrationInfo[] applied = migrationInfo.applied();
        assertEquals(EXPECTED_MIGRATION_COUNT, applied.length);
        assertEquals(0, migrationInfo.pending().length);

        Set<String> appliedVersions = Arrays.stream(applied)
                .map(info -> info.getVersion().getVersion())
                .collect(Collectors.toSet());
        Set<String> expectedVersions = IntStream.rangeClosed(1, EXPECTED_MIGRATION_COUNT)
                .mapToObj(String::valueOf)
                .collect(Collectors.toSet());
        assertEquals(expectedVersions, appliedVersions);

        for (MigrationInfo info : applied) {
            assertEquals(
                    MigrationState.SUCCESS,
                    info.getState(),
                    () -> "Expected SUCCESS for migration V" + info.getVersion().getVersion()
            );
        }

        // 4. Verify Hibernate EntityManagerFactory initialized and validated all JPA entities
        assertNotNull(entityManagerFactory);
        assertTrue(entityManagerFactory.isOpen());

        Set<String> entityNames = entityManagerFactory.getMetamodel().getEntities().stream()
                .map(EntityType::getName)
                .collect(Collectors.toSet());
        Set<String> expectedEntities = Set.of(
                "User",
                "UserIdentity",
                "Organization",
                "OrganizationMembership",
                "Incident",
                "IncidentHistory",
                "IncidentComment",
                "LocalCredential"
        );
        assertTrue(
                entityNames.containsAll(expectedEntities),
                () -> "Missing expected JPA entities. Found: " + entityNames
        );
    }
}

