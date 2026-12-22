package com.opspilot.ai.security.service;

import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.user.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LocalCredentialServiceTest {

    private static final Long USER_ID = 42L;
    private static final String VALID_PASSWORD = "CorrectHorseBatteryStaple123!";
    private static final String HASHED_PASSWORD =
            "$argon2id$v=19$m=19456,t=2,p=1$c2FsdDEyMzQ1Njc4OTAxMg$aGFzaDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg";

    @Mock
    private PasswordHashingService passwordHashingService;

    @Mock
    private LocalCredentialCreationService credentialCreationService;

    private LocalCredentialService localCredentialService;

    @BeforeEach
    void setUp() {
        localCredentialService = new LocalCredentialService(
                passwordHashingService,
                credentialCreationService
        );
    }

    private LocalCredential sampleCredential() {
        User user = new User("Alice Johnson", "alice@example.com");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return new LocalCredential(user, HASHED_PASSWORD);
    }

    @Test
    void shouldRejectNullUserIdWithoutHashingOrPersisting() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> localCredentialService.createCredential(null, VALID_PASSWORD)
        );

        assertEquals("User ID cannot be null", exception.getMessage());
        verifyNoInteractions(passwordHashingService, credentialCreationService);
    }

    @Test
    void shouldRejectNullPasswordWithoutHashingOrPersisting() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> localCredentialService.createCredential(USER_ID, null)
        );

        assertEquals("Password cannot be null or blank", exception.getMessage());
        verifyNoInteractions(passwordHashingService, credentialCreationService);
    }

    @Test
    void shouldRejectBlankPasswordWithoutHashingOrPersisting() {
        for (String blankPassword : new String[]{"", "   ", " ".repeat(12)}) {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> localCredentialService.createCredential(USER_ID, blankPassword)
            );
            assertEquals("Password cannot be null or blank", exception.getMessage());
        }

        verifyNoInteractions(passwordHashingService, credentialCreationService);
    }

    @Test
    void shouldRejectPasswordShorterThan12CharactersWithoutHashingOrPersisting() {
        String shortPassword = "a".repeat(11);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> localCredentialService.createCredential(USER_ID, shortPassword)
        );

        assertEquals("Password must contain at least 12 characters", exception.getMessage());
        verifyNoInteractions(passwordHashingService, credentialCreationService);
    }

    @Test
    void shouldRejectPasswordLongerThan128CharactersWithoutHashingOrPersisting() {
        String oversizedPassword = "a".repeat(129);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> localCredentialService.createCredential(USER_ID, oversizedPassword)
        );

        assertEquals("Password cannot exceed 128 characters", exception.getMessage());
        verifyNoInteractions(passwordHashingService, credentialCreationService);
    }

    @Test
    void shouldAcceptPasswordWithExactly12Characters() {
        String minLengthPassword = "a".repeat(12);
        LocalCredential expected = sampleCredential();
        when(passwordHashingService.hash(minLengthPassword)).thenReturn(HASHED_PASSWORD);
        when(credentialCreationService.persistCredential(USER_ID, HASHED_PASSWORD))
                .thenReturn(expected);

        LocalCredential result = localCredentialService.createCredential(USER_ID, minLengthPassword);

        assertSame(expected, result);
        verify(passwordHashingService).hash(minLengthPassword);
        verify(credentialCreationService).persistCredential(USER_ID, HASHED_PASSWORD);
    }

    @Test
    void shouldAcceptPasswordWithExactly128Characters() {
        String maxLengthPassword = "a".repeat(128);
        LocalCredential expected = sampleCredential();
        when(passwordHashingService.hash(maxLengthPassword)).thenReturn(HASHED_PASSWORD);
        when(credentialCreationService.persistCredential(USER_ID, HASHED_PASSWORD))
                .thenReturn(expected);

        LocalCredential result = localCredentialService.createCredential(USER_ID, maxLengthPassword);

        assertSame(expected, result);
        verify(passwordHashingService).hash(maxLengthPassword);
        verify(credentialCreationService).persistCredential(USER_ID, HASHED_PASSWORD);
    }

    @Test
    void shouldPreservePasswordWhitespaceWithoutTrimming() {
        String passwordWithSpaces = "  Pass Word 12  ";
        LocalCredential expected = sampleCredential();
        when(passwordHashingService.hash(passwordWithSpaces)).thenReturn(HASHED_PASSWORD);
        when(credentialCreationService.persistCredential(USER_ID, HASHED_PASSWORD))
                .thenReturn(expected);

        LocalCredential result =
                localCredentialService.createCredential(USER_ID, passwordWithSpaces);

        assertSame(expected, result);
        verify(passwordHashingService).hash(passwordWithSpaces);
        verify(credentialCreationService).persistCredential(USER_ID, HASHED_PASSWORD);
    }

    @Test
    void shouldHashPasswordBeforeDelegatingToPersistenceService() {
        LocalCredential expected = sampleCredential();
        when(passwordHashingService.hash(VALID_PASSWORD)).thenReturn(HASHED_PASSWORD);
        when(credentialCreationService.persistCredential(USER_ID, HASHED_PASSWORD))
                .thenReturn(expected);

        LocalCredential result = localCredentialService.createCredential(USER_ID, VALID_PASSWORD);

        assertSame(expected, result);
        InOrder inOrder = inOrder(passwordHashingService, credentialCreationService);
        inOrder.verify(passwordHashingService).hash(VALID_PASSWORD);
        inOrder.verify(credentialCreationService).persistCredential(USER_ID, HASHED_PASSWORD);
        inOrder.verifyNoMoreInteractions();
    }
}

