package com.opspilot.ai.security.service;

import com.opspilot.ai.security.config.LoginSecurityProperties;
import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.security.repository.LocalCredentialRepository;
import com.opspilot.ai.user.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LocalCredentialAttemptServiceTest {

    private static final Long USER_ID = 42L;
    private static final String SAMPLE_HASH =
            "$argon2id$v=19$m=19456,t=2,p=1$c2FsdDEyMzQ1Njc4OTAxMg$aGFzaDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg";

    @Mock
    private LocalCredentialRepository credentialRepository;

    private LoginSecurityProperties properties;
    private LocalCredentialAttemptService attemptService;

    @BeforeEach
    void setUp() {
        properties = new LoginSecurityProperties();
        properties.setMaxFailedAttempts(5);
        properties.setLockDurationMinutes(15L);
        attemptService = new LocalCredentialAttemptService(credentialRepository, properties);
    }

    private LocalCredential credentialWithAttempts(int existingAttempts) {
        User user = new User("Alice Johnson", "alice@example.com");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        LocalCredential credential = new LocalCredential(user, SAMPLE_HASH);
        for (int i = 0; i < existingAttempts; i++) {
            credential.recordFailedLoginAttempt();
        }
        return credential;
    }

    @Test
    void shouldIncrementFailedAttemptCounterWithoutLockingBelowThreshold() {
        LocalCredential credential = credentialWithAttempts(0);
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.of(credential));

        attemptService.recordFailedAttempt(USER_ID);

        assertEquals(1, credential.getFailedLoginAttempts());
        assertNull(credential.getLockedUntil());
        verify(credentialRepository).save(credential);
    }

    @Test
    void shouldNotLockAccountOneAttemptBelowConfiguredThreshold() {
        LocalCredential credential = credentialWithAttempts(3);
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.of(credential));

        attemptService.recordFailedAttempt(USER_ID);

        assertEquals(4, credential.getFailedLoginAttempts());
        assertNull(credential.getLockedUntil());
        verify(credentialRepository).save(credential);
    }

    @Test
    void shouldLockAccountAtConfiguredThresholdWithCalculatedLockDuration() {
        LocalCredential credential = credentialWithAttempts(4);
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.of(credential));

        Instant before = Instant.now();
        attemptService.recordFailedAttempt(USER_ID);
        Instant after = Instant.now();

        assertEquals(5, credential.getFailedLoginAttempts());
        assertNotNull(credential.getLockedUntil());
        Instant expectedMinLockUntil = before.plus(15L, ChronoUnit.MINUTES);
        Instant expectedMaxLockUntil = after.plus(15L, ChronoUnit.MINUTES);
        assertFalse(credential.getLockedUntil().isBefore(expectedMinLockUntil));
        assertFalse(credential.getLockedUntil().isAfter(expectedMaxLockUntil));
        assertTrue(credential.isLocked(after));
        verify(credentialRepository).save(credential);
    }

    @Test
    void shouldUseCustomConfiguredLoginSecurityPropertiesValues() {
        properties.setMaxFailedAttempts(3);
        properties.setLockDurationMinutes(30L);

        LocalCredential credential = credentialWithAttempts(1);
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.of(credential));

        // Attempt 2 of 3: below custom threshold
        attemptService.recordFailedAttempt(USER_ID);
        assertEquals(2, credential.getFailedLoginAttempts());
        assertNull(credential.getLockedUntil());

        // Attempt 3 of 3: hits custom threshold and locks for custom 30 minutes
        Instant before = Instant.now();
        attemptService.recordFailedAttempt(USER_ID);
        Instant after = Instant.now();

        assertEquals(3, credential.getFailedLoginAttempts());
        assertNotNull(credential.getLockedUntil());
        assertFalse(credential.getLockedUntil().isBefore(before.plus(30L, ChronoUnit.MINUTES)));
        assertFalse(credential.getLockedUntil().isAfter(after.plus(30L, ChronoUnit.MINUTES)));
    }

    @Test
    void shouldNotIncrementCounterOrSaveDuringActiveLock() {
        LocalCredential credential = credentialWithAttempts(5);
        Instant existingLockUntil = Instant.now().plus(10L, ChronoUnit.MINUTES);
        credential.lockUntil(existingLockUntil);
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.of(credential));

        attemptService.recordFailedAttempt(USER_ID);

        assertEquals(5, credential.getFailedLoginAttempts());
        assertSame(existingLockUntil, credential.getLockedUntil());
        verify(credentialRepository, never()).save(any());
    }

    @Test
    void shouldResetCounterAndClearExpiredLockAfterLockExpiry() {
        LocalCredential credential = credentialWithAttempts(5);
        Instant expiredLockUntil = Instant.now().minus(1L, ChronoUnit.MINUTES);
        credential.lockUntil(expiredLockUntil);
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.of(credential));

        attemptService.recordFailedAttempt(USER_ID);

        assertEquals(1, credential.getFailedLoginAttempts());
        assertNull(credential.getLockedUntil());
        assertFalse(credential.isLocked(Instant.now()));
        verify(credentialRepository).save(credential);
    }

    @Test
    void shouldClearExpiredLockAndIncrementCounterWhenCounterWasBelowThreshold() {
        LocalCredential credential = credentialWithAttempts(0);
        Instant expiredLockUntil = Instant.now().minus(5L, ChronoUnit.MINUTES);
        credential.lockUntil(expiredLockUntil);
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.of(credential));

        attemptService.recordFailedAttempt(USER_ID);

        assertEquals(1, credential.getFailedLoginAttempts());
        assertNull(credential.getLockedUntil());
        assertFalse(credential.isLocked(Instant.now()));
        verify(credentialRepository).save(credential);
    }

    @Test
    void shouldThrowIllegalStateExceptionWhenCredentialIsMissing() {
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.empty());

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> attemptService.recordFailedAttempt(USER_ID)
        );

        assertEquals("Credential not found", exception.getMessage());
        verify(credentialRepository, never()).save(any());
    }

    @Test
    void shouldThrowIllegalArgumentExceptionWhenUserIdIsNullWithoutCallingRepository() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> attemptService.recordFailedAttempt(null)
        );

        assertEquals("User ID cannot be null", exception.getMessage());
        verifyNoInteractions(credentialRepository);
    }
}

