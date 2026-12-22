package com.opspilot.ai.security.service;

import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.security.repository.LocalCredentialRepository;
import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LocalCredentialSuccessServiceTest {

    private static final Long USER_ID = 42L;
    private static final String STORED_HASH =
            "$argon2id$v=19$m=19456,t=2,p=1$c2FsdDEyMzQ1Njc4OTAxMg$aGFzaDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg";
    private static final String DIFFERENT_HASH =
            "$argon2id$v=19$m=19456,t=2,p=1$b3RoZXJzYWx0MTIzNDU2$b3RoZXJoYXNoMTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM";
    private static final String UPGRADED_HASH =
            "$argon2id$v=19$m=65536,t=3,p=1$dXBncmFkZWRzYWx0MTIzNA$dXBncmFkZWRoYXNoMTIzNDU2Nzg5MDEyMzQ1Njc4OTA";

    @Mock
    private LocalCredentialRepository credentialRepository;

    @Mock
    private UserRepository userRepository;

    private LocalCredentialSuccessService successService;

    @BeforeEach
    void setUp() {
        successService = new LocalCredentialSuccessService(
                credentialRepository,
                userRepository
        );
    }

    private User activeUser() {
        User user = new User("Alice Johnson", "alice@example.com");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return user;
    }

    private LocalCredential credentialFor(User user) {
        return new LocalCredential(user, STORED_HASH);
    }

    @Test
    void shouldRejectNullUserIdWithoutRepositoryInteractions() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> successService.completeSuccessfulAuthentication(null, STORED_HASH, null)
        );

        assertEquals("User ID cannot be null", exception.getMessage());
        verifyNoInteractions(userRepository, credentialRepository);
    }

    @Test
    void shouldReturnFalseWithoutLockingCredentialWhenUserDoesNotExist() {
        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.empty());

        boolean result = successService.completeSuccessfulAuthentication(
                USER_ID,
                STORED_HASH,
                null
        );

        assertFalse(result);
        verify(userRepository).findByIdForUpdate(USER_ID);
        verifyNoInteractions(credentialRepository);
    }

    @Test
    void shouldReturnFalseWithoutLockingCredentialWhenUserIsSuspended() {
        User suspendedUser = activeUser();
        suspendedUser.suspend();
        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(suspendedUser));

        boolean result = successService.completeSuccessfulAuthentication(
                USER_ID,
                STORED_HASH,
                null
        );

        assertFalse(result);
        verify(userRepository).findByIdForUpdate(USER_ID);
        verifyNoInteractions(credentialRepository);
    }

    @Test
    void shouldReturnFalseWithoutLockingCredentialWhenUserIsDeactivated() {
        User deactivatedUser = activeUser();
        deactivatedUser.deactivate();
        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(deactivatedUser));

        boolean result = successService.completeSuccessfulAuthentication(
                USER_ID,
                STORED_HASH,
                null
        );

        assertFalse(result);
        verify(userRepository).findByIdForUpdate(USER_ID);
        verifyNoInteractions(credentialRepository);
    }

    @Test
    void shouldReturnFalseWhenCredentialDoesNotExist() {
        User user = activeUser();
        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.empty());

        boolean result = successService.completeSuccessfulAuthentication(
                USER_ID,
                STORED_HASH,
                null
        );

        assertFalse(result);
        InOrder inOrder = inOrder(userRepository, credentialRepository);
        inOrder.verify(userRepository).findByIdForUpdate(USER_ID);
        inOrder.verify(credentialRepository).findByUserIdForUpdate(USER_ID);
        verify(credentialRepository, never()).save(any());
    }

    @Test
    void shouldReturnFalseWhenExpectedPasswordHashDoesNotMatch() {
        User user = activeUser();
        LocalCredential credential = credentialFor(user);
        credential.recordFailedLoginAttempt();
        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.of(credential));

        boolean result = successService.completeSuccessfulAuthentication(
                USER_ID,
                DIFFERENT_HASH,
                UPGRADED_HASH
        );

        assertFalse(result);
        assertEquals(STORED_HASH, credential.getPasswordHash());
        assertEquals(1, credential.getFailedLoginAttempts());
        verify(credentialRepository, never()).save(any());
    }

    @Test
    void shouldReturnFalseWhenCredentialIsActivelyLocked() {
        User user = activeUser();
        LocalCredential credential = credentialFor(user);
        for (int i = 0; i < 5; i++) {
            credential.recordFailedLoginAttempt();
        }
        Instant activeLockUntil = Instant.now().plus(10L, ChronoUnit.MINUTES);
        credential.lockUntil(activeLockUntil);

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.of(credential));

        boolean result = successService.completeSuccessfulAuthentication(
                USER_ID,
                STORED_HASH,
                UPGRADED_HASH
        );

        assertFalse(result);
        assertEquals(5, credential.getFailedLoginAttempts());
        assertSame(activeLockUntil, credential.getLockedUntil());
        assertEquals(STORED_HASH, credential.getPasswordHash());
        verify(credentialRepository, never()).save(any());
    }

    @Test
    void shouldSuccessfullyAuthenticateActiveUserWithValidCredential() {
        User user = activeUser();
        LocalCredential credential = credentialFor(user);
        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.of(credential));

        boolean result = successService.completeSuccessfulAuthentication(
                USER_ID,
                STORED_HASH,
                null
        );

        assertTrue(result);
        assertEquals(0, credential.getFailedLoginAttempts());
        assertNull(credential.getLockedUntil());
        assertEquals(STORED_HASH, credential.getPasswordHash());
        verify(credentialRepository).save(credential);
    }

    @Test
    void shouldResetFailedAttemptsAndClearExpiredLockOnSuccess() {
        User user = activeUser();
        LocalCredential credential = credentialFor(user);
        for (int i = 0; i < 4; i++) {
            credential.recordFailedLoginAttempt();
        }
        credential.lockUntil(Instant.now().minus(1L, ChronoUnit.MINUTES));

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.of(credential));

        boolean result = successService.completeSuccessfulAuthentication(
                USER_ID,
                STORED_HASH,
                null
        );

        assertTrue(result);
        assertEquals(0, credential.getFailedLoginAttempts());
        assertNull(credential.getLockedUntil());
        assertFalse(credential.isLocked(Instant.now()));
        verify(credentialRepository).save(credential);
    }

    @Test
    void shouldUpgradePasswordHashWhenUpgradedPasswordHashIsProvided() {
        User user = activeUser();
        LocalCredential credential = credentialFor(user);
        credential.recordFailedLoginAttempt();

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.of(credential));

        boolean result = successService.completeSuccessfulAuthentication(
                USER_ID,
                STORED_HASH,
                UPGRADED_HASH
        );

        assertTrue(result);
        assertEquals(UPGRADED_HASH, credential.getPasswordHash());
        assertEquals(0, credential.getFailedLoginAttempts());
        assertNull(credential.getLockedUntil());
        verify(credentialRepository).save(credential);
    }

    @Test
    void shouldNotUpgradePasswordHashWhenUpgradedPasswordHashIsNull() {
        User user = activeUser();
        LocalCredential credential = credentialFor(user);

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.of(credential));

        boolean result = successService.completeSuccessfulAuthentication(
                USER_ID,
                STORED_HASH,
                null
        );

        assertTrue(result);
        assertEquals(STORED_HASH, credential.getPasswordHash());
        verify(credentialRepository).save(credential);
    }

    @Test
    void shouldAcquireLocksInStrictParentFirstOrderUserBeforeCredential() {
        User user = activeUser();
        LocalCredential credential = credentialFor(user);

        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(user));
        when(credentialRepository.findByUserIdForUpdate(USER_ID))
                .thenReturn(Optional.of(credential));

        boolean result = successService.completeSuccessfulAuthentication(
                USER_ID,
                STORED_HASH,
                null
        );

        assertTrue(result);
        InOrder inOrder = inOrder(userRepository, credentialRepository);
        inOrder.verify(userRepository).findByIdForUpdate(USER_ID);
        inOrder.verify(credentialRepository).findByUserIdForUpdate(USER_ID);
        inOrder.verify(credentialRepository).save(credential);
        inOrder.verifyNoMoreInteractions();
    }
}

