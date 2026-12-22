package com.opspilot.ai.user.repository;

import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.model.UserStatus;
import com.opspilot.ai.user.validation.EmailNormalizer;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void shouldPersistValidUserWithTimestampsAndDefaultStatus() {
        User saved = userRepository.saveAndFlush(
                new User("  Alice Johnson  ", "  Alice.Johnson@Example.COM  ")
        );
        Long savedId = saved.getId();
        assertNotNull(savedId);

        entityManager.clear();

        User reloaded = userRepository.findById(savedId).orElseThrow();
        assertEquals(savedId, reloaded.getId());
        assertEquals("Alice Johnson", reloaded.getDisplayName());
        assertEquals("alice.johnson@example.com", reloaded.getEmail());
        assertEquals(UserStatus.ACTIVE, reloaded.getStatus());
        assertNull(reloaded.getEmailVerifiedAt());
        assertNotNull(reloaded.getCreatedAt());
        assertNotNull(reloaded.getUpdatedAt());
    }

    @Test
    void shouldPersistAndReloadEmailVerifiedAtInstantAndUpdatedStatus() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.verifyEmail();
        Instant verifiedAt = user.getEmailVerifiedAt();
        user.suspend();

        User saved = userRepository.saveAndFlush(user);
        Long savedId = saved.getId();
        entityManager.clear();

        User reloaded = userRepository.findById(savedId).orElseThrow();
        assertNotNull(reloaded.getEmailVerifiedAt());
        assertEquals(verifiedAt.toEpochMilli(), reloaded.getEmailVerifiedAt().toEpochMilli());
        assertEquals(UserStatus.SUSPENDED, reloaded.getStatus());
    }

    @Test
    void shouldRetrieveUserByEmailUsingFindByEmail() {
        User saved = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );
        entityManager.clear();

        Optional<User> result = userRepository.findByEmail("alice@example.com");

        assertTrue(result.isPresent());
        assertEquals(saved.getId(), result.get().getId());
        assertEquals("Alice Johnson", result.get().getDisplayName());
        assertEquals("alice@example.com", result.get().getEmail());
        assertEquals(UserStatus.ACTIVE, result.get().getStatus());
    }

    @Test
    void shouldReturnEmptyWhenEmailDoesNotExist() {
        Optional<User> result = userRepository.findByEmail("missing@example.com");

        assertTrue(result.isEmpty());
    }

    @Test
    void shouldReturnTrueForExistsByEmailWhenEmailExists() {
        userRepository.saveAndFlush(new User("Alice Johnson", "alice@example.com"));
        entityManager.clear();

        assertTrue(userRepository.existsByEmail("alice@example.com"));
    }

    @Test
    void shouldReturnFalseForExistsByEmailWhenEmailDoesNotExist() {
        userRepository.saveAndFlush(new User("Alice Johnson", "alice@example.com"));
        entityManager.clear();

        assertFalse(userRepository.existsByEmail("unknown@example.com"));
    }

    @Test
    void shouldPerformExactCaseSensitiveEmailLookupWithoutAutoNormalizing() {
        userRepository.saveAndFlush(new User("Alice Johnson", "alice@example.com"));
        entityManager.clear();

        assertTrue(userRepository.findByEmail("ALICE@EXAMPLE.COM").isEmpty());
        assertTrue(userRepository.findByEmail("Alice@Example.com").isEmpty());
        assertTrue(userRepository.findByEmail(" alice@example.com ").isEmpty());
        assertFalse(userRepository.existsByEmail("ALICE@EXAMPLE.COM"));
        assertFalse(userRepository.existsByEmail(" alice@example.com "));
    }

    @Test
    void shouldFindUserWhenCallerNormalizesEmailWithEmailNormalizer() {
        User saved = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );
        entityManager.clear();

        String normalizedLookup = EmailNormalizer.normalizeAndValidate("  ALICE@EXAMPLE.COM  ");

        Optional<User> result = userRepository.findByEmail(normalizedLookup);
        assertTrue(result.isPresent());
        assertEquals(saved.getId(), result.get().getId());
        assertEquals("alice@example.com", result.get().getEmail());
        assertTrue(userRepository.existsByEmail(normalizedLookup));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldEnforceDatabaseUniqueConstraintForDuplicateNormalizedEmails() {
        try {
            transactionTemplate.executeWithoutResult(status ->
                    userRepository.saveAndFlush(new User("Alice First", "alice@example.com"))
            );

            // Attempt a direct duplicate insert with different casing/whitespace (bypassing existsByEmail)
            // to prove the database unique constraint (uk_users_email) is the final protection.
            assertThrows(
                    DataIntegrityViolationException.class,
                    () -> transactionTemplate.executeWithoutResult(status ->
                            userRepository.saveAndFlush(new User("Alice Duplicate", "  ALICE@EXAMPLE.COM  "))
                    )
            );

            // Verify the failed transaction rolled back cleanly and only the original record exists.
            transactionTemplate.executeWithoutResult(status -> {
                assertEquals(1L, userRepository.count());
                User persisted = userRepository.findByEmail("alice@example.com").orElseThrow();
                assertEquals("Alice First", persisted.getDisplayName());
                assertEquals("alice@example.com", persisted.getEmail());
                assertEquals(UserStatus.ACTIVE, persisted.getStatus());
            });
        } finally {
            transactionTemplate.executeWithoutResult(status -> userRepository.deleteAll());
        }
    }
}

