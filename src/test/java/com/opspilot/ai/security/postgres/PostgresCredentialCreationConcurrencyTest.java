package com.opspilot.ai.security.postgres;

import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.security.service.LocalCredentialService;
import com.opspilot.ai.security.service.PasswordHashingService;
import com.opspilot.ai.user.model.UserStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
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
class PostgresCredentialCreationConcurrencyTest extends AbstractPostgresConcurrencyTest {

    private static final int WORKER_COUNT = 5;
    private static final int MIN_REQUIRED_SIMULTANEOUS_BLOCKED_WORKERS = 2;
    private static final String EXPECTED_DUPLICATE_MESSAGE =
            "Credentials already exist for this user";

    private static final long LATCH_WAIT_TIMEOUT_SECONDS = 5L;
    private static final long TX0_MAX_HOLD_MILLIS = 3_000L;
    private static final long LOCK_QUEUE_POLL_DEADLINE_MILLIS = 1_800L;
    private static final long LOCK_QUEUE_POLL_INTERVAL_MILLIS = 25L;
    private static final long FUTURE_COMPLETION_TIMEOUT_SECONDS = 20L;

    @Autowired
    private LocalCredentialService localCredentialService;

    @Autowired
    private PasswordHashingService passwordHashingService;

    @Test
    void shouldAllowOnlyOneCredentialCreationAcrossFiveConcurrentThreadsUnderPostgresRowLockContention()
            throws Exception {
        Long userId = persistTrackedActiveUser("Concurrent Credential User", "cred-create");

        CountDownLatch tx0LockAcquiredLatch = new CountDownLatch(1);
        CountDownLatch releaseTx0Latch = new CountDownLatch(1);
        CountDownLatch workersReadyLatch = new CountDownLatch(WORKER_COUNT);
        CountDownLatch workersStartLatch = new CountDownLatch(1);

        AtomicBoolean tx0LockAcquired = new AtomicBoolean(false);
        AtomicBoolean tx0ReleasedBeforeTimeout = new AtomicBoolean(false);
        AtomicReference<Integer> tx0BackendPid = new AtomicReference<>();
        AtomicReference<Throwable> tx0Failure = new AtomicReference<>();

        AtomicInteger outerTransactionsObserved = new AtomicInteger(0);
        List<String> allCandidatePasswords = new ArrayList<>(WORKER_COUNT);
        List<String> winningPasswords = new CopyOnWriteArrayList<>();
        List<IllegalStateException> duplicateFailures = new CopyOnWriteArrayList<>();
        List<Throwable> unexpectedFailures = new CopyOnWriteArrayList<>();

        // 1 thread for the Tx0 release gate + 5 threads for concurrent credential creation workers.
        ExecutorService executor = Executors.newFixedThreadPool(WORKER_COUNT + 1);
        Future<?> tx0Future = null;
        List<Future<?>> workerFutures = new ArrayList<>(WORKER_COUNT);
        int maxObservedBlockedWorkers = 0;
        boolean executorTerminated = false;

        try {
            // 1. Start Tx0 gate transaction to lock the parent User row before releasing the 5 workers.
            tx0Future = executor.submit(() -> {
                try {
                    TransactionTemplate tx0Template = newRequiresNewTransactionTemplate();
                    tx0Template.executeWithoutResult(status -> {
                        tx0BackendPid.set(currentPostgresBackendPid());
                        userRepository.findByIdForUpdate(userId)
                                .orElseThrow(() -> new IllegalStateException("Expected test user to exist"));

                        tx0LockAcquired.set(true);
                        tx0LockAcquiredLatch.countDown();

                        try {
                            boolean released = releaseTx0Latch.await(
                                    TX0_MAX_HOLD_MILLIS,
                                    TimeUnit.MILLISECONDS
                            );
                            tx0ReleasedBeforeTimeout.set(released);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(
                                    "Gate transaction interrupted while holding User row lock",
                                    ex
                            );
                        }
                    });
                } catch (Throwable ex) {
                    tx0Failure.set(ex);
                } finally {
                    tx0LockAcquiredLatch.countDown();
                }
            });

            assertTrue(
                    tx0LockAcquiredLatch.await(LATCH_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "Gate transaction Tx0 did not acquire the User row lock in time"
            );
            rethrowIfPresent("Gate transaction Tx0 failed before holding lock", tx0Failure.get());
            assertTrue(tx0LockAcquired.get(), "Gate transaction Tx0 must hold the User row lock");
            assertNotNull(tx0BackendPid.get(), "Gate transaction Tx0 backend PID must be captured");

            // 2. Submit five independent workers invoking the real production LocalCredentialService.
            for (int i = 0; i < WORKER_COUNT; i++) {
                String candidatePassword = "ConcurrentPostgresPass-" + i + "-Valid!";
                allCandidatePasswords.add(candidatePassword);

                workerFutures.add(executor.submit(() -> {
                    workersReadyLatch.countDown();
                    try {
                        if (!workersStartLatch.await(LATCH_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                            unexpectedFailures.add(
                                    new IllegalStateException("Worker timed out waiting for start gate")
                            );
                            return;
                        }

                        if (TransactionSynchronizationManager.isActualTransactionActive()) {
                            outerTransactionsObserved.incrementAndGet();
                        }

                        localCredentialService.createCredential(userId, candidatePassword);
                        winningPasswords.add(candidatePassword);
                    } catch (IllegalStateException ex) {
                        if (EXPECTED_DUPLICATE_MESSAGE.equals(ex.getMessage())) {
                            duplicateFailures.add(ex);
                        } else {
                            unexpectedFailures.add(ex);
                        }
                    } catch (Throwable ex) {
                        unexpectedFailures.add(ex);
                    } finally {
                        if (TransactionSynchronizationManager.isActualTransactionActive()) {
                            outerTransactionsObserved.incrementAndGet();
                        }
                    }
                }));
            }

            assertTrue(
                    workersReadyLatch.await(LATCH_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "All five worker threads must reach the start gate"
            );

            // 3. Release all five workers; each runs Argon2 outside any DB transaction,
            //    then blocks in PostgreSQL at LocalCredentialCreationService's findByIdForUpdate.
            workersStartLatch.countDown();

            // 4. Poll PostgreSQL pg_stat_activity + pg_blocking_pids() until all five workers
            //    are queued behind Tx0 (or the bounded deadline elapses).
            maxObservedBlockedWorkers = pollBlockedWorkerCountBehindGate(
                    tx0BackendPid.get(),
                    WORKER_COUNT,
                    LOCK_QUEUE_POLL_DEADLINE_MILLIS,
                    tx0Failure,
                    unexpectedFailures
            );
        } finally {
            // Always release latches before awaiting futures so no thread can hang.
            workersStartLatch.countDown();
            releaseTx0Latch.countDown();

            try {
                awaitFutureQuietly(tx0Future, tx0Failure);
                for (Future<?> workerFuture : workerFutures) {
                    awaitWorkerFutureQuietly(workerFuture, unexpectedFailures);
                }
            } finally {
                executor.shutdownNow();
                executorTerminated = executor.awaitTermination(
                        FUTURE_COMPLETION_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS
                );
            }
        }

        // 5. Verify clean execution with no unexpected exceptions, deadlocks, or timeouts.
        rethrowIfPresent("Gate transaction Tx0 failed", tx0Failure.get());
        assertTrue(
                unexpectedFailures.isEmpty(),
                () -> "Expected zero unexpected exceptions (including deadlocks, timeouts, or PK violations), "
                        + "but got " + unexpectedFailures.size() + ": " + unexpectedFailures
        );
        assertTrue(executorTerminated, "Concurrency test executor must terminate cleanly");
        assertEquals(
                0,
                outerTransactionsObserved.get(),
                "Workers must not execute LocalCredentialService.createCredential inside an outer transaction"
        );
        assertTrue(
                tx0ReleasedBeforeTimeout.get(),
                "Gate transaction Tx0 should be released by the coordinator before its safety hold limit"
        );
        assertTrue(
                maxObservedBlockedWorkers >= MIN_REQUIRED_SIMULTANEOUS_BLOCKED_WORKERS,
                "Expected at least " + MIN_REQUIRED_SIMULTANEOUS_BLOCKED_WORKERS
                        + " workers simultaneously blocked behind Tx0 in PostgreSQL pg_stat_activity, "
                        + "but observed " + maxObservedBlockedWorkers
        );

        // 6. Verify exactly one winner and four expected duplicate rejections.
        assertEquals(
                1,
                winningPasswords.size(),
                "Exactly one concurrent credential creation request must succeed"
        );
        assertEquals(
                WORKER_COUNT - 1,
                duplicateFailures.size(),
                "Exactly four concurrent credential creation requests must fail with duplicate IllegalStateException"
        );

        // 7. Verify persisted database state scoped strictly to the target userId.
        assertEquals(
                1,
                countCredentialsForUser(userId),
                "Exactly one local_credentials row must exist for the target user"
        );

        LocalCredential persisted = newRequiresNewTransactionTemplate().execute(status ->
                localCredentialRepository.findWithUserByUserId(userId)
                        .orElseThrow(() -> new IllegalStateException("Expected persisted credential"))
        );
        assertNotNull(persisted);
        assertEquals(userId, persisted.getUserId());
        assertEquals(userId, persisted.getUser().getId());
        assertEquals(UserStatus.ACTIVE, persisted.getUser().getStatus());
        assertEquals(0L, persisted.getVersion());
        assertEquals(0, persisted.getFailedLoginAttempts());
        assertNull(persisted.getLockedUntil());
        assertFalse(persisted.isMustChangePassword());

        String winningPassword = winningPasswords.get(0);
        String storedHash = persisted.getPasswordHash();
        assertNotNull(storedHash);
        assertNotEquals(winningPassword, storedHash);
        assertTrue(storedHash.startsWith("$argon2id$"));
        assertTrue(
                passwordHashingService.matches(winningPassword, storedHash),
                "Persisted Argon2id hash must match the winning worker's password"
        );

        for (String candidatePassword : allCandidatePasswords) {
            if (!candidatePassword.equals(winningPassword)) {
                assertFalse(
                        passwordHashingService.matches(candidatePassword, storedHash),
                        "Persisted Argon2id hash must not match any losing worker's password"
                );
            }
        }
    }

    /**
     * Counts active backends waiting on a PostgreSQL lock directly or transitively behind Tx0.
     *
     * <p>In PostgreSQL, when multiple transactions contend for the same row lock, the first waiter
     * blocks directly on Tx0's transactionid lock while subsequent waiters block on the first
     * waiter's heavyweight tuple lock. Following pg_blocking_pids() recursively captures the full
     * wait queue rooted at Tx0 without false positives from unrelated sessions.
     */
    private int pollBlockedWorkerCountBehindGate(
            int tx0Pid,
            int targetBlockedCount,
            long deadlineMillis,
            AtomicReference<Throwable> tx0Failure,
            List<Throwable> unexpectedFailures) throws SQLException {
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(deadlineMillis);
        int maxObserved = 0;

        while (System.nanoTime() < deadlineNanos) {
            if (tx0Failure.get() != null || !unexpectedFailures.isEmpty()) {
                return maxObserved;
            }

            int blockedNow = countBackendsBlockedByGate(tx0Pid);
            if (blockedNow > maxObserved) {
                maxObserved = blockedNow;
            }
            if (blockedNow >= targetBlockedCount) {
                return maxObserved;
            }

            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(LOCK_QUEUE_POLL_INTERVAL_MILLIS));
        }

        return maxObserved;
    }

    private int countBackendsBlockedByGate(int tx0Pid) throws SQLException {
        final String sql = """
                WITH RECURSIVE blocked_chain(pid) AS (
                    SELECT a.pid
                    FROM pg_stat_activity a
                    WHERE a.datname = current_database()
                      AND a.state = 'active'
                      AND a.wait_event_type = 'Lock'
                      AND ? = ANY(pg_blocking_pids(a.pid))
                    UNION
                    SELECT a.pid
                    FROM pg_stat_activity a
                    JOIN blocked_chain bc
                      ON bc.pid = ANY(pg_blocking_pids(a.pid))
                    WHERE a.datname = current_database()
                      AND a.state = 'active'
                      AND a.wait_event_type = 'Lock'
                )
                SELECT count(*) FROM blocked_chain
                """;

        try (Connection connection = dataSource.getConnection();
             PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setInt(1, tx0Pid);

            try (ResultSet rs = stmt.executeQuery()) {
                assertTrue(rs.next(), "Recursive pg_stat_activity lock query must return a count");
                return rs.getInt(1);
            }
        }
    }

    private int countCredentialsForUser(Long userId) throws SQLException {
        final String sql = "SELECT count(*) FROM local_credentials WHERE user_id = ?";

        try (Connection connection = dataSource.getConnection();
             PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setLong(1, userId);

            try (ResultSet rs = stmt.executeQuery()) {
                assertTrue(rs.next(), "Credential count query must return a row");
                return rs.getInt(1);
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

    private static void awaitWorkerFutureQuietly(
            Future<?> future,
            List<Throwable> unexpectedFailures) {
        if (future == null) {
            return;
        }
        try {
            future.get(FUTURE_COMPLETION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            unexpectedFailures.add(ex);
        } catch (Throwable ex) {
            unexpectedFailures.add(ex);
        }
    }

    private static void rethrowIfPresent(String context, Throwable failure) {
        if (failure != null) {
            fail(context + ": " + failure.getMessage(), failure);
        }
    }
}

