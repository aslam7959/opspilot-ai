package com.opspilot.ai.security.service;

import com.opspilot.ai.security.config.LoginSecurityProperties;
import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.security.repository.LocalCredentialRepository;
import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class LocalCredentialAttemptServiceIntegrationTest {

    private static final String SAMPLE_HASH =
            "$argon2id$v=19$m=19456,t=2,p=1$c2FsdDEyMzQ1Njc4OTAxMg$aGFzaDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg";

    @Autowired
    private LocalCredentialAttemptService attemptService;

    @Autowired
    private LocalCredentialRepository credentialRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private LoginSecurityProperties loginSecurityProperties;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @AfterEach
    void tearDown() {
        transactionTemplate.executeWithoutResult(status -> {
            credentialRepository.deleteAll();
            userRepository.deleteAll();
        });
    }

    private Long persistUserWithCredential(String email) {
        AtomicReference<Long> userIdRef = new AtomicReference<>();
        transactionTemplate.executeWithoutResult(status -> {
            User user = userRepository.saveAndFlush(new User("Alice Johnson", email));
            credentialRepository.saveAndFlush(new LocalCredential(user, SAMPLE_HASH));
            userIdRef.set(user.getId());
        });
        return userIdRef.get();
    }

    @Test
    void shouldUseConfiguredApplicationPropertiesAndLockAtThresholdWithoutIncrementingDuringLock() {
        assertEquals(5, loginSecurityProperties.getMaxFailedAttempts());
        assertEquals(15L, loginSecurityProperties.getLockDurationMinutes());

        Long userId = persistUserWithCredential("lockout.test@example.com");

        // Attempts 1..4 should increment without locking
        for (int attempt = 1; attempt <= 4; attempt++) {
            attemptService.recordFailedAttempt(userId);
            LocalCredential current = credentialRepository.findById(userId).orElseThrow();
            assertEquals(attempt, current.getFailedLoginAttempts());
            assertNull(current.getLockedUntil());
        }

        // Attempt 5 should lock for configured 15 minutes
        Instant beforeLock = Instant.now().truncatedTo(ChronoUnit.MICROS);
        attemptService.recordFailedAttempt(userId);
        Instant afterLock = Instant.now().truncatedTo(ChronoUnit.MICROS).plus(1L, ChronoUnit.MICROS);

        LocalCredential locked = credentialRepository.findById(userId).orElseThrow();
        assertEquals(5, locked.getFailedLoginAttempts());
        assertNotNull(locked.getLockedUntil());
        assertFalse(locked.getLockedUntil().isBefore(beforeLock.plus(15L, ChronoUnit.MINUTES)));
        assertFalse(locked.getLockedUntil().isAfter(afterLock.plus(15L, ChronoUnit.MINUTES)));
        Instant originalLockUntil = locked.getLockedUntil();

        // Attempt 6 during active lock should not increment counter or alter lock expiry
        attemptService.recordFailedAttempt(userId);

        LocalCredential afterLockedAttempt = credentialRepository.findById(userId).orElseThrow();
        assertEquals(5, afterLockedAttempt.getFailedLoginAttempts());
        assertEquals(originalLockUntil.toEpochMilli(), afterLockedAttempt.getLockedUntil().toEpochMilli());
    }

    @Test
    void shouldPersistFailedAttemptInRequiresNewTransactionWhenOuterTransactionRollsBack() {
        Long userId = persistUserWithCredential("requiresnew.test@example.com");

        transactionTemplate.executeWithoutResult(status -> {
            attemptService.recordFailedAttempt(userId);
            // Simulate caller authentication transaction rolling back after failure
            status.setRollbackOnly();
        });

        LocalCredential reloaded = credentialRepository.findById(userId).orElseThrow();
        assertEquals(1, reloaded.getFailedLoginAttempts());
        assertNull(reloaded.getLockedUntil());
    }

    @Test
    void shouldResetCounterAndClearExpiredLockOnPersistedCredentialAfterLockExpires() {
        Long userId = persistUserWithCredential("expired.lock@example.com");
        Instant expiredLock = Instant.now().minus(5L, ChronoUnit.MINUTES);

        transactionTemplate.executeWithoutResult(status -> {
            LocalCredential credential = credentialRepository.findById(userId).orElseThrow();
            for (int i = 0; i < 5; i++) {
                credential.recordFailedLoginAttempt();
            }
            credential.lockUntil(expiredLock);
            credentialRepository.saveAndFlush(credential);
        });

        attemptService.recordFailedAttempt(userId);

        LocalCredential reloaded = credentialRepository.findById(userId).orElseThrow();
        assertEquals(1, reloaded.getFailedLoginAttempts());
        assertNull(reloaded.getLockedUntil());
        assertFalse(reloaded.isLocked(Instant.now()));

        // Fresh attempt window should accumulate toward a new lock rather than resetting again
        attemptService.recordFailedAttempt(userId);

        LocalCredential afterSecondAttempt = credentialRepository.findById(userId).orElseThrow();
        assertEquals(2, afterSecondAttempt.getFailedLoginAttempts());
        assertNull(afterSecondAttempt.getLockedUntil());
        assertFalse(afterSecondAttempt.isLocked(Instant.now()));
    }

    @Test
    void shouldThrowIllegalStateExceptionWhenCredentialDoesNotExistInDatabase() {
        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> attemptService.recordFailedAttempt(999_999L)
        );

        assertEquals("Credential not found", exception.getMessage());
    }

    @Test
    void shouldSerializeConcurrentFailedAttemptsWithoutLostIncrements() throws Exception {
        Long userId = persistUserWithCredential("concurrent.lockout@example.com");
        int concurrentAttempts = 5;

        ExecutorService executor = Executors.newFixedThreadPool(concurrentAttempts);
        CountDownLatch readyLatch = new CountDownLatch(concurrentAttempts);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        List<Throwable> failures = new ArrayList<>();

        Instant before = Instant.now().truncatedTo(ChronoUnit.MICROS);
        try {
            for (int i = 0; i < concurrentAttempts; i++) {
                futures.add(executor.submit(() -> {
                    readyLatch.countDown();
                    try {
                        if (!startLatch.await(10L, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("Timed out waiting for concurrent start gate");
                        }
                        attemptService.recordFailedAttempt(userId);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Worker thread interrupted", ex);
                    }
                }));
            }

            assertTrue(
                    readyLatch.await(10L, TimeUnit.SECONDS),
                    "All worker threads should reach the start gate"
            );
            startLatch.countDown();

            for (Future<?> future : futures) {
                try {
                    future.get(15L, TimeUnit.SECONDS);
                } catch (Exception ex) {
                    failures.add(ex);
                }
            }
        } finally {
            executor.shutdownNow();
            assertTrue(
                    executor.awaitTermination(10L, TimeUnit.SECONDS),
                    "Executor should shut down cleanly"
            );
        }
        Instant after = Instant.now().truncatedTo(ChronoUnit.MICROS).plus(1L, ChronoUnit.MICROS);

        assertTrue(
                failures.isEmpty(),
                () -> "Expected zero concurrent failures, but got: " + failures
        );

        LocalCredential reloaded = credentialRepository.findById(userId).orElseThrow();
        assertEquals(concurrentAttempts, reloaded.getFailedLoginAttempts());
        assertEquals((long) concurrentAttempts, reloaded.getVersion());
        assertNotNull(reloaded.getLockedUntil());
        assertFalse(reloaded.getLockedUntil().isBefore(before.plus(15L, ChronoUnit.MINUTES)));
        assertFalse(reloaded.getLockedUntil().isAfter(after.plus(15L, ChronoUnit.MINUTES)));
        assertTrue(reloaded.isLocked(after));
    }
}

