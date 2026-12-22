package com.opspilot.ai.security.postgres;

import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.model.UserStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

@EnabledIf("com.opspilot.ai.security.postgres.AbstractPostgresConcurrencyTest#hasPostgresTestCredentials")
class PostgresRowLockingConcurrencyTest extends AbstractPostgresConcurrencyTest {

    private static final long LATCH_WAIT_TIMEOUT_SECONDS = 5L;
    private static final long TX1_MAX_HOLD_MILLIS = 3_500L;
    private static final long LOCK_WAIT_POLL_DEADLINE_MILLIS = 2_500L;
    private static final long LOCK_WAIT_POLL_INTERVAL_MILLIS = 25L;
    private static final long FUTURE_COMPLETION_TIMEOUT_SECONDS = 10L;

    @Test
    void shouldBlockSecondTransactionOnFindByIdForUpdateUntilFirstCommitsAndObserveCommittedUpdate()
            throws Exception {
        Long userId = persistTrackedActiveUser("Postgres Lock Test User", "row-lock-user");

        CountDownLatch tx1LockAcquiredLatch = new CountDownLatch(1);
        CountDownLatch releaseTx1Latch = new CountDownLatch(1);
        CountDownLatch tx2AttemptingLockLatch = new CountDownLatch(1);

        AtomicBoolean tx1LockAcquired = new AtomicBoolean(false);
        AtomicBoolean tx1ReleasedBeforeTimeout = new AtomicBoolean(false);
        AtomicBoolean tx2LockAcquired = new AtomicBoolean(false);

        AtomicReference<Integer> tx1BackendPid = new AtomicReference<>();
        AtomicReference<Integer> tx2BackendPid = new AtomicReference<>();
        AtomicReference<UserStatus> tx2ObservedStatus = new AtomicReference<>();
        AtomicReference<Throwable> tx1Failure = new AtomicReference<>();
        AtomicReference<Throwable> tx2Failure = new AtomicReference<>();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        Future<?> tx1Future = null;
        Future<?> tx2Future = null;
        LockWaitObservation lockWaitObservation = null;
        boolean tx2WasStillBlockedDuringObservation = false;
        boolean executorTerminated = false;

        try {
            tx1Future = executor.submit(() -> {
                try {
                    TransactionTemplate tx1Template = newRequiresNewTransactionTemplate();
                    tx1Template.executeWithoutResult(status -> {
                        tx1BackendPid.set(currentPostgresBackendPid());

                        User lockedUser = userRepository.findByIdForUpdate(userId)
                                .orElseThrow(() -> new IllegalStateException("Expected test user to exist"));
                        lockedUser.suspend();
                        userRepository.saveAndFlush(lockedUser);

                        tx1LockAcquired.set(true);
                        tx1LockAcquiredLatch.countDown();

                        try {
                            boolean released = releaseTx1Latch.await(
                                    TX1_MAX_HOLD_MILLIS,
                                    TimeUnit.MILLISECONDS
                            );
                            tx1ReleasedBeforeTimeout.set(released);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException("Transaction 1 interrupted while holding lock", ex);
                        }
                    });
                } catch (Throwable ex) {
                    tx1Failure.set(ex);
                } finally {
                    tx1LockAcquiredLatch.countDown();
                }
            });

            assertTrue(
                    tx1LockAcquiredLatch.await(LATCH_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "Transaction 1 did not acquire the user row lock in time"
            );
            rethrowIfPresent("Transaction 1 failed before holding lock", tx1Failure.get());
            assertTrue(tx1LockAcquired.get(), "Transaction 1 must have acquired and flushed the row lock");
            assertNotNull(tx1BackendPid.get(), "Transaction 1 PostgreSQL backend PID must be captured");

            tx2Future = executor.submit(() -> {
                try {
                    TransactionTemplate tx2Template = newRequiresNewTransactionTemplate();
                    tx2Template.executeWithoutResult(status -> {
                        tx2BackendPid.set(currentPostgresBackendPid());
                        tx2AttemptingLockLatch.countDown();

                        User lockedUser = userRepository.findByIdForUpdate(userId)
                                .orElseThrow(() -> new IllegalStateException("Expected test user to exist"));
                        tx2ObservedStatus.set(lockedUser.getStatus());
                        tx2LockAcquired.set(true);
                    });
                } catch (Throwable ex) {
                    tx2Failure.set(ex);
                } finally {
                    tx2AttemptingLockLatch.countDown();
                }
            });

            assertTrue(
                    tx2AttemptingLockLatch.await(LATCH_WAIT_TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    "Transaction 2 did not start lock acquisition in time"
            );
            rethrowIfPresent("Transaction 2 failed before attempting lock", tx2Failure.get());
            assertNotNull(tx2BackendPid.get(), "Transaction 2 PostgreSQL backend PID must be captured");
            assertNotEquals(
                    tx1BackendPid.get(),
                    tx2BackendPid.get(),
                    "Transaction 1 and Transaction 2 must run on distinct PostgreSQL backend sessions"
            );

            lockWaitObservation = pollUntilBackendWaitsOnLock(
                    tx1BackendPid.get(),
                    tx2BackendPid.get(),
                    LOCK_WAIT_POLL_DEADLINE_MILLIS,
                    tx1Failure,
                    tx2Failure
            );
            tx2WasStillBlockedDuringObservation = !tx2LockAcquired.get();
        } finally {
            // Always unblock Transaction 1 before awaiting futures so neither thread hangs.
            releaseTx1Latch.countDown();

            try {
                awaitFutureQuietly(tx1Future, tx1Failure);
                awaitFutureQuietly(tx2Future, tx2Failure);
            } finally {
                executor.shutdownNow();
                executorTerminated = executor.awaitTermination(
                        FUTURE_COMPLETION_TIMEOUT_SECONDS,
                        TimeUnit.SECONDS
                );
            }
        }

        rethrowIfPresent("Transaction 1 failed", tx1Failure.get());
        rethrowIfPresent("Transaction 2 failed", tx2Failure.get());
        assertTrue(executorTerminated, "Concurrency test executor must terminate cleanly");

        assertTrue(
                tx1ReleasedBeforeTimeout.get(),
                "Transaction 1 should be released by the coordinator before its safety hold limit"
        );
        assertNotNull(
                lockWaitObservation,
                "Expected PostgreSQL pg_stat_activity to report Transaction 2 waiting on Transaction 1's lock"
        );
        assertEquals("active", lockWaitObservation.state());
        assertEquals("Lock", lockWaitObservation.waitEventType());
        assertTrue(
                lockWaitObservation.blockedByTx1(),
                "Transaction 2 must be blocked specifically by Transaction 1's PostgreSQL backend PID"
        );
        assertTrue(
                tx2WasStillBlockedDuringObservation,
                "Transaction 2 must not acquire the lock while Transaction 1 is still holding it"
        );
        assertTrue(
                tx2LockAcquired.get(),
                "Transaction 2 must acquire the lock after Transaction 1 commits"
        );
        assertEquals(
                UserStatus.SUSPENDED,
                tx2ObservedStatus.get(),
                "Transaction 2 must observe Transaction 1's committed SUSPENDED status after acquiring the lock"
        );

        User finalPersistedUser = newRequiresNewTransactionTemplate().execute(status ->
                userRepository.findById(userId)
                        .orElseThrow(() -> new IllegalStateException("Expected persisted test user"))
        );
        assertNotNull(finalPersistedUser);
        assertEquals(UserStatus.SUSPENDED, finalPersistedUser.getStatus());
        assertFalse(
                tx1Failure.get() != null || tx2Failure.get() != null,
                "Both transactions must complete without errors"
        );
    }

    private LockWaitObservation pollUntilBackendWaitsOnLock(
            int tx1Pid,
            int tx2Pid,
            long deadlineMillis,
            AtomicReference<Throwable> tx1Failure,
            AtomicReference<Throwable> tx2Failure) throws SQLException {
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(deadlineMillis);

        while (System.nanoTime() < deadlineNanos) {
            if (tx1Failure.get() != null || tx2Failure.get() != null) {
                return null;
            }
            LockWaitObservation observation = inspectBackendWaitState(tx1Pid, tx2Pid);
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

    private LockWaitObservation inspectBackendWaitState(int tx1Pid, int tx2Pid) throws SQLException {
        final String sql = """
                SELECT state,
                       wait_event_type,
                       wait_event,
                       ? = ANY(pg_blocking_pids(pid)) AS blocked_by_tx1
                FROM pg_stat_activity
                WHERE pid = ?
                  AND datname = current_database()
                """;

        try (Connection connection = dataSource.getConnection();
             PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setInt(1, tx1Pid);
            stmt.setInt(2, tx2Pid);

            try (ResultSet rs = stmt.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new LockWaitObservation(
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
            String state,
            String waitEventType,
            String waitEvent,
            boolean blockedByTx1) {
    }
}
