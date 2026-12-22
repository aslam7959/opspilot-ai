package com.opspilot.ai.security.service;

import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.security.repository.LocalCredentialRepository;
import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LocalCredentialCreationServiceTest {

    private static final Long USER_ID = 42L;
    private static final String VALID_HASH =
            "$argon2id$v=19$m=19456,t=2,p=1$c2FsdDEyMzQ1Njc4OTAxMg$aGFzaDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg";

    @Mock
    private UserRepository userRepository;

    @Mock
    private LocalCredentialRepository credentialRepository;

    private LocalCredentialCreationService creationService;

    @BeforeEach
    void setUp() {
        creationService = new LocalCredentialCreationService(
                userRepository,
                credentialRepository
        );
    }

    private User activeUser() {
        User user = new User("Alice Johnson", "alice@example.com");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        return user;
    }

    @Test
    void shouldRejectNullUserIdWithoutRepositoryInteractions() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> creationService.persistCredential(null, VALID_HASH)
        );

        assertEquals("User ID cannot be null", exception.getMessage());
        verifyNoInteractions(userRepository, credentialRepository);
    }

    @Test
    void shouldRejectNullPasswordHashWithoutRepositoryInteractions() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> creationService.persistCredential(USER_ID, null)
        );

        assertEquals("Password hash cannot be null or blank", exception.getMessage());
        verifyNoInteractions(userRepository, credentialRepository);
    }

    @Test
    void shouldRejectBlankPasswordHashWithoutRepositoryInteractions() {
        for (String blankHash : new String[]{"", "   "}) {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> creationService.persistCredential(USER_ID, blankHash)
            );
            assertEquals("Password hash cannot be null or blank", exception.getMessage());
        }

        verifyNoInteractions(userRepository, credentialRepository);
    }

    @Test
    void shouldRejectMissingUserWithoutTouchingCredentialRepository() {
        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.empty());

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> creationService.persistCredential(USER_ID, VALID_HASH)
        );

        assertEquals("User not found", exception.getMessage());
        verify(userRepository).findByIdForUpdate(USER_ID);
        verifyNoInteractions(credentialRepository);
    }

    @Test
    void shouldRejectSuspendedUserWithoutTouchingCredentialRepository() {
        User suspendedUser = activeUser();
        suspendedUser.suspend();
        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(suspendedUser));

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> creationService.persistCredential(USER_ID, VALID_HASH)
        );

        assertEquals("Credentials cannot be created for an inactive user", exception.getMessage());
        verify(userRepository).findByIdForUpdate(USER_ID);
        verifyNoInteractions(credentialRepository);
    }

    @Test
    void shouldRejectDeactivatedUserWithoutTouchingCredentialRepository() {
        User deactivatedUser = activeUser();
        deactivatedUser.deactivate();
        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(deactivatedUser));

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> creationService.persistCredential(USER_ID, VALID_HASH)
        );

        assertEquals("Credentials cannot be created for an inactive user", exception.getMessage());
        verify(userRepository).findByIdForUpdate(USER_ID);
        verifyNoInteractions(credentialRepository);
    }

    @Test
    void shouldRejectExistingCredentialAfterLockingUser() {
        User managedUser = activeUser();
        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(managedUser));
        when(credentialRepository.existsById(USER_ID))
                .thenReturn(true);

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> creationService.persistCredential(USER_ID, VALID_HASH)
        );

        assertEquals("Credentials already exist for this user", exception.getMessage());
        InOrder inOrder = inOrder(userRepository, credentialRepository);
        inOrder.verify(userRepository).findByIdForUpdate(USER_ID);
        inOrder.verify(credentialRepository).existsById(USER_ID);
        verify(credentialRepository, never()).saveAndFlush(any());
        verify(credentialRepository, never()).save(any());
    }

    @Test
    void shouldCreateAndFlushCredentialForActiveUserUsingManagedUserEntity() {
        User managedUser = activeUser();
        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(managedUser));
        when(credentialRepository.existsById(USER_ID))
                .thenReturn(false);
        when(credentialRepository.saveAndFlush(any(LocalCredential.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        LocalCredential result = creationService.persistCredential(USER_ID, VALID_HASH);

        ArgumentCaptor<LocalCredential> captor = ArgumentCaptor.forClass(LocalCredential.class);
        verify(credentialRepository).saveAndFlush(captor.capture());

        LocalCredential persisted = captor.getValue();
        assertSame(persisted, result);
        assertSame(managedUser, persisted.getUser());
        assertEquals(USER_ID, persisted.getUserId());
        assertEquals(VALID_HASH, persisted.getPasswordHash());
        assertEquals(0, persisted.getFailedLoginAttempts());
        assertNull(persisted.getLockedUntil());
    }

    @Test
    void shouldLockUserBeforeCheckingCredentialExistenceAndFlushing() {
        User managedUser = activeUser();
        when(userRepository.findByIdForUpdate(USER_ID))
                .thenReturn(Optional.of(managedUser));
        when(credentialRepository.existsById(USER_ID))
                .thenReturn(false);
        when(credentialRepository.saveAndFlush(any(LocalCredential.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        creationService.persistCredential(USER_ID, VALID_HASH);

        InOrder inOrder = inOrder(userRepository, credentialRepository);
        inOrder.verify(userRepository).findByIdForUpdate(USER_ID);
        inOrder.verify(credentialRepository).existsById(USER_ID);
        inOrder.verify(credentialRepository).saveAndFlush(any(LocalCredential.class));
        inOrder.verifyNoMoreInteractions();
    }
}

