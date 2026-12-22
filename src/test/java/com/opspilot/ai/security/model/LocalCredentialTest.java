package com.opspilot.ai.security.model;

import com.opspilot.ai.user.model.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalCredentialTest {

    private static final String SAMPLE_HASH =
            "$argon2id$v=19$m=19456,t=2,p=1$c2FsdDEyMzQ1Njc4OTAxMg$aGFzaDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg";
    private static final String NEW_HASH =
            "$argon2id$v=19$m=19456,t=2,p=1$bmV3c2FsdDEyMzQ1Njc4OQ$bmV3aGFzaDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU";
    private static final String UPGRADED_HASH =
            "$argon2id$v=19$m=65536,t=3,p=1$dXBncmFkZWRzYWx0MTIzNA$dXBncmFkZWRoYXNoMTIzNDU2Nzg5MDEyMzQ1Njc4OTA";

    private User validUser() {
        User user = new User("Alice Johnson", "alice@example.com");
        ReflectionTestUtils.setField(user, "id", 42L);
        return user;
    }

    // =========================================================================
    // 1. Constructor validation
    // =========================================================================

    @Test
    void shouldCreateLocalCredentialWithValidDefaults() {
        User user = validUser();
        Instant before = Instant.now();

        LocalCredential credential = new LocalCredential(user, SAMPLE_HASH);

        Instant after = Instant.now();
        assertEquals(42L, credential.getUserId());
        assertSame(user, credential.getUser());
        assertEquals(SAMPLE_HASH, credential.getPasswordHash());
        assertNotNull(credential.getPasswordUpdatedAt());
        assertFalse(credential.getPasswordUpdatedAt().isBefore(before));
        assertFalse(credential.getPasswordUpdatedAt().isAfter(after));
        assertFalse(credential.isMustChangePassword());
        assertEquals(0, credential.getFailedLoginAttempts());
        assertNull(credential.getLockedUntil());
        assertNull(credential.getVersion());
        assertNull(credential.getCreatedAt());
        assertNull(credential.getUpdatedAt());
    }

    @Test
    void shouldCreateLocalCredentialWithMustChangePasswordFlagAndExplicitTimestamp() {
        User user = validUser();
        Instant explicitTime = Instant.parse("2026-01-15T10:00:00Z");

        LocalCredential credential = new LocalCredential(user, SAMPLE_HASH, true, explicitTime);

        assertTrue(credential.isMustChangePassword());
        assertEquals(explicitTime, credential.getPasswordUpdatedAt());
        assertEquals(0, credential.getFailedLoginAttempts());
        assertNull(credential.getLockedUntil());
    }

    @Test
    void shouldRejectNullUser() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new LocalCredential(null, SAMPLE_HASH)
        );

        assertEquals("User cannot be null", exception.getMessage());
    }

    @Test
    void shouldRejectNullPasswordUpdatedAtInConstructor() {
        User user = validUser();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new LocalCredential(user, SAMPLE_HASH, false, null)
        );

        assertEquals("Password updated timestamp cannot be null", exception.getMessage());
    }

    // =========================================================================
    // 2. Password hash validation
    // =========================================================================

    @Test
    void shouldRejectNullPasswordHashInConstructor() {
        User user = validUser();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new LocalCredential(user, null)
        );

        assertEquals("Password hash cannot be blank", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t\n"})
    void shouldRejectBlankPasswordHashInConstructor(String blankHash) {
        User user = validUser();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new LocalCredential(user, blankHash)
        );

        assertEquals("Password hash cannot be blank", exception.getMessage());
    }

    @Test
    void shouldAcceptPasswordHashOfExactly255Characters() {
        User user = validUser();
        String hash255 = "h".repeat(255);

        LocalCredential credential = new LocalCredential(user, hash255);

        assertEquals(hash255, credential.getPasswordHash());
        assertEquals(255, credential.getPasswordHash().length());
    }

    @Test
    void shouldRejectPasswordHashExceeding255CharactersInConstructor() {
        User user = validUser();
        String hash256 = "h".repeat(256);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new LocalCredential(user, hash256)
        );

        assertEquals("Password hash cannot exceed 255 characters", exception.getMessage());
    }

    @Test
    void shouldRejectInvalidPasswordHashInReplaceAndUpgradeAndPreserveState() {
        Instant initialTime = Instant.parse("2026-01-15T10:00:00Z");
        LocalCredential credential = new LocalCredential(validUser(), SAMPLE_HASH, true, initialTime);
        String hash256 = "h".repeat(256);

        assertThrows(IllegalArgumentException.class, () -> credential.replacePassword(null));
        assertThrows(IllegalArgumentException.class, () -> credential.replacePassword("   "));
        assertThrows(IllegalArgumentException.class, () -> credential.replacePassword(hash256));
        assertThrows(IllegalArgumentException.class, () -> credential.upgradePasswordHash(null));
        assertThrows(IllegalArgumentException.class, () -> credential.upgradePasswordHash("   "));
        assertThrows(IllegalArgumentException.class, () -> credential.upgradePasswordHash(hash256));

        assertEquals(SAMPLE_HASH, credential.getPasswordHash());
        assertEquals(initialTime, credential.getPasswordUpdatedAt());
        assertTrue(credential.isMustChangePassword());
    }

    // =========================================================================
    // 3 & 4. Failed login attempt increment & reset
    // =========================================================================

    @Test
    void shouldIncrementFailedLoginAttemptsSafely() {
        LocalCredential credential = new LocalCredential(validUser(), SAMPLE_HASH);

        credential.recordFailedLoginAttempt();
        assertEquals(1, credential.getFailedLoginAttempts());

        credential.recordFailedLoginAttempt();
        assertEquals(2, credential.getFailedLoginAttempts());
    }

    @Test
    void shouldNotOverflowFailedLoginAttemptsToNegativeValue() {
        LocalCredential credential = new LocalCredential(validUser(), SAMPLE_HASH);
        ReflectionTestUtils.setField(credential, "failedLoginAttempts", Integer.MAX_VALUE);

        credential.recordFailedLoginAttempt();

        assertEquals(Integer.MAX_VALUE, credential.getFailedLoginAttempts());
        assertTrue(credential.getFailedLoginAttempts() >= 0);
    }

    @Test
    void shouldResetFailedLoginAttemptsToZero() {
        LocalCredential credential = new LocalCredential(validUser(), SAMPLE_HASH);
        credential.recordFailedLoginAttempt();
        credential.recordFailedLoginAttempt();
        credential.recordFailedLoginAttempt();
        assertEquals(3, credential.getFailedLoginAttempts());

        credential.resetFailedLoginAttempts();

        assertEquals(0, credential.getFailedLoginAttempts());
    }

    // =========================================================================
    // 5. Locking and unlocking
    // =========================================================================

    @Test
    void shouldLockAndEvaluateLockStatusAccurately() {
        LocalCredential credential = new LocalCredential(validUser(), SAMPLE_HASH);
        Instant now = Instant.parse("2026-06-01T12:00:00Z");
        Instant lockExpiry = Instant.parse("2026-06-01T12:15:00Z");

        assertFalse(credential.isLocked(now));

        credential.lockUntil(lockExpiry);

        assertEquals(lockExpiry, credential.getLockedUntil());
        assertTrue(credential.isLocked(now));
        assertFalse(credential.isLocked(lockExpiry));
        assertFalse(credential.isLocked(lockExpiry.plusSeconds(1)));
    }

    @Test
    void shouldUnlockCredentialAndResetFailedLoginAttempts() {
        LocalCredential credential = new LocalCredential(validUser(), SAMPLE_HASH);
        Instant now = Instant.parse("2026-06-01T12:00:00Z");
        credential.recordFailedLoginAttempt();
        credential.recordFailedLoginAttempt();
        credential.lockUntil(now.plusSeconds(900));

        credential.unlock();

        assertNull(credential.getLockedUntil());
        assertEquals(0, credential.getFailedLoginAttempts());
        assertFalse(credential.isLocked(now));
    }

    @Test
    void shouldRejectNullTimestampsInLockUntilAndIsLocked() {
        LocalCredential credential = new LocalCredential(validUser(), SAMPLE_HASH);

        IllegalArgumentException lockEx = assertThrows(
                IllegalArgumentException.class,
                () -> credential.lockUntil(null)
        );
        assertEquals("Lock expiration timestamp cannot be null", lockEx.getMessage());

        IllegalArgumentException checkEx = assertThrows(
                IllegalArgumentException.class,
                () -> credential.isLocked(null)
        );
        assertEquals("Current timestamp cannot be null", checkEx.getMessage());
    }

    // =========================================================================
    // 6. Password replacement updates passwordUpdatedAt
    // =========================================================================

    @Test
    void shouldUpdatePasswordHashAndPasswordUpdatedAtAndClearLockoutOnReplacePassword() {
        Instant initialTime = Instant.parse("2026-01-15T10:00:00Z");
        Instant changeTime = Instant.parse("2026-06-01T14:30:00Z");
        LocalCredential credential = new LocalCredential(validUser(), SAMPLE_HASH, true, initialTime);
        credential.recordFailedLoginAttempt();
        credential.recordFailedLoginAttempt();
        credential.lockUntil(changeTime.plusSeconds(600));

        credential.replacePassword(NEW_HASH, changeTime);

        assertEquals(NEW_HASH, credential.getPasswordHash());
        assertEquals(changeTime, credential.getPasswordUpdatedAt());
        assertFalse(credential.isMustChangePassword());
        assertEquals(0, credential.getFailedLoginAttempts());
        assertNull(credential.getLockedUntil());
    }

    @Test
    void shouldRejectNullChangedAtInReplacePassword() {
        Instant initialTime = Instant.parse("2026-01-15T10:00:00Z");
        LocalCredential credential = new LocalCredential(validUser(), SAMPLE_HASH, false, initialTime);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> credential.replacePassword(NEW_HASH, false, null)
        );

        assertEquals("Password updated timestamp cannot be null", exception.getMessage());
        assertEquals(SAMPLE_HASH, credential.getPasswordHash());
        assertEquals(initialTime, credential.getPasswordUpdatedAt());
    }

    // =========================================================================
    // 7 & 8. Transparent password-hash upgrade preserves metadata
    // =========================================================================

    @Test
    void shouldPreservePasswordUpdatedAtDuringTransparentRehash() {
        Instant originalUpdatedAt = Instant.parse("2025-11-01T08:00:00Z");
        LocalCredential credential = new LocalCredential(validUser(), SAMPLE_HASH, false, originalUpdatedAt);

        credential.upgradePasswordHash(UPGRADED_HASH);

        assertEquals(UPGRADED_HASH, credential.getPasswordHash());
        assertSame(originalUpdatedAt, credential.getPasswordUpdatedAt());
        assertEquals(originalUpdatedAt, credential.getPasswordUpdatedAt());
    }

    @Test
    void shouldPreserveMustChangePasswordFlagDuringTransparentRehash() {
        Instant originalUpdatedAt = Instant.parse("2025-11-01T08:00:00Z");

        LocalCredential mustChangeCredential =
                new LocalCredential(validUser(), SAMPLE_HASH, true, originalUpdatedAt);
        mustChangeCredential.upgradePasswordHash(UPGRADED_HASH);
        assertEquals(UPGRADED_HASH, mustChangeCredential.getPasswordHash());
        assertTrue(mustChangeCredential.isMustChangePassword());
        assertSame(originalUpdatedAt, mustChangeCredential.getPasswordUpdatedAt());

        LocalCredential regularCredential =
                new LocalCredential(validUser(), SAMPLE_HASH, false, originalUpdatedAt);
        regularCredential.upgradePasswordHash(UPGRADED_HASH);
        assertEquals(UPGRADED_HASH, regularCredential.getPasswordHash());
        assertFalse(regularCredential.isMustChangePassword());
        assertSame(originalUpdatedAt, regularCredential.getPasswordUpdatedAt());
    }

    // =========================================================================
    // 9. Sensitive hash is not exposed by toString()
    // =========================================================================

    @Test
    void shouldNotExposePasswordHashInToString() {
        LocalCredential credential = new LocalCredential(validUser(), SAMPLE_HASH);

        String rendered = credential.toString();

        assertNotNull(rendered);
        assertTrue(rendered.startsWith("LocalCredential{"));
        assertTrue(rendered.contains("userId=42"));
        assertFalse(rendered.contains(SAMPLE_HASH));
        assertFalse(rendered.contains("argon2id"));
        assertFalse(rendered.contains("passwordHash"));
    }
}

