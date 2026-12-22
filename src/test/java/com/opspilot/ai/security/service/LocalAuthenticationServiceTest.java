package com.opspilot.ai.security.service;

import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.security.repository.LocalCredentialRepository;
import com.opspilot.ai.user.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LocalAuthenticationServiceTest {

    private static final Long USER_ID = 42L;
    private static final String NORMALIZED_EMAIL = "alice@example.com";
    private static final String RAW_PASSWORD = "CorrectHorseBatteryStaple123!";
    private static final String WRONG_PASSWORD = "WrongPassword123!";
    private static final String AUTH_FAILED_MESSAGE = "Authentication failed";
    private static final String DUMMY_PASSWORD_INPUT =
            "OpsPilot-Dummy-Password-Not-For-Authentication";
    private static final String DUMMY_HASH =
            "$argon2id$v=19$m=19456,t=2,p=1$ZHVtbXlzYWx0MTIzNDU2$ZHVtbXloYXNoMTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM0NTY";
    private static final String STORED_HASH =
            "$argon2id$v=19$m=19456,t=2,p=1$c2FsdDEyMzQ1Njc4OTAxMg$aGFzaDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg";
    private static final String UPGRADED_HASH =
            "$argon2id$v=19$m=65536,t=3,p=1$dXBncmFkZWRzYWx0MTIzNA$dXBncmFkZWRoYXNoMTIzNDU2Nzg5MDEyMzQ1Njc4OTA";

    @Mock
    private LocalCredentialRepository credentialRepository;

    @Mock
    private PasswordHashingService passwordHashingService;

    @Mock
    private LocalCredentialAttemptService attemptService;

    @Mock
    private Argon2PasswordEncoder argon2PasswordEncoder;

    @Mock
    private LocalCredentialSuccessService successService;

    private LocalAuthenticationService authenticationService;

    @BeforeEach
    void setUp() {
        when(argon2PasswordEncoder.encode(DUMMY_PASSWORD_INPUT))
                .thenReturn(DUMMY_HASH);

        authenticationService = new LocalAuthenticationService(
                credentialRepository,
                passwordHashingService,
                attemptService,
                argon2PasswordEncoder,
                successService
        );
    }

    private User activeUser() {
        User user = new User("Alice Johnson", NORMALIZED_EMAIL);
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return user;
    }

    private LocalCredential credentialFor(User user) {
        return new LocalCredential(user, STORED_HASH);
    }

    // Group A — Input Validation & Email Normalization

    @Test
    void shouldRejectNullOrBlankEmailWithoutCallingDependencies() {
        for (String invalidEmail : new String[]{null, "", "   "}) {
            BadCredentialsException exception = assertThrows(
                    BadCredentialsException.class,
                    () -> authenticationService.authenticate(invalidEmail, RAW_PASSWORD)
            );
            assertEquals(AUTH_FAILED_MESSAGE, exception.getMessage());
        }

        verifyNoInteractions(
                credentialRepository,
                passwordHashingService,
                attemptService,
                successService
        );
        verify(argon2PasswordEncoder, never()).matches(any(), any());
    }

    @Test
    void shouldRejectNullOrEmptyPasswordWithoutCallingDependencies() {
        for (String invalidPassword : new String[]{null, ""}) {
            BadCredentialsException exception = assertThrows(
                    BadCredentialsException.class,
                    () -> authenticationService.authenticate(NORMALIZED_EMAIL, invalidPassword)
            );
            assertEquals(AUTH_FAILED_MESSAGE, exception.getMessage());
        }

        verifyNoInteractions(
                credentialRepository,
                passwordHashingService,
                attemptService,
                successService
        );
        verify(argon2PasswordEncoder, never()).matches(any(), any());
    }

    @Test
    void shouldRejectStructurallyInvalidEmailWithoutCallingDependencies() {
        for (String malformedEmail : new String[]{"not-an-email", "a@@b.com", "alice @example.com"}) {
            BadCredentialsException exception = assertThrows(
                    BadCredentialsException.class,
                    () -> authenticationService.authenticate(malformedEmail, RAW_PASSWORD)
            );
            assertEquals(AUTH_FAILED_MESSAGE, exception.getMessage());
        }

        verifyNoInteractions(
                credentialRepository,
                passwordHashingService,
                attemptService,
                successService
        );
        verify(argon2PasswordEncoder, never()).matches(any(), any());
    }

    @Test
    void shouldNormalizeMixedCaseAndWhitespaceEmailBeforeLookup() {
        LocalCredential credential = credentialFor(activeUser());
        when(credentialRepository.findWithUserByUser_Email(NORMALIZED_EMAIL))
                .thenReturn(Optional.of(credential));
        when(passwordHashingService.matches(RAW_PASSWORD, STORED_HASH))
                .thenReturn(true);
        when(passwordHashingService.needsRehash(STORED_HASH))
                .thenReturn(false);
        when(successService.completeSuccessfulAuthentication(USER_ID, STORED_HASH, null))
                .thenReturn(true);

        assertDoesNotThrow(
                () -> authenticationService.authenticate("  Alice@Example.COM  ", RAW_PASSWORD)
        );

        verify(credentialRepository).findWithUserByUser_Email(NORMALIZED_EMAIL);
        verify(successService).completeSuccessfulAuthentication(USER_ID, STORED_HASH, null);
        verifyNoInteractions(attemptService);
        verify(argon2PasswordEncoder, never()).matches(any(), any());
    }

    // Group B — Unknown Email / SSO-Only Account

    @Test
    void shouldPerformDummyVerificationAndFailWhenCredentialIsNotFound() {
        when(credentialRepository.findWithUserByUser_Email(NORMALIZED_EMAIL))
                .thenReturn(Optional.empty());

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticationService.authenticate(NORMALIZED_EMAIL, RAW_PASSWORD)
        );

        assertEquals(AUTH_FAILED_MESSAGE, exception.getMessage());
        verify(argon2PasswordEncoder).matches(RAW_PASSWORD, DUMMY_HASH);
        verifyNoInteractions(passwordHashingService, attemptService, successService);
    }

    // Group C — User Status & Account Lockout Guards

    @Test
    void shouldFailWithoutVerifyingPasswordWhenUserIsSuspended() {
        User suspendedUser = activeUser();
        suspendedUser.suspend();
        LocalCredential credential = credentialFor(suspendedUser);
        when(credentialRepository.findWithUserByUser_Email(NORMALIZED_EMAIL))
                .thenReturn(Optional.of(credential));

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticationService.authenticate(NORMALIZED_EMAIL, RAW_PASSWORD)
        );

        assertEquals(AUTH_FAILED_MESSAGE, exception.getMessage());
        verify(argon2PasswordEncoder).matches(RAW_PASSWORD, DUMMY_HASH);
        verifyNoInteractions(passwordHashingService, attemptService, successService);
    }

    @Test
    void shouldFailWithoutVerifyingPasswordWhenUserIsDeactivated() {
        User deactivatedUser = activeUser();
        deactivatedUser.deactivate();
        LocalCredential credential = credentialFor(deactivatedUser);
        when(credentialRepository.findWithUserByUser_Email(NORMALIZED_EMAIL))
                .thenReturn(Optional.of(credential));

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticationService.authenticate(NORMALIZED_EMAIL, RAW_PASSWORD)
        );

        assertEquals(AUTH_FAILED_MESSAGE, exception.getMessage());
        verify(argon2PasswordEncoder).matches(RAW_PASSWORD, DUMMY_HASH);
        verifyNoInteractions(passwordHashingService, attemptService, successService);
    }

    @Test
    void shouldFailWithoutVerifyingPasswordWhenAccountIsActivelyLocked() {
        LocalCredential credential = credentialFor(activeUser());
        credential.lockUntil(Instant.now().plus(10L, ChronoUnit.MINUTES));
        when(credentialRepository.findWithUserByUser_Email(NORMALIZED_EMAIL))
                .thenReturn(Optional.of(credential));

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticationService.authenticate(NORMALIZED_EMAIL, RAW_PASSWORD)
        );

        assertEquals(AUTH_FAILED_MESSAGE, exception.getMessage());
        verify(argon2PasswordEncoder).matches(RAW_PASSWORD, DUMMY_HASH);
        verifyNoInteractions(passwordHashingService, attemptService, successService);
    }

    @Test
    void shouldProceedToPasswordVerificationWhenPreviousLockHasExpired() {
        LocalCredential credential = credentialFor(activeUser());
        credential.lockUntil(Instant.now().minus(1L, ChronoUnit.MINUTES));
        when(credentialRepository.findWithUserByUser_Email(NORMALIZED_EMAIL))
                .thenReturn(Optional.of(credential));
        when(passwordHashingService.matches(RAW_PASSWORD, STORED_HASH))
                .thenReturn(true);
        when(passwordHashingService.needsRehash(STORED_HASH))
                .thenReturn(false);
        when(successService.completeSuccessfulAuthentication(USER_ID, STORED_HASH, null))
                .thenReturn(true);

        assertDoesNotThrow(
                () -> authenticationService.authenticate(NORMALIZED_EMAIL, RAW_PASSWORD)
        );

        verify(passwordHashingService).matches(RAW_PASSWORD, STORED_HASH);
        verify(passwordHashingService).needsRehash(STORED_HASH);
        verify(passwordHashingService, never()).hash(any());
        verify(successService).completeSuccessfulAuthentication(USER_ID, STORED_HASH, null);
        verifyNoInteractions(attemptService);
        verify(argon2PasswordEncoder, never()).matches(any(), any());
    }

    // Group D — Incorrect Password

    @Test
    void shouldRecordFailedAttemptAndFailWhenPasswordDoesNotMatch() {
        LocalCredential credential = credentialFor(activeUser());
        when(credentialRepository.findWithUserByUser_Email(NORMALIZED_EMAIL))
                .thenReturn(Optional.of(credential));
        when(passwordHashingService.matches(WRONG_PASSWORD, STORED_HASH))
                .thenReturn(false);

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticationService.authenticate(NORMALIZED_EMAIL, WRONG_PASSWORD)
        );

        assertEquals(AUTH_FAILED_MESSAGE, exception.getMessage());
        verify(attemptService).recordFailedAttempt(USER_ID);
        verify(passwordHashingService, never()).needsRehash(any());
        verify(passwordHashingService, never()).hash(any());
        verifyNoInteractions(successService);
        verify(argon2PasswordEncoder, never()).matches(any(), any());
    }

    // Group E — Successful Authentication & Hash Upgrade

    @Test
    void shouldAuthenticateSuccessfullyWithoutHashUpgradeWhenRehashIsNotNeeded() {
        LocalCredential credential = credentialFor(activeUser());
        when(credentialRepository.findWithUserByUser_Email(NORMALIZED_EMAIL))
                .thenReturn(Optional.of(credential));
        when(passwordHashingService.matches(RAW_PASSWORD, STORED_HASH))
                .thenReturn(true);
        when(passwordHashingService.needsRehash(STORED_HASH))
                .thenReturn(false);
        when(successService.completeSuccessfulAuthentication(USER_ID, STORED_HASH, null))
                .thenReturn(true);

        assertDoesNotThrow(
                () -> authenticationService.authenticate(NORMALIZED_EMAIL, RAW_PASSWORD)
        );

        verify(passwordHashingService).matches(RAW_PASSWORD, STORED_HASH);
        verify(passwordHashingService).needsRehash(STORED_HASH);
        verify(passwordHashingService, never()).hash(any());
        verify(successService).completeSuccessfulAuthentication(USER_ID, STORED_HASH, null);
        verifyNoInteractions(attemptService);
        verify(argon2PasswordEncoder, never()).matches(any(), any());
    }

    @Test
    void shouldRehashPasswordAndCompleteAuthenticationWhenUpgradeIsNeeded() {
        LocalCredential credential = credentialFor(activeUser());
        when(credentialRepository.findWithUserByUser_Email(NORMALIZED_EMAIL))
                .thenReturn(Optional.of(credential));
        when(passwordHashingService.matches(RAW_PASSWORD, STORED_HASH))
                .thenReturn(true);
        when(passwordHashingService.needsRehash(STORED_HASH))
                .thenReturn(true);
        when(passwordHashingService.hash(RAW_PASSWORD))
                .thenReturn(UPGRADED_HASH);
        when(successService.completeSuccessfulAuthentication(USER_ID, STORED_HASH, UPGRADED_HASH))
                .thenReturn(true);

        assertDoesNotThrow(
                () -> authenticationService.authenticate(NORMALIZED_EMAIL, RAW_PASSWORD)
        );

        verify(passwordHashingService).matches(RAW_PASSWORD, STORED_HASH);
        verify(passwordHashingService).needsRehash(STORED_HASH);
        verify(passwordHashingService).hash(RAW_PASSWORD);
        verify(successService).completeSuccessfulAuthentication(USER_ID, STORED_HASH, UPGRADED_HASH);
        verifyNoInteractions(attemptService);
        verify(argon2PasswordEncoder, never()).matches(any(), any());
    }

    // Group F — Concurrent Credential / State Changes

    @Test
    void shouldFailWhenSuccessServiceRejectsDueToConcurrentChange() {
        LocalCredential credential = credentialFor(activeUser());
        when(credentialRepository.findWithUserByUser_Email(NORMALIZED_EMAIL))
                .thenReturn(Optional.of(credential));
        when(passwordHashingService.matches(RAW_PASSWORD, STORED_HASH))
                .thenReturn(true);
        when(passwordHashingService.needsRehash(STORED_HASH))
                .thenReturn(false);
        when(successService.completeSuccessfulAuthentication(USER_ID, STORED_HASH, null))
                .thenReturn(false);

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticationService.authenticate(NORMALIZED_EMAIL, RAW_PASSWORD)
        );

        assertEquals(AUTH_FAILED_MESSAGE, exception.getMessage());
        verify(passwordHashingService, never()).hash(any());
        verify(successService).completeSuccessfulAuthentication(USER_ID, STORED_HASH, null);
        verifyNoInteractions(attemptService);
        verify(argon2PasswordEncoder, never()).matches(any(), any());
    }

    @Test
    void shouldFailWhenSuccessServiceRejectsConcurrentChangeDuringHashUpgrade() {
        LocalCredential credential = credentialFor(activeUser());
        when(credentialRepository.findWithUserByUser_Email(NORMALIZED_EMAIL))
                .thenReturn(Optional.of(credential));
        when(passwordHashingService.matches(RAW_PASSWORD, STORED_HASH))
                .thenReturn(true);
        when(passwordHashingService.needsRehash(STORED_HASH))
                .thenReturn(true);
        when(passwordHashingService.hash(RAW_PASSWORD))
                .thenReturn(UPGRADED_HASH);
        when(successService.completeSuccessfulAuthentication(USER_ID, STORED_HASH, UPGRADED_HASH))
                .thenReturn(false);

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticationService.authenticate(NORMALIZED_EMAIL, RAW_PASSWORD)
        );

        assertEquals(AUTH_FAILED_MESSAGE, exception.getMessage());
        verify(passwordHashingService).hash(RAW_PASSWORD);
        verify(successService).completeSuccessfulAuthentication(USER_ID, STORED_HASH, UPGRADED_HASH);
        verifyNoInteractions(attemptService);
        verify(argon2PasswordEncoder, never()).matches(any(), any());
    }
}

