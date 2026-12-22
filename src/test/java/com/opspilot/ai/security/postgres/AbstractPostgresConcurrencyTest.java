package com.opspilot.ai.security.postgres;

import com.opspilot.ai.security.repository.LocalCredentialRepository;
import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("postgres")
@Tag("postgres-concurrency")
@EnabledIf("com.opspilot.ai.security.postgres.AbstractPostgresConcurrencyTest#hasPostgresTestCredentials")
@SpringBootTest
@ActiveProfiles("postgres-test")
abstract class AbstractPostgresConcurrencyTest {

    protected static final String EXPECTED_TEST_DATABASE = "opspilot_test_db";
    protected static final String FORBIDDEN_DEV_DATABASE = "opspilot_db";
    private static final int CLEANUP_TRANSACTION_TIMEOUT_SECONDS = 5;

    static boolean hasPostgresTestCredentials() {
        String username = System.getenv("POSTGRES_TEST_USERNAME");
        String password = System.getenv("POSTGRES_TEST_PASSWORD");

        return username != null && !username.isBlank()
                && password != null && !password.isBlank();
    }

    @Autowired
    protected DataSource dataSource;

    @Autowired
    protected PlatformTransactionManager transactionManager;

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected LocalCredentialRepository localCredentialRepository;

    @PersistenceContext
    protected EntityManager entityManager;

    private final Set<Long> trackedUserIds = ConcurrentHashMap.newKeySet();

    @BeforeEach
    void verifyPostgresTestDatabaseBeforeTest() {
        trackedUserIds.clear();
        assertConnectedToPostgresTestDatabase();
    }

    @AfterEach
    void cleanupTrackedTestRecords() {
        if (trackedUserIds.isEmpty()) {
            return;
        }

        List<Long> idsToDelete = new ArrayList<>(trackedUserIds);
        trackedUserIds.clear();

        assertConnectedToPostgresTestDatabase();

        TransactionTemplate cleanupTransaction =
                newRequiresNewTransactionTemplate(CLEANUP_TRANSACTION_TIMEOUT_SECONDS);
        cleanupTransaction.executeWithoutResult(status -> {
            // Respect foreign keys without ON DELETE CASCADE: child rows first, parent rows second.
            localCredentialRepository.deleteAllByIdInBatch(idsToDelete);
            userRepository.deleteAllByIdInBatch(idsToDelete);
        });
    }

    protected final void assertConnectedToPostgresTestDatabase() {
        assertNotNull(dataSource, "DataSource must be injected for PostgreSQL concurrency tests");
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            assertEquals(
                    "PostgreSQL",
                    metaData.getDatabaseProductName(),
                    "PostgreSQL concurrency tests must run exclusively against PostgreSQL"
            );

            try (PreparedStatement stmt = connection.prepareStatement("SELECT current_database()");
                 ResultSet rs = stmt.executeQuery()) {
                assertTrue(rs.next(), "SELECT current_database() must return a row");
                String currentDatabase = rs.getString(1);
                assertNotEquals(
                        FORBIDDEN_DEV_DATABASE,
                        currentDatabase,
                        "Refusing to execute concurrency test writes against opspilot_db"
                );
                assertEquals(
                        EXPECTED_TEST_DATABASE,
                        currentDatabase,
                        "Concurrency tests must execute exclusively against opspilot_test_db"
                );
            }
        } catch (SQLException ex) {
            throw new IllegalStateException(
                    "Failed to verify PostgreSQL test database identity",
                    ex
            );
        }
    }

    protected final String uniqueTestEmail(String prefix) {
        String sanitizedPrefix = prefix.trim().toLowerCase(Locale.ROOT);
        return sanitizedPrefix + "." + UUID.randomUUID() + "@postgres-test.opspilot.local";
    }

    protected final void trackUserIdForCleanup(Long userId) {
        if (userId == null) {
            throw new IllegalArgumentException("Tracked user ID cannot be null");
        }
        trackedUserIds.add(userId);
    }

    protected final Long persistTrackedActiveUser(String displayName, String emailPrefix) {
        String email = uniqueTestEmail(emailPrefix);
        Long userId = newRequiresNewTransactionTemplate().execute(status -> {
            User saved = userRepository.saveAndFlush(new User(displayName, email));
            return saved.getId();
        });
        assertNotNull(userId, "Persisted test user must have a generated ID");
        trackUserIdForCleanup(userId);
        return userId;
    }

    protected final TransactionTemplate newRequiresNewTransactionTemplate() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    protected final TransactionTemplate newRequiresNewTransactionTemplate(int timeoutSeconds) {
        TransactionTemplate template = newRequiresNewTransactionTemplate();
        template.setTimeout(timeoutSeconds);
        return template;
    }

    protected final int currentPostgresBackendPid() {
        Number pid = (Number) entityManager
                .createNativeQuery("SELECT pg_backend_pid()")
                .getSingleResult();
        assertNotNull(pid, "pg_backend_pid() must return the active PostgreSQL backend PID");
        return pid.intValue();
    }
}

