package com.opspilot.ai.security.repository;

import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.model.UserStatus;
import com.opspilot.ai.user.repository.UserRepository;
import jakarta.persistence.PersistenceUnitUtil;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class LocalCredentialRepositoryTest {

    private static final String SAMPLE_HASH =
            "$argon2id$v=19$m=19456,t=2,p=1$c2FsdDEyMzQ1Njc4OTAxMg$aGFzaDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg";
    private static final String NEW_HASH =
            "$argon2id$v=19$m=19456,t=2,p=1$bmV3c2FsdDEyMzQ1Njc4OQ$bmV3aGFzaDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU";
    private static final String UPGRADED_HASH =
            "$argon2id$v=19$m=65536,t=3,p=1$dXBncmFkZWRzYWx0MTIzNA$dXBncmFkZWRoYXNoMTIzNDU2Nzg5MDEyMzQ1Njc4OTA";

    @Autowired
    private LocalCredentialRepository localCredentialRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void shouldSaveLocalCredentialWithExistingUserAndPopulateUserIdViaMapsId() {
        User user = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );
        Instant passwordUpdatedAt = Instant.parse("2026-06-01T10:15:30Z");

        LocalCredential saved = localCredentialRepository.saveAndFlush(
                new LocalCredential(user, SAMPLE_HASH, true, passwordUpdatedAt)
        );

        assertNotNull(saved.getUserId());
        assertEquals(user.getId(), saved.getUserId());
        assertEquals(SAMPLE_HASH, saved.getPasswordHash());
        assertEquals(0L, saved.getVersion());
        assertTrue(saved.isMustChangePassword());
        assertEquals(0, saved.getFailedLoginAttempts());
        assertNull(saved.getLockedUntil());
        assertNotNull(saved.getCreatedAt());
        assertNotNull(saved.getUpdatedAt());

        entityManager.clear();

        LocalCredential reloaded = localCredentialRepository.findById(user.getId()).orElseThrow();
        assertEquals(user.getId(), reloaded.getUserId());
        assertEquals(SAMPLE_HASH, reloaded.getPasswordHash());
        assertEquals(0L, reloaded.getVersion());
        assertTrue(reloaded.isMustChangePassword());
    }

    @Test
    void shouldRetrieveCredentialByUserIdAndFetchUserThroughEntityGraph() {
        User user = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );
        localCredentialRepository.saveAndFlush(new LocalCredential(user, SAMPLE_HASH));
        entityManager.clear();

        Optional<LocalCredential> result =
                localCredentialRepository.findWithUserByUserId(user.getId());
        assertTrue(result.isPresent());

        // Clear persistence context to verify @EntityGraph eagerly loaded the associated User.
        entityManager.clear();

        LocalCredential found = result.get();
        assertTrue(Hibernate.isInitialized(found.getUser()));
        assertEquals(user.getId(), found.getUserId());
        assertEquals(user.getId(), found.getUser().getId());
        assertEquals("Alice Johnson", found.getUser().getDisplayName());
        assertEquals("alice@example.com", found.getUser().getEmail());
        assertEquals(UserStatus.ACTIVE, found.getUser().getStatus());
        assertEquals(SAMPLE_HASH, found.getPasswordHash());
    }

    @Test
    void shouldRetrieveCredentialByNormalizedEmailThroughEntityGraph() {
        User user = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );
        localCredentialRepository.saveAndFlush(new LocalCredential(user, SAMPLE_HASH));
        entityManager.clear();

        Optional<LocalCredential> result =
                localCredentialRepository.findWithUserByUser_Email("alice@example.com");
        assertTrue(result.isPresent());

        entityManager.clear();

        LocalCredential found = result.get();
        assertTrue(Hibernate.isInitialized(found.getUser()));
        assertEquals(user.getId(), found.getUserId());
        assertEquals("alice@example.com", found.getUser().getEmail());
        assertEquals(SAMPLE_HASH, found.getPasswordHash());

        assertTrue(localCredentialRepository.findWithUserByUser_Email("ALICE@EXAMPLE.COM").isEmpty());
    }

    @Test
    void shouldPersistAndRoundTripAllInstantTimestamps() {
        User user = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );
        Instant passwordUpdatedAt = Instant.parse("2026-05-10T08:30:45.123Z");
        Instant lockedUntil = Instant.parse("2026-05-10T09:00:00.456Z");

        LocalCredential credential = new LocalCredential(user, SAMPLE_HASH, false, passwordUpdatedAt);
        credential.lockUntil(lockedUntil);
        localCredentialRepository.saveAndFlush(credential);

        entityManager.clear();

        LocalCredential reloaded = localCredentialRepository.findById(user.getId()).orElseThrow();
        assertEquals(passwordUpdatedAt.toEpochMilli(), reloaded.getPasswordUpdatedAt().toEpochMilli());
        assertNotNull(reloaded.getLockedUntil());
        assertEquals(lockedUntil.toEpochMilli(), reloaded.getLockedUntil().toEpochMilli());
        assertNotNull(reloaded.getCreatedAt());
        assertNotNull(reloaded.getUpdatedAt());
    }

    @Test
    void shouldInitializeVersionToZeroAndIncrementAfterUpdates() {
        User user = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );
        Instant initialTime = Instant.parse("2026-05-01T12:00:00Z");

        LocalCredential created = localCredentialRepository.saveAndFlush(
                new LocalCredential(user, SAMPLE_HASH, true, initialTime)
        );
        assertEquals(0L, created.getVersion());

        entityManager.clear();

        // First update: transparent hash upgrade preserves passwordUpdatedAt & mustChangePassword
        LocalCredential forUpgrade = localCredentialRepository.findById(user.getId()).orElseThrow();
        forUpgrade.upgradePasswordHash(UPGRADED_HASH);
        localCredentialRepository.saveAndFlush(forUpgrade);
        assertEquals(1L, forUpgrade.getVersion());

        entityManager.clear();

        // Second update: full password replacement updates passwordUpdatedAt & clears mustChangePassword
        Instant changedAt = Instant.parse("2026-06-15T18:45:00Z");
        LocalCredential forReplace = localCredentialRepository.findById(user.getId()).orElseThrow();
        assertEquals(1L, forReplace.getVersion());
        assertEquals(UPGRADED_HASH, forReplace.getPasswordHash());
        assertEquals(initialTime.toEpochMilli(), forReplace.getPasswordUpdatedAt().toEpochMilli());
        assertTrue(forReplace.isMustChangePassword());

        forReplace.replacePassword(NEW_HASH, changedAt);
        localCredentialRepository.saveAndFlush(forReplace);
        assertEquals(2L, forReplace.getVersion());

        entityManager.clear();

        LocalCredential reloaded = localCredentialRepository.findById(user.getId()).orElseThrow();
        assertEquals(2L, reloaded.getVersion());
        assertEquals(NEW_HASH, reloaded.getPasswordHash());
        assertEquals(changedAt.toEpochMilli(), reloaded.getPasswordUpdatedAt().toEpochMilli());
        assertFalse(reloaded.isMustChangePassword());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldRejectDuplicateCredentialsForSameUserAcrossTransactions() {
        AtomicReference<Long> userIdRef = new AtomicReference<>();

        try {
            transactionTemplate.executeWithoutResult(status -> {
                User user = userRepository.saveAndFlush(
                        new User("Alice Johnson", "alice@example.com")
                );
                userIdRef.set(user.getId());
                localCredentialRepository.saveAndFlush(new LocalCredential(user, SAMPLE_HASH));
            });

            // Attempt inserting a second LocalCredential for the same User in a new transaction.
            assertThrows(
                    DataIntegrityViolationException.class,
                    () -> transactionTemplate.executeWithoutResult(status -> {
                        User existingUser = userRepository.findById(userIdRef.get()).orElseThrow();
                        localCredentialRepository.saveAndFlush(new LocalCredential(existingUser, NEW_HASH));
                    })
            );

            // Confirm the failed transaction rolled back cleanly and the original credential remains intact.
            transactionTemplate.executeWithoutResult(status -> {
                assertEquals(1L, localCredentialRepository.count());
                LocalCredential persisted =
                        localCredentialRepository.findById(userIdRef.get()).orElseThrow();
                assertEquals(SAMPLE_HASH, persisted.getPasswordHash());
                assertEquals(0L, persisted.getVersion());
            });
        } finally {
            transactionTemplate.executeWithoutResult(status -> {
                localCredentialRepository.deleteAll();
                userRepository.deleteAll();
            });
        }
    }

    @Test
    void shouldReturnEmptyOptionalWhenCredentialsDoNotExist() {
        User ssoOnlyUser = userRepository.saveAndFlush(
                new User("SSO User", "sso.user@example.com")
        );
        entityManager.clear();

        assertTrue(localCredentialRepository.findById(ssoOnlyUser.getId()).isEmpty());
        assertTrue(localCredentialRepository.findWithUserByUserId(ssoOnlyUser.getId()).isEmpty());
        assertTrue(localCredentialRepository.findWithUserByUser_Email("sso.user@example.com").isEmpty());
        assertTrue(localCredentialRepository.findWithUserByUserId(999_999L).isEmpty());
    }

    @Test
    void shouldRetrieveCredentialForUpdateWithoutEagerlyLoadingUserAssociation() {
        User user = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );
        localCredentialRepository.saveAndFlush(new LocalCredential(user, SAMPLE_HASH));
        entityManager.clear();

        PersistenceUnitUtil persistenceUnitUtil =
                entityManager.getEntityManager()
                        .getEntityManagerFactory()
                        .getPersistenceUnitUtil();

        Optional<LocalCredential> result =
                localCredentialRepository.findByUserIdForUpdate(user.getId());
        assertTrue(result.isPresent());

        LocalCredential found = result.get();
        assertEquals(user.getId(), found.getUserId());
        assertEquals(SAMPLE_HASH, found.getPasswordHash());
        assertFalse(
                persistenceUnitUtil.isLoaded(found, "user"),
                "findByUserIdForUpdate must not eagerly load the lazy User association"
        );
        assertFalse(
                Hibernate.isInitialized(found.getUser()),
                "Associated User proxy should remain uninitialized after findByUserIdForUpdate"
        );
    }
}

