package com.opspilot.ai.security.postgres;

import com.opspilot.ai.security.config.LoginSecurityProperties;
import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.security.service.LocalAuthenticationService;
import com.opspilot.ai.security.service.LocalCredentialAttemptService;
import com.opspilot.ai.security.service.LocalCredentialService;
import com.opspilot.ai.security.service.LocalCredentialSuccessService;
import com.opspilot.ai.security.service.PasswordHashingService;
import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.model.UserStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

@EnabledIf("com.opspilot.ai.security.postgres.AbstractPostgresConcurrencyTest#hasPostgresTestCredentials")
class PostgresAuthenticationRaceConcurrencyTest extends AbstractPostgresConcurrencyTest {

    private static final String CORRECT_PASSWORD = "AuthSuspensionRacePassword123!";
    private static final String REPLACEMENT_PASSWORD = "ReplacedStrongPassword456!";
    private static final String EXPECTED_AUTH_FAILED_MESSAGE = "Authentication failed";
    private static final int INITIAL_FAILED_ATTEMPTS = 2;

    private static final long LATCH_WAIT_TIMEOUT_SECONDS = 5L;
    private static final long TX1_MAX_HOLD_MILLIS = 3_000L;
    private static final long LOCK_WAIT_POLL_DEADLINE_MILLIS = 2_000L;
    private static final long LOCK_WAIT_POLL_INTERVAL_MILLIS = 25L;
    private static final long FUTURE_COMPLETION_TIMEOUT_SECONDS = 15L;

    @Autowired
    private LocalCredentialService localCredentialService;

    @Autowired
    private LocalCredentialAttemptService attemptService;

    @Autowired
    private LocalAuthenticationService localAuthenticationService;

    @Autowired
    private LocalCredentialSuccessService localCredentialSuccessService;

    @Autowired
    private PasswordHashingService passwordHashingService;

    @Autowired
    private LoginSecurityProperties loginSecurityProperties;

    @Test
    void shouldRejectAuthenticationWhenAccountIsSuspendedConcurrentlyBeforeSuccessFinalization()
            throws Exception {
        // 1. Create a committed ACTIVE user, a real Argon2 credential, and 2 prior failed attempts.
        Long userId = persistTrackedActiveUser("Auth Suspension Race User", "auth-suspend-race");
        localCredentialService.createCredential(userId, CORRECT_PASSWORD);
        attemptService.recordFailedAttempt(userId);
        attemptService.recordFailedAttempt(userId);

        LocalCredential initial = newRequiresNewTransactionTemplate().execute(status ->
                localCredentialRepository.findWithUserByUserId(userId)
                        .orElseThrow(() -> new IllegalStateException("Expected test credential to exist"))
        );
        assertNotNull(initial);
        assertEquals(UserStatus.ACTIVE, initial.getUser().getStatus());
        assertEquals(INITIAL_FAILED_ATTEMPTS, initial.getFailedLoginAttempts());
        assertNull(initial.getLockedUntil());
        assertEquals((long) INITIAL_FAILED_ATTEMPTS, initial.getVersion());

        String userEmail = initial.getUser().getEmail();
        long initialVersion = initial.getVersion();

        CountDownLatch tx1LockedLatch = new CountDownLatch(1);
        CountDownLatch releaseTx1Latch = new CountDownLatch(1);
        CountDownLatch tx2StartedLatch = new CountDownLatch(1);

        AtomicBoolean tx1LockedAndFlushed = new AtomicBoolean(false);
        AtomicBoolean tx1ReleasedBeforeTimeout = new AtomicBoolean(false);
        AtomicBoolean tx2Completed = new AtomicBoolean(false);
        AtomicBoolean tx2SucceededUnexpectedly = new AtomicBoolean(false);
        AtomicInteger outerTransactionsObserved = new AtomicInteger(0);

        AtomicReference<Integer> tx1BackendPid = new AtomicReference<>();
        AtomicReference<Throwable> tx1Failure = new AtomicReference<>();
        AtomicReference<BadCredentialsException> tx2BadCredentialsException = new AtomicReference<>();
        AtomicReference<Throwable> tx2UnexpectedFailure = new AtomicReference<>();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        Future<?> tx1Future = null;
        Future<?> tx2Future = null;
        LockWaitObservation lockWaitObservation = null;
        boolean tx2WasStillBlockedDuringObservation = false;
        boolean executorTerminated = false;

        try {
            // 2. Transaction 1 (Suspension): lock User row, suspend, flush uncommitted update, and hold lock.
            tx1Future = executor.submit(() -> {
                try {
                    TransactionTemplate tx1Template = newRequiresNewTransactionTemplate();
                    tx1Template.executeWithoutResult(status -> {
                        tx1BackendPid.set(currentPostgresBackendPid());

                        User lockedUser = userRepository.findByIdForUpdate(userId)
                                .orElseThrow(() -> new IllegalStateException("Expected test user to exist"));
                        lockedUser.suspend();
                        userRepository.saveAndFlush(lockedUser);

                        tx1LockedAndFlushed.set(true);
                        tx1LockedLatch.countDown();

                        try {
                            boolean released = releaseTx1Latch.await(
                                    TX1_MAX_HOLD_MILLIS,
                                    TimeUnit.MILLISECONDS
                            );
                            tx1ReleasedBeforeTimeout.set(released);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(
                                    "Suspension transaction interrupted while holding User row lock",
                                    ex
                            );
                        }
                    });
                } catch (Throwable ex) {
                    tx1Failure.set(ex);
                } finally {
                    tx1LockedLatch.countDown();
                }
            });

            assertTrue(
                    tx1LockedLatch.await(LATCH_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "Suspension transaction Tx1 did not acquire and flush the User row lock in time"
            );
            rethrowIfPresent("Suspension transaction Tx1 failed before holding lock", tx1Failure.get());
            assertTrue(
                    tx1LockedAndFlushed.get(),
                    "Suspension transaction Tx1 must hold the User row lock with flushed SUSPENDED status"
            );
            assertNotNull(tx1BackendPid.get(), "Suspension transaction Tx1 backend PID must be captured");

            // 3. Transaction 2 (Authentication): run real LocalAuthenticationService outside any outer transaction.
            //    Because Tx1 has not committed yet, Phase 1 reads ACTIVE and passes real Argon2 verification,
            //    then Phase 2 (LocalCredentialSuccessService) blocks in PostgreSQL at findByIdForUpdate(userId).
            tx2Future = executor.submit(() -> {
                try {
                    if (TransactionSynchronizationManager.isActualTransactionActive()) {
                        outerTransactionsObserved.incrementAndGet();
                    }

                    tx2StartedLatch.countDown();
                    localAuthenticationService.authenticate(userEmail, CORRECT_PASSWORD);
                    tx2SucceededUnexpectedly.set(true);
                } catch (BadCredentialsException ex) {
                    tx2BadCredentialsException.set(ex);
                } catch (Throwable ex) {
                    tx2UnexpectedFailure.set(ex);
                } finally {
                    if (TransactionSynchronizationManager.isActualTransactionActive()) {
                        outerTransactionsObserved.incrementAndGet();
                    }
                    tx2Completed.set(true);
                    tx2StartedLatch.countDown();
                }
            });

            assertTrue(
                    tx2StartedLatch.await(LATCH_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "Authentication thread Tx2 did not start in time"
            );

            // 4. Coordinator: observe genuine PostgreSQL lock blocking behind Tx1 before releasing Tx1.
            lockWaitObservation = pollUntilAuthenticationWaitsOnSuspensionLock(
                    tx1BackendPid.get(),
                    LOCK_WAIT_POLL_DEADLINE_MILLIS,
                    tx1Failure,
                    tx2Completed
            );
            tx2WasStillBlockedDuringObservation = !tx2Completed.get();
        } finally {
            // Always release Tx1 before awaiting futures so neither thread can hang.
            releaseTx1Latch.countDown();

            try {
                awaitFutureQuietly(tx1Future, tx1Failure);
                awaitFutureQuietly(tx2Future, tx2UnexpectedFailure);
            } finally {
                executor.shutdownNow();
                executorTerminated = executor.awaitTermination(
                        FUTURE_COMPLETION_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS
                );
            }
        }

        // 5. Verify clean execution, genuine PostgreSQL lock contention, and generic auth rejection.
        rethrowIfPresent("Suspension transaction Tx1 failed", tx1Failure.get());
        rethrowIfPresent(
                "Authentication thread Tx2 failed with unexpected exception",
                tx2UnexpectedFailure.get()
        );
        assertTrue(executorTerminated, "Concurrency test executor must terminate cleanly");
        assertEquals(
                0,
                outerTransactionsObserved.get(),
                "LocalAuthenticationService.authenticate() must not run inside an outer transaction"
        );
        assertTrue(
                tx1ReleasedBeforeTimeout.get(),
                "Suspension transaction Tx1 should be released by the coordinator before its safety hold limit"
        );
        assertNotNull(
                lockWaitObservation,
                "Expected PostgreSQL pg_stat_activity to report authentication blocked on Tx1's User row lock"
        );
        assertNotEquals(
                tx1BackendPid.get().intValue(),
                lockWaitObservation.blockedPid(),
                "Blocked authentication session must be a distinct PostgreSQL backend from Tx1"
        );
        assertEquals("active", lockWaitObservation.state());
        assertEquals("Lock", lockWaitObservation.waitEventType());
        assertTrue(
                lockWaitObservation.blockedByTx1(),
                "Authentication transaction must be blocked specifically by Tx1's PostgreSQL backend PID"
        );
        assertTrue(
                tx2WasStillBlockedDuringObservation,
                "Authentication thread must not complete while Tx1 holds the User row lock"
        );
        assertFalse(
                tx2SucceededUnexpectedly.get(),
                "Authentication must not succeed for a user suspended during password verification"
        );
        assertNotNull(
                tx2BadCredentialsException.get(),
                "Authentication must throw BadCredentialsException after concurrent suspension commits"
        );
        assertEquals(
                EXPECTED_AUTH_FAILED_MESSAGE,
                tx2BadCredentialsException.get().getMessage(),
                "Authentication failure must preserve the generic error message"
        );

        // 6. Reload in a fresh transaction and verify User is SUSPENDED and LocalCredential was not mutated.
        LocalCredential reloaded = newRequiresNewTransactionTemplate().execute(status ->
                localCredentialRepository.findWithUserByUserId(userId)
                        .orElseThrow(() -> new IllegalStateException("Expected persisted test credential"))
        );
        assertNotNull(reloaded);
        assertEquals(
                UserStatus.SUSPENDED,
                reloaded.getUser().getStatus(),
                "User status must remain SUSPENDED after Tx1 commits"
        );
        assertEquals(
                INITIAL_FAILED_ATTEMPTS,
                reloaded.getFailedLoginAttempts(),
                "Rejected authentication must not reset failedLoginAttempts"
        );
        assertNull(
                reloaded.getLockedUntil(),
                "Rejected authentication must not apply or alter lockedUntil"
        );
        assertEquals(
                initialVersion,
                reloaded.getVersion(),
                "Rejected authentication must not update LocalCredential or increment @Version"
        );
    }

    @Test
    void shouldRejectAuthenticationWhenPasswordIsReplacedConcurrentlyBeforeSuccessFinalization()
            throws Exception {
        // 1. Create a committed ACTIVE user, a real Argon2 credential (P1 -> H1), and 2 prior failed attempts.
        Long userId = persistTrackedActiveUser("Auth Password Race User", "auth-password-race");
        localCredentialService.createCredential(userId, CORRECT_PASSWORD);
        attemptService.recordFailedAttempt(userId);
        attemptService.recordFailedAttempt(userId);

        LocalCredential initial = newRequiresNewTransactionTemplate().execute(status ->
                localCredentialRepository.findWithUserByUserId(userId)
                        .orElseThrow(() -> new IllegalStateException("Expected test credential to exist"))
        );
        assertNotNull(initial);
        assertEquals(UserStatus.ACTIVE, initial.getUser().getStatus());
        assertEquals(INITIAL_FAILED_ATTEMPTS, initial.getFailedLoginAttempts());
        assertNull(initial.getLockedUntil());
        assertEquals(2L, initial.getVersion());

        String userEmail = initial.getUser().getEmail();
        String originalHashH1 = initial.getPasswordHash();
        assertNotNull(originalHashH1);
        assertTrue(
                passwordHashingService.matches(CORRECT_PASSWORD, originalHashH1),
                "Initial persisted hash H1 must match original password P1"
        );

        // Compute replacement Argon2 hash H2 outside any database transaction.
        assertFalse(
                TransactionSynchronizationManager.isActualTransactionActive(),
                "Replacement Argon2 hashing must occur outside any database transaction"
        );
        String replacementHashH2 = passwordHashingService.hash(REPLACEMENT_PASSWORD);
        assertNotNull(replacementHashH2);
        assertNotEquals(
                originalHashH1,
                replacementHashH2,
                "Replacement hash H2 must differ from original hash H1"
        );

        CountDownLatch tx1LockedLatch = new CountDownLatch(1);
        CountDownLatch releaseTx1Latch = new CountDownLatch(1);
        CountDownLatch tx2StartedLatch = new CountDownLatch(1);

        AtomicBoolean tx1LockedAndFlushed = new AtomicBoolean(false);
        AtomicBoolean tx1ReleasedBeforeTimeout = new AtomicBoolean(false);
        AtomicBoolean tx2Completed = new AtomicBoolean(false);
        AtomicBoolean tx2SucceededUnexpectedly = new AtomicBoolean(false);
        AtomicInteger outerTransactionsObserved = new AtomicInteger(0);

        AtomicReference<Integer> tx1BackendPid = new AtomicReference<>();
        AtomicReference<Throwable> tx1Failure = new AtomicReference<>();
        AtomicReference<BadCredentialsException> tx2BadCredentialsException = new AtomicReference<>();
        AtomicReference<Throwable> tx2UnexpectedFailure = new AtomicReference<>();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        Future<?> tx1Future = null;
        Future<?> tx2Future = null;
        LockWaitObservation lockWaitObservation = null;
        boolean tx2WasStillBlockedDuringObservation = false;
        boolean executorTerminated = false;

        try {
            // 2. Transaction 1 (Canonical Password Replacement): lock User first, confirm ACTIVE,
            //    lock LocalCredential second, replace password with H2, flush, and hold both locks.
            tx1Future = executor.submit(() -> {
                try {
                    TransactionTemplate tx1Template = newRequiresNewTransactionTemplate();
                    tx1Template.executeWithoutResult(status -> {
                        tx1BackendPid.set(currentPostgresBackendPid());

                        User lockedUser = userRepository.findByIdForUpdate(userId)
                                .orElseThrow(() -> new IllegalStateException("Expected test user to exist"));
                        if (lockedUser.getStatus() != UserStatus.ACTIVE) {
                            throw new IllegalStateException(
                                    "Expected ACTIVE user before canonical password replacement"
                            );
                        }

                        LocalCredential lockedCredential = localCredentialRepository
                                .findByUserIdForUpdate(userId)
                                .orElseThrow(() -> new IllegalStateException("Expected test credential to exist"));
                        lockedCredential.replacePassword(replacementHashH2);
                        localCredentialRepository.saveAndFlush(lockedCredential);

                        tx1LockedAndFlushed.set(true);
                        tx1LockedLatch.countDown();

                        try {
                            boolean released = releaseTx1Latch.await(
                                    TX1_MAX_HOLD_MILLIS,
                                    TimeUnit.MILLISECONDS
                            );
                            tx1ReleasedBeforeTimeout.set(released);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(
                                    "Password replacement transaction interrupted while holding row locks",
                                    ex
                            );
                        }
                    });
                } catch (Throwable ex) {
                    tx1Failure.set(ex);
                } finally {
                    tx1LockedLatch.countDown();
                }
            });

            assertTrue(
                    tx1LockedLatch.await(LATCH_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "Password replacement transaction Tx1 did not acquire locks and flush H2 in time"
            );
            rethrowIfPresent("Password replacement transaction Tx1 failed before holding locks", tx1Failure.get());
            assertTrue(
                    tx1LockedAndFlushed.get(),
                    "Password replacement transaction Tx1 must hold both row locks with flushed H2"
            );
            assertNotNull(tx1BackendPid.get(), "Password replacement transaction Tx1 backend PID must be captured");

            // 3. Transaction 2 (Real Authentication with old password P1): no outer transaction.
            //    Because Tx1 has not committed yet, Phase 1 reads committed H1 and verifies P1 via real Argon2,
            //    then Phase 2 (LocalCredentialSuccessService) blocks in PostgreSQL at findByIdForUpdate(userId).
            tx2Future = executor.submit(() -> {
                try {
                    if (TransactionSynchronizationManager.isActualTransactionActive()) {
                        outerTransactionsObserved.incrementAndGet();
                    }

                    tx2StartedLatch.countDown();
                    localAuthenticationService.authenticate(userEmail, CORRECT_PASSWORD);
                    tx2SucceededUnexpectedly.set(true);
                } catch (BadCredentialsException ex) {
                    tx2BadCredentialsException.set(ex);
                } catch (Throwable ex) {
                    tx2UnexpectedFailure.set(ex);
                } finally {
                    if (TransactionSynchronizationManager.isActualTransactionActive()) {
                        outerTransactionsObserved.incrementAndGet();
                    }
                    tx2Completed.set(true);
                    tx2StartedLatch.countDown();
                }
            });

            assertTrue(
                    tx2StartedLatch.await(LATCH_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "Authentication thread Tx2 did not start in time"
            );

            // 4. Coordinator: observe genuine PostgreSQL lock blocking behind Tx1 before releasing Tx1.
            lockWaitObservation = pollUntilBackendWaitsOnTx1Lock(
                    tx1BackendPid.get(),
                    LOCK_WAIT_POLL_DEADLINE_MILLIS,
                    tx1Failure,
                    tx2Completed
            );
            tx2WasStillBlockedDuringObservation = !tx2Completed.get();
        } finally {
            // Always release Tx1 before awaiting futures so neither thread can hang.
            releaseTx1Latch.countDown();

            try {
                awaitFutureQuietly(tx1Future, tx1Failure);
                awaitFutureQuietly(tx2Future, tx2UnexpectedFailure);
            } finally {
                executor.shutdownNow();
                executorTerminated = executor.awaitTermination(
                        FUTURE_COMPLETION_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS
                );
            }
        }

        // 5. Verify clean execution, genuine PostgreSQL lock contention, and stale-authentication rejection.
        rethrowIfPresent("Password replacement transaction Tx1 failed", tx1Failure.get());
        rethrowIfPresent(
                "Authentication thread Tx2 failed with unexpected exception",
                tx2UnexpectedFailure.get()
        );
        assertTrue(executorTerminated, "Concurrency test executor must terminate cleanly");
        assertEquals(
                0,
                outerTransactionsObserved.get(),
                "LocalAuthenticationService.authenticate() must not run inside an outer transaction"
        );
        assertTrue(
                tx1ReleasedBeforeTimeout.get(),
                "Password replacement transaction Tx1 should be released by the coordinator before its safety hold limit"
        );
        assertNotNull(
                lockWaitObservation,
                "Expected PostgreSQL pg_stat_activity to report authentication blocked on Tx1's User row lock"
        );
        assertNotEquals(
                tx1BackendPid.get().intValue(),
                lockWaitObservation.blockedPid(),
                "Blocked authentication session must be a distinct PostgreSQL backend from Tx1"
        );
        assertEquals("active", lockWaitObservation.state());
        assertEquals("Lock", lockWaitObservation.waitEventType());
        assertTrue(
                lockWaitObservation.blockedByTx1(),
                "Authentication transaction must be blocked specifically by Tx1's PostgreSQL backend PID"
        );
        assertTrue(
                tx2WasStillBlockedDuringObservation,
                "Authentication thread must not complete while Tx1 holds the User row lock"
        );
        assertFalse(
                tx2SucceededUnexpectedly.get(),
                "Stale authentication with old password P1 must not succeed after password replacement commits"
        );
        assertNotNull(
                tx2BadCredentialsException.get(),
                "Authentication must throw BadCredentialsException after concurrent password replacement commits"
        );
        assertEquals(
                EXPECTED_AUTH_FAILED_MESSAGE,
                tx2BadCredentialsException.get().getMessage(),
                "Authentication failure must preserve the generic error message"
        );

        // 6. Reload in a fresh transaction and verify final persisted state reflects only Tx1's replacement.
        LocalCredential reloaded = newRequiresNewTransactionTemplate().execute(status ->
                localCredentialRepository.findWithUserByUserId(userId)
                        .orElseThrow(() -> new IllegalStateException("Expected persisted test credential"))
        );
        assertNotNull(reloaded);
        assertEquals(
                UserStatus.ACTIVE,
                reloaded.getUser().getStatus(),
                "User must remain ACTIVE after password replacement"
        );

        String storedHash = reloaded.getPasswordHash();
        assertEquals(
                replacementHashH2,
                storedHash,
                "Stored password hash must equal replacement hash H2"
        );
        assertTrue(
                passwordHashingService.matches(REPLACEMENT_PASSWORD, storedHash),
                "Stored password hash must match replacement password P2"
        );
        assertFalse(
                passwordHashingService.matches(CORRECT_PASSWORD, storedHash),
                "Stored password hash must not match original password P1"
        );
        assertEquals(
                0,
                reloaded.getFailedLoginAttempts(),
                "Password replacement must reset failedLoginAttempts to 0"
        );
        assertNull(
                reloaded.getLockedUntil(),
                "lockedUntil must remain null after password replacement"
        );
        assertEquals(
                3L,
                reloaded.getVersion(),
                "Version must be 3L (incremented only by Tx1's password replacement, not mutated by Tx2)"
        );
    }

    @Test
    void shouldRejectStalePasswordHashUpgradeWhenPasswordIsReplacedConcurrently()
            throws Exception {
        // 1. Create a committed ACTIVE user and a real Argon2 credential (P1 -> H1).
        Long userId = persistTrackedActiveUser("Auth Hash Upgrade Race User", "auth-upgrade-race");
        localCredentialService.createCredential(userId, CORRECT_PASSWORD);

        LocalCredential initial = newRequiresNewTransactionTemplate().execute(status ->
                localCredentialRepository.findWithUserByUserId(userId)
                        .orElseThrow(() -> new IllegalStateException("Expected test credential to exist"))
        );
        assertNotNull(initial);
        assertEquals(UserStatus.ACTIVE, initial.getUser().getStatus());
        assertEquals(0, initial.getFailedLoginAttempts());
        assertNull(initial.getLockedUntil());
        assertEquals(0L, initial.getVersion());

        String originalHashH1 = initial.getPasswordHash();
        assertNotNull(originalHashH1);
        assertTrue(
                passwordHashingService.matches(CORRECT_PASSWORD, originalHashH1),
                "Initial persisted hash H1 must match original password P1"
        );

        // Compute both H1_upgraded and replacement hash H2 outside any database transaction.
        assertFalse(
                TransactionSynchronizationManager.isActualTransactionActive(),
                "Argon2 hashing must occur outside any database transaction"
        );
        String staleUpgradedHashH1 = passwordHashingService.hash(CORRECT_PASSWORD);
        String replacementHashH2 = passwordHashingService.hash(REPLACEMENT_PASSWORD);

        assertNotNull(staleUpgradedHashH1);
        assertNotNull(replacementHashH2);
        assertNotEquals(originalHashH1, replacementHashH2, "H1 and H2 must be distinct");
        assertNotEquals(originalHashH1, staleUpgradedHashH1, "H1 and H1_upgraded must be distinct");
        assertNotEquals(replacementHashH2, staleUpgradedHashH1, "H2 and H1_upgraded must be distinct");

        CountDownLatch tx1LockedLatch = new CountDownLatch(1);
        CountDownLatch releaseTx1Latch = new CountDownLatch(1);
        CountDownLatch tx2StartedLatch = new CountDownLatch(1);

        AtomicBoolean tx1LockedAndFlushed = new AtomicBoolean(false);
        AtomicBoolean tx1ReleasedBeforeTimeout = new AtomicBoolean(false);
        AtomicBoolean tx2Completed = new AtomicBoolean(false);
        AtomicInteger outerTransactionsObserved = new AtomicInteger(0);

        AtomicReference<Integer> tx1BackendPid = new AtomicReference<>();
        AtomicReference<Throwable> tx1Failure = new AtomicReference<>();
        AtomicReference<Boolean> tx2AuthResult = new AtomicReference<>();
        AtomicReference<Throwable> tx2UnexpectedFailure = new AtomicReference<>();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        Future<?> tx1Future = null;
        Future<?> tx2Future = null;
        LockWaitObservation lockWaitObservation = null;
        boolean tx2WasStillBlockedDuringObservation = false;
        boolean executorTerminated = false;

        try {
            // 2. Transaction 1 (Canonical Password Replacement): lock User first, confirm ACTIVE,
            //    lock LocalCredential second, replace password with H2, flush, and hold both locks.
            tx1Future = executor.submit(() -> {
                try {
                    TransactionTemplate tx1Template = newRequiresNewTransactionTemplate();
                    tx1Template.executeWithoutResult(status -> {
                        tx1BackendPid.set(currentPostgresBackendPid());

                        User lockedUser = userRepository.findByIdForUpdate(userId)
                                .orElseThrow(() -> new IllegalStateException("Expected test user to exist"));
                        if (lockedUser.getStatus() != UserStatus.ACTIVE) {
                            throw new IllegalStateException(
                                    "Expected ACTIVE user before canonical password replacement"
                            );
                        }

                        LocalCredential lockedCredential = localCredentialRepository
                                .findByUserIdForUpdate(userId)
                                .orElseThrow(() -> new IllegalStateException("Expected test credential to exist"));
                        lockedCredential.replacePassword(replacementHashH2);
                        localCredentialRepository.saveAndFlush(lockedCredential);

                        tx1LockedAndFlushed.set(true);
                        tx1LockedLatch.countDown();

                        try {
                            boolean released = releaseTx1Latch.await(
                                    TX1_MAX_HOLD_MILLIS,
                                    TimeUnit.MILLISECONDS
                            );
                            tx1ReleasedBeforeTimeout.set(released);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(
                                    "Password replacement transaction interrupted while holding row locks",
                                    ex
                            );
                        }
                    });
                } catch (Throwable ex) {
                    tx1Failure.set(ex);
                } finally {
                    tx1LockedLatch.countDown();
                }
            });

            assertTrue(
                    tx1LockedLatch.await(LATCH_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "Password replacement transaction Tx1 did not acquire locks and flush H2 in time"
            );
            rethrowIfPresent("Password replacement transaction Tx1 failed before holding locks", tx1Failure.get());
            assertTrue(
                    tx1LockedAndFlushed.get(),
                    "Password replacement transaction Tx1 must hold both row locks with flushed H2"
            );
            assertNotNull(tx1BackendPid.get(), "Password replacement transaction Tx1 backend PID must be captured");

            // 3. Transaction 2 (Stale Successful Authentication with H1_upgraded): no outer transaction.
            //    Calls real LocalCredentialSuccessService (REQUIRES_NEW) which blocks at findByIdForUpdate(userId).
            tx2Future = executor.submit(() -> {
                try {
                    if (TransactionSynchronizationManager.isActualTransactionActive()) {
                        outerTransactionsObserved.incrementAndGet();
                    }

                    tx2StartedLatch.countDown();
                    boolean authenticated = localCredentialSuccessService.completeSuccessfulAuthentication(
                            userId,
                            originalHashH1,
                            staleUpgradedHashH1
                    );
                    tx2AuthResult.set(authenticated);
                } catch (Throwable ex) {
                    tx2UnexpectedFailure.set(ex);
                } finally {
                    if (TransactionSynchronizationManager.isActualTransactionActive()) {
                        outerTransactionsObserved.incrementAndGet();
                    }
                    tx2Completed.set(true);
                    tx2StartedLatch.countDown();
                }
            });

            assertTrue(
                    tx2StartedLatch.await(LATCH_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "Stale hash-upgrade thread Tx2 did not start in time"
            );

            // 4. Coordinator: observe genuine PostgreSQL lock blocking behind Tx1 before releasing Tx1.
            lockWaitObservation = pollUntilBackendWaitsOnTx1Lock(
                    tx1BackendPid.get(),
                    LOCK_WAIT_POLL_DEADLINE_MILLIS,
                    tx1Failure,
                    tx2Completed
            );
            tx2WasStillBlockedDuringObservation = !tx2Completed.get();
        } finally {
            // Always release Tx1 before awaiting futures so neither thread can hang.
            releaseTx1Latch.countDown();

            try {
                awaitFutureQuietly(tx1Future, tx1Failure);
                awaitFutureQuietly(tx2Future, tx2UnexpectedFailure);
            } finally {
                executor.shutdownNow();
                executorTerminated = executor.awaitTermination(
                        FUTURE_COMPLETION_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS
                );
            }
        }

        // 5. Verify clean execution, genuine PostgreSQL lock blocking, and stale upgrade rejection.
        rethrowIfPresent("Password replacement transaction Tx1 failed", tx1Failure.get());
        rethrowIfPresent(
                "Stale hash-upgrade thread Tx2 failed with unexpected exception",
                tx2UnexpectedFailure.get()
        );
        assertTrue(executorTerminated, "Concurrency test executor must terminate cleanly");
        assertEquals(
                0,
                outerTransactionsObserved.get(),
                "LocalCredentialSuccessService must be invoked without an outer transaction"
        );
        assertTrue(
                tx1ReleasedBeforeTimeout.get(),
                "Password replacement transaction Tx1 should be released by the coordinator before its safety hold limit"
        );
        assertNotNull(
                lockWaitObservation,
                "Expected PostgreSQL pg_stat_activity to report Tx2 blocked on Tx1's User row lock"
        );
        assertNotEquals(
                tx1BackendPid.get().intValue(),
                lockWaitObservation.blockedPid(),
                "Blocked authentication session must be a distinct PostgreSQL backend from Tx1"
        );
        assertEquals("active", lockWaitObservation.state());
        assertEquals("Lock", lockWaitObservation.waitEventType());
        assertTrue(
                lockWaitObservation.blockedByTx1(),
                "Tx2 must be blocked specifically by Tx1's PostgreSQL backend PID"
        );
        assertTrue(
                tx2WasStillBlockedDuringObservation,
                "Tx2 must not complete while Tx1 holds the User row lock"
        );
        assertEquals(
                Boolean.FALSE,
                tx2AuthResult.get(),
                "completeSuccessfulAuthentication must return false when stored hash changed concurrently"
        );

        // 6. Reload in a fresh transaction and verify H2 is preserved and H1_upgraded was NOT applied.
        LocalCredential reloaded = newRequiresNewTransactionTemplate().execute(status ->
                localCredentialRepository.findWithUserByUserId(userId)
                        .orElseThrow(() -> new IllegalStateException("Expected persisted test credential"))
        );
        assertNotNull(reloaded);
        assertEquals(
                UserStatus.ACTIVE,
                reloaded.getUser().getStatus(),
                "User status must remain ACTIVE after password replacement"
        );

        String storedHash = reloaded.getPasswordHash();
        assertEquals(
                replacementHashH2,
                storedHash,
                "Stored password hash must equal replacement hash H2 exactly"
        );
        assertNotEquals(
                staleUpgradedHashH1,
                storedHash,
                "Stale upgraded hash H1_upgraded must not overwrite replacement hash H2"
        );
        assertNotEquals(
                originalHashH1,
                storedHash,
                "Original hash H1 must not remain stored after password replacement"
        );
        assertTrue(
                passwordHashingService.matches(REPLACEMENT_PASSWORD, storedHash),
                "Replacement password P2 must match stored hash H2"
        );
        assertFalse(
                passwordHashingService.matches(CORRECT_PASSWORD, storedHash),
                "Original password P1 must not match stored hash H2"
        );
        assertEquals(
                1L,
                reloaded.getVersion(),
                "Credential version must be 1L (incremented only by Tx1's password replacement)"
        );
        assertEquals(0, reloaded.getFailedLoginAttempts());
        assertNull(reloaded.getLockedUntil());
    }

    /**
     * Scenario 4 — Authentication vs. Concurrent Threshold Lockout.
     *
     * <p>Lock-hierarchy & deadlock reasoning:
     * <ul>
     *   <li>Transaction 1 locks only {@code local_credentials} (matching
     *       {@code LocalCredentialAttemptService}) and never requests or locks {@code users}
     *       (and updates only non-key columns, so PostgreSQL does not take an FK lock on {@code users}).</li>
     *   <li>Transaction 2 ({@code LocalCredentialSuccessService}) locks {@code users} first
     *       and then waits for {@code local_credentials}.</li>
     *   <li>Because Transaction 1 never waits for Transaction 2's {@code users} lock, the
     *       wait-for graph is strictly acyclic ({@code Tx2 -> Tx1}) and cannot deadlock.</li>
     * </ul>
     */
    @Test
    void shouldRejectAuthenticationWhenConcurrentFailedAttemptTriggersLockout()
            throws Exception {
        int expectedMaxFailedAttempts = 5;
        long expectedLockDurationMinutes = 15L;
        assertEquals(
                expectedMaxFailedAttempts,
                loginSecurityProperties.getMaxFailedAttempts(),
                "Configured security.login.max-failed-attempts must be 5"
        );
        assertEquals(
                expectedLockDurationMinutes,
                loginSecurityProperties.getLockDurationMinutes(),
                "Configured security.login.lock-duration-minutes must be 15"
        );

        // 1. Create a committed ACTIVE user, a real Argon2 credential (P1 -> H1), and 4 prior failed attempts.
        Long userId = persistTrackedActiveUser("Auth Threshold Lockout User", "auth-lockout-race");
        localCredentialService.createCredential(userId, CORRECT_PASSWORD);
        for (int i = 0; i < 4; i++) {
            attemptService.recordFailedAttempt(userId);
        }

        LocalCredential initial = newRequiresNewTransactionTemplate().execute(status ->
                localCredentialRepository.findWithUserByUserId(userId)
                        .orElseThrow(() -> new IllegalStateException("Expected test credential to exist"))
        );
        assertNotNull(initial);
        assertEquals(UserStatus.ACTIVE, initial.getUser().getStatus());
        assertEquals(4, initial.getFailedLoginAttempts());
        assertNull(initial.getLockedUntil());
        assertEquals(4L, initial.getVersion());

        String userEmail = initial.getUser().getEmail();
        String originalHashH1 = initial.getPasswordHash();
        assertNotNull(originalHashH1);
        assertTrue(
                passwordHashingService.matches(CORRECT_PASSWORD, originalHashH1),
                "Initial persisted hash H1 must match original password P1"
        );

        CountDownLatch tx1LockedLatch = new CountDownLatch(1);
        CountDownLatch releaseTx1Latch = new CountDownLatch(1);
        CountDownLatch tx2StartedLatch = new CountDownLatch(1);

        AtomicBoolean tx1LockedAndFlushed = new AtomicBoolean(false);
        AtomicBoolean tx1ReleasedBeforeTimeout = new AtomicBoolean(false);
        AtomicBoolean tx2Completed = new AtomicBoolean(false);
        AtomicBoolean tx2SucceededUnexpectedly = new AtomicBoolean(false);
        AtomicInteger outerTransactionsObserved = new AtomicInteger(0);

        AtomicReference<Integer> tx1BackendPid = new AtomicReference<>();
        AtomicReference<Throwable> tx1Failure = new AtomicReference<>();
        AtomicReference<BadCredentialsException> tx2BadCredentialsException = new AtomicReference<>();
        AtomicReference<Throwable> tx2UnexpectedFailure = new AtomicReference<>();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        Future<?> tx1Future = null;
        Future<?> tx2Future = null;
        LockWaitObservation lockWaitObservation = null;
        boolean tx2WasStillBlockedDuringObservation = false;
        boolean executorTerminated = false;

        Instant beforeLockoutWindow = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant afterLockoutWindow;

        try {
            // 2. Transaction 1 (Threshold Lockout): lock ONLY LocalCredential (never User),
            //    verify 4 attempts, record the 5th attempt + configured 15-minute lock, flush, and hold lock.
            tx1Future = executor.submit(() -> {
                try {
                    TransactionTemplate tx1Template = newRequiresNewTransactionTemplate();
                    tx1Template.executeWithoutResult(status -> {
                        tx1BackendPid.set(currentPostgresBackendPid());

                        LocalCredential lockedCredential = localCredentialRepository
                                .findByUserIdForUpdate(userId)
                                .orElseThrow(() -> new IllegalStateException("Expected test credential to exist"));
                        if (lockedCredential.getFailedLoginAttempts() != 4) {
                            throw new IllegalStateException(
                                    "Expected 4 failed attempts before recording threshold attempt, found "
                                            + lockedCredential.getFailedLoginAttempts()
                            );
                        }
                        if (lockedCredential.getLockedUntil() != null) {
                            throw new IllegalStateException(
                                    "Expected unlocked credential before recording 5th failed attempt"
                            );
                        }

                        Instant lockNow = Instant.now();
                        lockedCredential.recordFailedLoginAttempt();
                        lockedCredential.lockUntil(
                                lockNow.plus(
                                        loginSecurityProperties.getLockDurationMinutes(),
                                        ChronoUnit.MINUTES
                                )
                        );
                        localCredentialRepository.saveAndFlush(lockedCredential);

                        tx1LockedAndFlushed.set(true);
                        tx1LockedLatch.countDown();

                        try {
                            boolean released = releaseTx1Latch.await(
                                    TX1_MAX_HOLD_MILLIS,
                                    TimeUnit.MILLISECONDS
                            );
                            tx1ReleasedBeforeTimeout.set(released);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(
                                    "Lockout transaction interrupted while holding LocalCredential row lock",
                                    ex
                            );
                        }
                    });
                } catch (Throwable ex) {
                    tx1Failure.set(ex);
                } finally {
                    tx1LockedLatch.countDown();
                }
            });

            assertTrue(
                    tx1LockedLatch.await(LATCH_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "Lockout transaction Tx1 did not acquire and flush the LocalCredential row lock in time"
            );
            rethrowIfPresent("Lockout transaction Tx1 failed before holding lock", tx1Failure.get());
            assertTrue(
                    tx1LockedAndFlushed.get(),
                    "Lockout transaction Tx1 must hold the LocalCredential row lock with flushed 5th attempt"
            );
            assertNotNull(tx1BackendPid.get(), "Lockout transaction Tx1 backend PID must be captured");

            // 3. Transaction 2 (Real Authentication with correct password P1): no outer transaction.
            //    Phase 1 reads committed unlocked state (4 attempts) and passes real Argon2 verification.
            //    Phase 2 acquires User row lock first, then blocks in PostgreSQL on LocalCredential held by Tx1.
            tx2Future = executor.submit(() -> {
                try {
                    if (TransactionSynchronizationManager.isActualTransactionActive()) {
                        outerTransactionsObserved.incrementAndGet();
                    }

                    tx2StartedLatch.countDown();
                    localAuthenticationService.authenticate(userEmail, CORRECT_PASSWORD);
                    tx2SucceededUnexpectedly.set(true);
                } catch (BadCredentialsException ex) {
                    tx2BadCredentialsException.set(ex);
                } catch (Throwable ex) {
                    tx2UnexpectedFailure.set(ex);
                } finally {
                    if (TransactionSynchronizationManager.isActualTransactionActive()) {
                        outerTransactionsObserved.incrementAndGet();
                    }
                    tx2Completed.set(true);
                    tx2StartedLatch.countDown();
                }
            });

            assertTrue(
                    tx2StartedLatch.await(LATCH_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "Authentication thread Tx2 did not start in time"
            );

            // 4. Coordinator: observe genuine PostgreSQL lock blocking behind Tx1 before releasing Tx1.
            lockWaitObservation = pollUntilBackendWaitsOnTx1Lock(
                    tx1BackendPid.get(),
                    LOCK_WAIT_POLL_DEADLINE_MILLIS,
                    tx1Failure,
                    tx2Completed
            );
            tx2WasStillBlockedDuringObservation = !tx2Completed.get();
        } finally {
            // Always release Tx1 before awaiting futures so neither thread can hang.
            releaseTx1Latch.countDown();

            try {
                awaitFutureQuietly(tx1Future, tx1Failure);
                awaitFutureQuietly(tx2Future, tx2UnexpectedFailure);
            } finally {
                executor.shutdownNow();
                executorTerminated = executor.awaitTermination(
                        FUTURE_COMPLETION_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS
                );
            }
        }

        afterLockoutWindow = Instant.now().truncatedTo(ChronoUnit.MICROS).plus(1L, ChronoUnit.MICROS);

        // 5. Verify clean execution, real PostgreSQL lock wait, zero deadlock/timeout, and auth rejection.
        rethrowIfPresent("Lockout transaction Tx1 failed", tx1Failure.get());
        rethrowIfPresent(
                "Authentication thread Tx2 failed with unexpected exception (e.g. deadlock or timeout)",
                tx2UnexpectedFailure.get()
        );
        assertTrue(executorTerminated, "Concurrency test executor must terminate cleanly");
        assertEquals(
                0,
                outerTransactionsObserved.get(),
                "LocalAuthenticationService.authenticate() must not run inside an outer transaction"
        );
        assertTrue(
                tx1ReleasedBeforeTimeout.get(),
                "Lockout transaction Tx1 should be released by the coordinator before its safety hold limit"
        );
        assertNotNull(
                lockWaitObservation,
                "Expected PostgreSQL pg_stat_activity to report authentication blocked on Tx1's LocalCredential lock"
        );
        assertNotEquals(
                tx1BackendPid.get().intValue(),
                lockWaitObservation.blockedPid(),
                "Blocked authentication session must be a distinct PostgreSQL backend from Tx1"
        );
        assertEquals("active", lockWaitObservation.state());
        assertEquals("Lock", lockWaitObservation.waitEventType());
        assertTrue(
                lockWaitObservation.blockedByTx1(),
                "Authentication transaction must be blocked specifically by Tx1's PostgreSQL backend PID"
        );
        assertTrue(
                tx2WasStillBlockedDuringObservation,
                "Authentication thread must not complete while Tx1 holds the LocalCredential lock"
        );
        assertFalse(
                tx2SucceededUnexpectedly.get(),
                "Authentication with correct password P1 must not succeed after concurrent lockout commits"
        );
        assertNotNull(
                tx2BadCredentialsException.get(),
                "Authentication must throw BadCredentialsException after concurrent threshold lockout commits"
        );
        assertEquals(
                EXPECTED_AUTH_FAILED_MESSAGE,
                tx2BadCredentialsException.get().getMessage(),
                "Authentication failure must preserve the generic error message"
        );

        // 6. Reload in a fresh transaction and verify lockout state and version are preserved intact.
        LocalCredential reloaded = newRequiresNewTransactionTemplate().execute(status ->
                localCredentialRepository.findWithUserByUserId(userId)
                        .orElseThrow(() -> new IllegalStateException("Expected persisted test credential"))
        );
        assertNotNull(reloaded);
        assertEquals(
                UserStatus.ACTIVE,
                reloaded.getUser().getStatus(),
                "User must remain ACTIVE after credential lockout"
        );
        assertEquals(
                expectedMaxFailedAttempts,
                reloaded.getFailedLoginAttempts(),
                "failedLoginAttempts must remain 5 (not reset by rejected authentication)"
        );
        assertEquals(
                5L,
                reloaded.getVersion(),
                "Credential version must be 5L (incremented only by Tx1's 5th failed attempt)"
        );
        assertEquals(
                originalHashH1,
                reloaded.getPasswordHash(),
                "Stored password hash H1 must remain unchanged"
        );
        assertNotNull(
                reloaded.getLockedUntil(),
                "lockedUntil must be set after reaching the 5th failed attempt"
        );

        Instant expectedMinLockUntil = beforeLockoutWindow.plus(
                expectedLockDurationMinutes,
                ChronoUnit.MINUTES
        );
        Instant expectedMaxLockUntil = afterLockoutWindow.plus(
                expectedLockDurationMinutes,
                ChronoUnit.MINUTES
        );
        assertFalse(
                reloaded.getLockedUntil().isBefore(expectedMinLockUntil),
                "lockedUntil must not be earlier than beforeLockoutWindow + lockDurationMinutes"
        );
        assertFalse(
                reloaded.getLockedUntil().isAfter(expectedMaxLockUntil),
                "lockedUntil must not be later than afterLockoutWindow + lockDurationMinutes"
        );
        assertTrue(
                reloaded.isLocked(Instant.now()),
                "Account lock must remain active at assertion time"
        );
    }

    private LockWaitObservation pollUntilAuthenticationWaitsOnSuspensionLock(
            int tx1Pid,
            long deadlineMillis,
            AtomicReference<Throwable> tx1Failure,
            AtomicBoolean tx2Completed) throws SQLException {
        return pollUntilBackendWaitsOnTx1Lock(tx1Pid, deadlineMillis, tx1Failure, tx2Completed);
    }

    private LockWaitObservation pollUntilBackendWaitsOnTx1Lock(
            int tx1Pid,
            long deadlineMillis,
            AtomicReference<Throwable> tx1Failure,
            AtomicBoolean tx2Completed) throws SQLException {
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(deadlineMillis);

        while (System.nanoTime() < deadlineNanos) {
            if (tx1Failure.get() != null || tx2Completed.get()) {
                return null;
            }

            LockWaitObservation observation = findBackendBlockedByTx1(tx1Pid);
            if (observation != null
                    && "active".equals(observation.state())
                    && "Lock".equals(observation.waitEventType())
                    && observation.blockedByTx1()) {
                return observation;
            }

            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(LOCK_WAIT_POLL_INTERVAL_MILLIS));
        }

        return null;
    }

    private LockWaitObservation findBackendBlockedByTx1(int tx1Pid) throws SQLException {
        final String sql = """
                SELECT a.pid,
                       a.state,
                       a.wait_event_type,
                       a.wait_event,
                       ? = ANY(pg_blocking_pids(a.pid)) AS blocked_by_tx1
                FROM pg_stat_activity a
                WHERE a.datname = current_database()
                  AND a.pid <> ?
                  AND a.state = 'active'
                  AND a.wait_event_type = 'Lock'
                  AND ? = ANY(pg_blocking_pids(a.pid))
                """;

        try (Connection connection = dataSource.getConnection();
             PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setInt(1, tx1Pid);
            stmt.setInt(2, tx1Pid);
            stmt.setInt(3, tx1Pid);

            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new LockWaitObservation(
                        rs.getInt("pid"),
                        rs.getString("state"),
                        rs.getString("wait_event_type"),
                        rs.getString("wait_event"),
                        rs.getBoolean("blocked_by_tx1")
                );
            }
        }
    }

    private static void awaitFutureQuietly(Future<?> future, AtomicReference<Throwable> failureRef) {
        if (future == null) {
            return;
        }
        try {
            future.get(FUTURE_COMPLETION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            failureRef.compareAndSet(null, ex);
        } catch (Throwable ex) {
            failureRef.compareAndSet(null, ex);
        }
    }

    private static void rethrowIfPresent(String context, Throwable failure) {
        if (failure != null) {
            fail(context + ": " + failure.getMessage(), failure);
        }
    }

    private record LockWaitObservation(
            int blockedPid,
            String state,
            String waitEventType,
            String waitEvent,
            boolean blockedByTx1) {
    }
}

