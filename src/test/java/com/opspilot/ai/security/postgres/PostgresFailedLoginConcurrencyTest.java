package com.opspilot.ai.security.postgres;

import com.opspilot.ai.security.config.LoginSecurityProperties;
import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.security.service.LocalCredentialAttemptService;
import com.opspilot.ai.security.service.LocalCredentialService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

@EnabledIf("com.opspilot.ai.security.postgres.AbstractPostgresConcurrencyTest#hasPostgresTestCredentials")
class PostgresFailedLoginConcurrencyTest extends AbstractPostgresConcurrencyTest {

    private static final int WORKER_COUNT = 5;
    private static final int MIN_REQUIRED_SIMULTANEOUS_BLOCKED_WORKERS = 2;
    private static final int EXPECTED_MAX_FAILED_ATTEMPTS = 5;
    private static final long EXPECTED_LOCK_DURATION_MINUTES = 15L;
    private static final String INITIAL_VALID_PASSWORD = "InitialPostgresLockoutPass123!";

    private static final long LATCH_WAIT_TIMEOUT_SECONDS = 5L;
    private static final long TX0_MAX_HOLD_MILLIS = 3_000L;
    private static final long LOCK_QUEUE_POLL_DEADLINE_MILLIS = 1_800L;
    private static final long LOCK_QUEUE_POLL_INTERVAL_MILLIS = 25L;
    private static final long FUTURE_COMPLETION_TIMEOUT_SECONDS = 15L;

    @Autowired
    private LocalCredentialService localCredentialService;

    @Autowired
    private LocalCredentialAttemptService attemptService;

    @Autowired
    private LoginSecurityProperties loginSecurityProperties;

    @Test
    void shouldSerializeFiveConcurrentFailedLoginAttemptsAndLockAccountWithoutLostIncrements()
            throws Exception {
        assertEquals(
                EXPECTED_MAX_FAILED_ATTEMPTS,
                loginSecurityProperties.getMaxFailedAttempts(),
                "Configured security.login.max-failed-attempts must match expected lockout policy"
        );
        assertEquals(
                EXPECTED_LOCK_DURATION_MINUTES,
                loginSecurityProperties.getLockDurationMinutes(),
                "Configured security.login.lock-duration-minutes must match expected lockout policy"
        );

        Long userId = persistTrackedActiveUser("Concurrent Lockout User", "failed-login");
        localCredentialService.createCredential(userId, INITIAL_VALID_PASSWORD);

        LocalCredential initial = newRequiresNewTransactionTemplate().execute(status ->
                localCredentialRepository.findById(userId)
                        .orElseThrow(() -> new IllegalStateException("Expected newly created credential"))
        );
        assertNotNull(initial);
        assertEquals(0, initial.getFailedLoginAttempts());
        assertNull(initial.getLockedUntil());
        assertEquals(0L, initial.getVersion());

        CountDownLatch tx0LockAcquiredLatch = new CountDownLatch(1);
        CountDownLatch releaseTx0Latch = new CountDownLatch(1);
        CountDownLatch workersReadyLatch = new CountDownLatch(WORKER_COUNT);
        CountDownLatch workersStartLatch = new CountDownLatch(1);

        AtomicBoolean tx0LockAcquired = new AtomicBoolean(false);
        AtomicBoolean tx0ReleasedBeforeTimeout = new AtomicBoolean(false);
        AtomicReference<Integer> tx0BackendPid = new AtomicReference<>();
        AtomicReference<Throwable> tx0Failure = new AtomicReference<>();

        AtomicInteger completedWorkers = new AtomicInteger(0);
        AtomicInteger outerTransactionsObserved = new AtomicInteger(0);
        List<Throwable> workerFailures = new CopyOnWriteArrayList<>();

        // 1 thread for the Tx0 release gate + 5 threads for concurrent failed-attempt workers.
        ExecutorService executor = Executors.newFixedThreadPool(WORKER_COUNT + 1);
        Future<?> tx0Future = null;
        List<Future<?>> workerFutures = new ArrayList<>(WORKER_COUNT);
        int maxObservedBlockedWorkers = 0;
        boolean executorTerminated = false;

        Instant beforeAttemptsWindow;
        Instant afterAttemptsWindow;

        try {
            // 1. Start Tx0 gate transaction to lock the target local_credentials row.
            tx0Future = executor.submit(() -> {
                try {
                    TransactionTemplate tx0Template = newRequiresNewTransactionTemplate();
                    tx0Template.executeWithoutResult(status -> {
                        tx0BackendPid.set(currentPostgresBackendPid());
                        localCredentialRepository.findByUserIdForUpdate(userId)
                                .orElseThrow(() -> new IllegalStateException("Expected test credential to exist"));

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
                                    "Gate transaction interrupted while holding LocalCredential row lock",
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
                    "Gate transaction Tx0 did not acquire the LocalCredential row lock in time"
            );
            rethrowIfPresent("Gate transaction Tx0 failed before holding lock", tx0Failure.get());
            assertTrue(tx0LockAcquired.get(), "Gate transaction Tx0 must hold the LocalCredential row lock");
            assertNotNull(tx0BackendPid.get(), "Gate transaction Tx0 backend PID must be captured");

            // 2. Submit five independent workers invoking the real REQUIRES_NEW attempt service.
            for (int i = 0; i < WORKER_COUNT; i++) {
                workerFutures.add(executor.submit(() -> {
                    workersReadyLatch.countDown();
                    try {
                        if (!workersStartLatch.await(LATCH_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                            workerFailures.add(
                                    new IllegalStateException("Worker timed out waiting for start gate")
                            );
                            return;
                        }

                        if (TransactionSynchronizationManager.isActualTransactionActive()) {
                            outerTransactionsObserved.incrementAndGet();
                        }

                        attemptService.recordFailedAttempt(userId);
                        completedWorkers.incrementAndGet();
                    } catch (Throwable ex) {
                        workerFailures.add(ex);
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

            // 3. Capture lower timestamp bound before workers can acquire locks, then release workers.
            beforeAttemptsWindow = Instant.now().truncatedTo(ChronoUnit.MICROS);
            workersStartLatch.countDown();

            // 4. Poll PostgreSQL pg_stat_activity + recursive pg_blocking_pids() until all five workers
            //    are queued behind Tx0 (or the bounded deadline elapses).
            maxObservedBlockedWorkers = pollBlockedWorkerCountBehindGate(
                    tx0BackendPid.get(),
                    WORKER_COUNT,
                    LOCK_QUEUE_POLL_DEADLINE_MILLIS,
                    tx0Failure,
                    workerFailures
            );
        } finally {
            // Always release latches before awaiting futures so no thread can hang.
            workersStartLatch.countDown();
            releaseTx0Latch.countDown();

            try {
                awaitFutureQuietly(tx0Future, tx0Failure);
                for (Future<?> workerFuture : workerFutures) {
                    awaitWorkerFutureQuietly(workerFuture, workerFailures);
                }
            } finally {
                executor.shutdownNow();
                executorTerminated = executor.awaitTermination(
                        FUTURE_COMPLETION_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS
                );
            }
        }

        // PostgreSQL TIMESTAMPTZ has microsecond precision; add 1 microsecond headroom for rounding.
        afterAttemptsWindow = Instant.now().truncatedTo(ChronoUnit.MICROS).plus(1L, ChronoUnit.MICROS);

        // 5. Verify clean concurrent execution with zero failures, deadlocks, timeouts, or optimistic lock errors.
        rethrowIfPresent("Gate transaction Tx0 failed", tx0Failure.get());
        assertTrue(
                workerFailures.isEmpty(),
                "Expected zero worker failures (no optimistic lock failures, deadlocks, or timeouts), "
                        + "but got " + workerFailures.size() + ": " + workerFailures
        );
        assertTrue(executorTerminated, "Concurrency test executor must terminate cleanly");
        assertEquals(
                0,
                outerTransactionsObserved.get(),
                "Workers must invoke LocalCredentialAttemptService without an outer transaction"
        );
        assertEquals(
                WORKER_COUNT,
                completedWorkers.get(),
                "All five failed-attempt workers must complete successfully"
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

        // 6. Reload in a fresh transaction and verify exact persisted lockout state and version.
        LocalCredential reloaded = newRequiresNewTransactionTemplate().execute(status ->
                localCredentialRepository.findById(userId)
                        .orElseThrow(() -> new IllegalStateException("Expected persisted test credential"))
        );
        assertNotNull(reloaded);
        assertEquals(
                EXPECTED_MAX_FAILED_ATTEMPTS,
                reloaded.getFailedLoginAttempts(),
                "All five concurrent failed attempts must be persisted without lost increments"
        );
        assertEquals(
                (long) WORKER_COUNT,
                reloaded.getVersion(),
                "Exactly five committed updates must increment @Version from 0 to 5"
        );
        assertNotNull(
                reloaded.getLockedUntil(),
                "Account must be locked once failedLoginAttempts reaches the configured threshold"
        );

        Instant expectedMinLockUntil = beforeAttemptsWindow.plus(
                EXPECTED_LOCK_DURATION_MINUTES,
                ChronoUnit.MINUTES
        );
        Instant expectedMaxLockUntil = afterAttemptsWindow.plus(
                EXPECTED_LOCK_DURATION_MINUTES,
                ChronoUnit.MINUTES
        );
        assertFalse(
                reloaded.getLockedUntil().isBefore(expectedMinLockUntil),
                "lockedUntil must not be earlier than beforeAttemptsWindow + lockDurationMinutes"
        );
        assertFalse(
                reloaded.getLockedUntil().isAfter(expectedMaxLockUntil),
                "lockedUntil must not be later than afterAttemptsWindow + lockDurationMinutes"
        );
        assertTrue(
                reloaded.isLocked(afterAttemptsWindow),
                "Account must remain actively locked immediately after threshold lockout"
        );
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
            List<Throwable> workerFailures) throws SQLException {
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(deadlineMillis);
        int maxObserved = 0;

        while (System.nanoTime() < deadlineNanos) {
            if (tx0Failure.get() != null || !workerFailures.isEmpty()) {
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
            List<Throwable> workerFailures) {
        if (future == null) {
            return;
        }
        try {
            future.get(FUTURE_COMPLETION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            workerFailures.add(ex);
        } catch (Throwable ex) {
            workerFailures.add(ex);
        }
    }

    private static void rethrowIfPresent(String context, Throwable failure) {
        if (failure != null) {
            fail(context + ": " + failure.getMessage(), failure);
        }
    }
}

