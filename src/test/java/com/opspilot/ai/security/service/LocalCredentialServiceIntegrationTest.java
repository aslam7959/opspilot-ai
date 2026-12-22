package com.opspilot.ai.security.service;

import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.security.repository.LocalCredentialRepository;
import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.model.UserStatus;
import com.opspilot.ai.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class LocalCredentialServiceIntegrationTest {

    private static final String VALID_PASSWORD = "CorrectHorseBatteryStaple123!";
    private static final String SECOND_VALID_PASSWORD = "AnotherStrongPassword456!";

    @Autowired
    private LocalCredentialService localCredentialService;

    @Autowired
    private LocalCredentialCreationService credentialCreationService;

    @Autowired
    private PasswordHashingService passwordHashingService;

    @Autowired
    private LocalCredentialRepository credentialRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @AfterEach
    void tearDown() {
        transactionTemplate.executeWithoutResult(status -> {
            credentialRepository.deleteAll();
            userRepository.deleteAll();
        });
    }

    private Long persistActiveUser(String displayName, String email) {
        AtomicReference<Long> userIdRef = new AtomicReference<>();
        transactionTemplate.executeWithoutResult(status -> {
            User saved = userRepository.saveAndFlush(new User(displayName, email));
            userIdRef.set(saved.getId());
        });
        return userIdRef.get();
    }

    @Test
    void shouldCreateAndPersistHashedCredentialForActiveUser() {
        Long userId = persistActiveUser("Alice Johnson", "alice.active@example.com");

        LocalCredential created = localCredentialService.createCredential(userId, VALID_PASSWORD);
        assertNotNull(created);
        assertEquals(userId, created.getUserId());

        LocalCredential reloaded =
                credentialRepository.findWithUserByUserId(userId).orElseThrow();
        assertEquals(userId, reloaded.getUserId());
        assertEquals(userId, reloaded.getUser().getId());
        assertEquals("alice.active@example.com", reloaded.getUser().getEmail());
        assertEquals(UserStatus.ACTIVE, reloaded.getUser().getStatus());
        assertNotEquals(VALID_PASSWORD, reloaded.getPasswordHash());
        assertTrue(reloaded.getPasswordHash().startsWith("$argon2id$"));
        assertTrue(passwordHashingService.matches(VALID_PASSWORD, reloaded.getPasswordHash()));
        assertEquals(0, reloaded.getFailedLoginAttempts());
        assertNull(reloaded.getLockedUntil());
        assertEquals(0L, reloaded.getVersion());
        assertEquals(1L, credentialRepository.count());
    }

    @Test
    void shouldFailWithoutPersistingCredentialForNonExistentUser() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> localCredentialService.createCredential(999_999L, VALID_PASSWORD)
        );

        assertEquals("User not found", exception.getMessage());
        assertEquals(0L, credentialRepository.count());
    }

    @Test
    void shouldFailWithoutPersistingCredentialForSuspendedUser() {
        Long userId = persistActiveUser("Suspended User", "suspended.user@example.com");
        transactionTemplate.executeWithoutResult(status -> {
            User user = userRepository.findById(userId).orElseThrow();
            user.suspend();
            userRepository.saveAndFlush(user);
        });

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> localCredentialService.createCredential(userId, VALID_PASSWORD)
        );

        assertEquals("Credentials cannot be created for an inactive user", exception.getMessage());
        assertTrue(credentialRepository.findById(userId).isEmpty());
        assertEquals(0L, credentialRepository.count());
    }

    @Test
    void shouldFailWithoutPersistingCredentialForDeactivatedUser() {
        Long userId = persistActiveUser("Deactivated User", "deactivated.user@example.com");
        transactionTemplate.executeWithoutResult(status -> {
            User user = userRepository.findById(userId).orElseThrow();
            user.deactivate();
            userRepository.saveAndFlush(user);
        });

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> localCredentialService.createCredential(userId, VALID_PASSWORD)
        );

        assertEquals("Credentials cannot be created for an inactive user", exception.getMessage());
        assertTrue(credentialRepository.findById(userId).isEmpty());
        assertEquals(0L, credentialRepository.count());
    }

    @Test
    void shouldRejectSecondCredentialForSameUserAndPreserveOriginal() {
        Long userId = persistActiveUser("Duplicate Test", "duplicate.cred@example.com");

        LocalCredential first = localCredentialService.createCredential(userId, VALID_PASSWORD);
        String originalHash = first.getPasswordHash();

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> localCredentialService.createCredential(userId, SECOND_VALID_PASSWORD)
        );

        assertEquals("Credentials already exist for this user", exception.getMessage());
        assertEquals(1L, credentialRepository.count());

        LocalCredential reloaded = credentialRepository.findById(userId).orElseThrow();
        assertEquals(originalHash, reloaded.getPasswordHash());
        assertTrue(passwordHashingService.matches(VALID_PASSWORD, reloaded.getPasswordHash()));
        assertFalse(passwordHashingService.matches(SECOND_VALID_PASSWORD, reloaded.getPasswordHash()));
    }

    @Test
    void shouldAssociatePersistedCredentialWithExactTargetUser() {
        Long targetUserId = persistActiveUser("Target User", "target.user@example.com");
        Long otherUserId = persistActiveUser("Other User", "other.user@example.com");

        localCredentialService.createCredential(targetUserId, VALID_PASSWORD);

        LocalCredential persisted =
                credentialRepository.findWithUserByUserId(targetUserId).orElseThrow();
        assertEquals(targetUserId, persisted.getUserId());
        assertEquals(targetUserId, persisted.getUser().getId());
        assertEquals("target.user@example.com", persisted.getUser().getEmail());
        assertTrue(credentialRepository.findById(otherUserId).isEmpty());
        assertEquals(1L, credentialRepository.count());
    }

    @Test
    void shouldPreserveExactPasswordIncludingLeadingAndTrailingWhitespace() {
        Long userId = persistActiveUser("Whitespace User", "whitespace.user@example.com");
        String passwordWithWhitespace = "  Correct Pass 123!  ";
        String trimmedPassword = passwordWithWhitespace.trim();

        localCredentialService.createCredential(userId, passwordWithWhitespace);

        LocalCredential reloaded = credentialRepository.findById(userId).orElseThrow();
        assertNotEquals(passwordWithWhitespace, reloaded.getPasswordHash());
        assertTrue(passwordHashingService.matches(passwordWithWhitespace, reloaded.getPasswordHash()));
        assertFalse(passwordHashingService.matches(trimmedPassword, reloaded.getPasswordHash()));
    }

    @Test
    void shouldNotCreateDatabaseRecordsForInvalidPasswordInputs() {
        Long userId = persistActiveUser("Invalid Password User", "invalid.pw@example.com");

        String[] invalidPasswords = new String[]{
                null,
                "",
                "            ",
                "a".repeat(11),
                "a".repeat(129)
        };

        for (String invalidPassword : invalidPasswords) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> localCredentialService.createCredential(userId, invalidPassword)
            );
        }

        assertTrue(credentialRepository.findById(userId).isEmpty());
        assertEquals(0L, credentialRepository.count());
    }

    @Test
    void shouldPersistAndFlushThroughLocalCredentialCreationServiceDirectlyAndRejectDuplicate() {
        Long userId = persistActiveUser("Direct Creation User", "direct.creation@example.com");
        String precomputedHash = passwordHashingService.hash(VALID_PASSWORD);

        LocalCredential persisted =
                credentialCreationService.persistCredential(userId, precomputedHash);

        assertEquals(userId, persisted.getUserId());
        assertEquals(precomputedHash, persisted.getPasswordHash());
        assertEquals(0L, persisted.getVersion());

        IllegalStateException duplicateException = assertThrows(
                IllegalStateException.class,
                () -> credentialCreationService.persistCredential(userId, precomputedHash)
        );
        assertEquals("Credentials already exist for this user", duplicateException.getMessage());
        assertEquals(1L, credentialRepository.count());
    }

    @Test
    void shouldAllowOnlyOneCreationAcrossFiveConcurrentThreadsAndRejectFourAsDuplicates() throws Exception {
        Long userId = persistActiveUser("Concurrent User", "concurrent.creation@example.com");
        int threadCount = 5;

        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        List<String> allCandidatePasswords = new ArrayList<>();
        List<String> winningPasswords = new CopyOnWriteArrayList<>();
        List<IllegalStateException> duplicateFailures = new CopyOnWriteArrayList<>();
        List<Throwable> unexpectedFailures = new CopyOnWriteArrayList<>();

        try {
            for (int i = 0; i < threadCount; i++) {
                String candidatePassword = "ConcurrentStrongPass-" + i + "-!@#";
                allCandidatePasswords.add(candidatePassword);
                futures.add(executor.submit(() -> {
                    readyLatch.countDown();
                    try {
                        if (!startLatch.await(10L, TimeUnit.SECONDS)) {
                            unexpectedFailures.add(
                                    new IllegalStateException("Timed out waiting for start latch")
                            );
                            return;
                        }
                        localCredentialService.createCredential(userId, candidatePassword);
                        winningPasswords.add(candidatePassword);
                    } catch (IllegalStateException ex) {
                        if ("Credentials already exist for this user".equals(ex.getMessage())) {
                            duplicateFailures.add(ex);
                        } else {
                            unexpectedFailures.add(ex);
                        }
                    } catch (Throwable ex) {
                        unexpectedFailures.add(ex);
                    }
                }));
            }

            assertTrue(
                    readyLatch.await(10L, TimeUnit.SECONDS),
                    "All worker threads should reach the start gate"
            );
            startLatch.countDown();

            for (Future<?> future : futures) {
                future.get(20L, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
            assertTrue(
                    executor.awaitTermination(10L, TimeUnit.SECONDS),
                    "Executor should terminate cleanly"
            );
        }

        assertTrue(
                unexpectedFailures.isEmpty(),
                () -> "Expected zero unexpected exceptions, but got: " + unexpectedFailures
        );
        assertEquals(1, winningPasswords.size(), "Exactly one concurrent request must succeed");
        assertEquals(
                threadCount - 1,
                duplicateFailures.size(),
                "Exactly four concurrent requests must fail as duplicates"
        );
        assertEquals(1L, credentialRepository.count());

        LocalCredential persisted = credentialRepository.findById(userId).orElseThrow();
        String winningPassword = winningPasswords.get(0);
        assertTrue(passwordHashingService.matches(winningPassword, persisted.getPasswordHash()));

        for (String candidatePassword : allCandidatePasswords) {
            if (!candidatePassword.equals(winningPassword)) {
                assertFalse(
                        passwordHashingService.matches(candidatePassword, persisted.getPasswordHash())
                );
            }
        }
    }
}

