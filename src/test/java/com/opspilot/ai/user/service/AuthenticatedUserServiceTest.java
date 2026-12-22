package com.opspilot.ai.user.service;

import com.opspilot.ai.user.model.IdentityProvider;
import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.model.UserIdentity;
import com.opspilot.ai.user.model.UserStatus;
import com.opspilot.ai.user.repository.UserIdentityRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthenticatedUserServiceTest {

    @Mock
    private UserIdentityRepository userIdentityRepository;

    @InjectMocks
    private AuthenticatedUserService authenticatedUserService;

    private User activeUser(Long id, String displayName, String email) {
        User user = new User(displayName, email);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    // =========================================================================
    // A. Successful identity resolution
    // =========================================================================

    @Test
    void shouldResolveRegisteredActiveUserWithExactProviderIssuerAndSubject() {
        User expectedUser = activeUser(10L, "Alice Johnson", "alice@example.com");
        UserIdentity identity = new UserIdentity(
                expectedUser,
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "oidc-sub-1001"
        );

        when(userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "oidc-sub-1001"
        )).thenReturn(Optional.of(identity));

        User resolved = authenticatedUserService.resolveUser(
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "oidc-sub-1001"
        );

        assertSame(expectedUser, resolved);
        assertEquals(10L, resolved.getId());
        assertEquals("Alice Johnson", resolved.getDisplayName());
        assertEquals("alice@example.com", resolved.getEmail());
        assertEquals(UserStatus.ACTIVE, resolved.getStatus());

        verify(userIdentityRepository).findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "oidc-sub-1001"
        );
        verifyNoMoreInteractions(userIdentityRepository);
    }

    @Test
    void shouldTrimIssuerAndSubjectWhilePreservingExactCaseDuringResolution() {
        User expectedUser = activeUser(11L, "Alice Johnson", "alice@example.com");
        UserIdentity identity = new UserIdentity(
                expectedUser,
                IdentityProvider.SAML,
                "https://IdP.Example.COM/saml",
                "NameID-MixedCase-42"
        );

        when(userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.SAML,
                "https://IdP.Example.COM/saml",
                "NameID-MixedCase-42"
        )).thenReturn(Optional.of(identity));

        User resolved = authenticatedUserService.resolveUser(
                IdentityProvider.SAML,
                "  https://IdP.Example.COM/saml  ",
                "  NameID-MixedCase-42  "
        );

        assertSame(expectedUser, resolved);
        verify(userIdentityRepository).findByProviderAndIssuerAndSubject(
                IdentityProvider.SAML,
                "https://IdP.Example.COM/saml",
                "NameID-MixedCase-42"
        );
        verifyNoMoreInteractions(userIdentityRepository);
    }

    // =========================================================================
    // B. Unknown identity & mismatched tuple components
    // =========================================================================

    @Test
    void shouldRejectUnknownIdentity() {
        when(userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://unknown-idp.example.com",
                "unknown-sub-999"
        )).thenReturn(Optional.empty());

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticatedUserService.resolveUser(
                        IdentityProvider.OIDC,
                        "https://unknown-idp.example.com",
                        "unknown-sub-999"
                )
        );

        assertEquals("Authentication identity is not registered", exception.getMessage());
        verify(userIdentityRepository).findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://unknown-idp.example.com",
                "unknown-sub-999"
        );
        verifyNoMoreInteractions(userIdentityRepository);
    }

    @Test
    void shouldRejectMismatchedProvider() {
        when(userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.SAML,
                "https://login.example.com/oidc",
                "oidc-sub-1001"
        )).thenReturn(Optional.empty());

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticatedUserService.resolveUser(
                        IdentityProvider.SAML,
                        "https://login.example.com/oidc",
                        "oidc-sub-1001"
                )
        );

        assertEquals("Authentication identity is not registered", exception.getMessage());
        verify(userIdentityRepository).findByProviderAndIssuerAndSubject(
                IdentityProvider.SAML,
                "https://login.example.com/oidc",
                "oidc-sub-1001"
        );
        verifyNoMoreInteractions(userIdentityRepository);
    }

    @Test
    void shouldRejectMismatchedIssuer() {
        when(userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://different-issuer.example.com/oidc",
                "oidc-sub-1001"
        )).thenReturn(Optional.empty());

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticatedUserService.resolveUser(
                        IdentityProvider.OIDC,
                        "https://different-issuer.example.com/oidc",
                        "oidc-sub-1001"
                )
        );

        assertEquals("Authentication identity is not registered", exception.getMessage());
        verify(userIdentityRepository).findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://different-issuer.example.com/oidc",
                "oidc-sub-1001"
        );
        verifyNoMoreInteractions(userIdentityRepository);
    }

    @Test
    void shouldRejectMismatchedSubject() {
        when(userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "oidc-sub-wrong"
        )).thenReturn(Optional.empty());

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticatedUserService.resolveUser(
                        IdentityProvider.OIDC,
                        "https://login.example.com/oidc",
                        "oidc-sub-wrong"
                )
        );

        assertEquals("Authentication identity is not registered", exception.getMessage());
        verify(userIdentityRepository).findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "oidc-sub-wrong"
        );
        verifyNoMoreInteractions(userIdentityRepository);
    }

    @Test
    void shouldRejectMismatchedSubjectCaseBecauseServiceDoesNotLowercaseSubject() {
        when(userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "OIDC-SUB-1001"
        )).thenReturn(Optional.empty());

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticatedUserService.resolveUser(
                        IdentityProvider.OIDC,
                        "https://login.example.com/oidc",
                        "OIDC-SUB-1001"
                )
        );

        assertEquals("Authentication identity is not registered", exception.getMessage());
        verify(userIdentityRepository).findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "OIDC-SUB-1001"
        );
        verifyNoMoreInteractions(userIdentityRepository);
    }

    // =========================================================================
    // C. User lifecycle
    // =========================================================================

    @Test
    void shouldRejectSuspendedUser() {
        User suspendedUser = activeUser(20L, "Suspended User", "suspended@example.com");
        suspendedUser.suspend();
        UserIdentity identity = new UserIdentity(
                suspendedUser,
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "oidc-sub-suspended"
        );

        when(userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "oidc-sub-suspended"
        )).thenReturn(Optional.of(identity));

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticatedUserService.resolveUser(
                        IdentityProvider.OIDC,
                        "https://login.example.com/oidc",
                        "oidc-sub-suspended"
                )
        );

        assertEquals("User account is not active", exception.getMessage());
        assertEquals(UserStatus.SUSPENDED, suspendedUser.getStatus());
    }

    @Test
    void shouldRejectDeactivatedUser() {
        User deactivatedUser = activeUser(21L, "Deactivated User", "deactivated@example.com");
        deactivatedUser.deactivate();
        UserIdentity identity = new UserIdentity(
                deactivatedUser,
                IdentityProvider.SAML,
                "https://idp.example.com/saml",
                "saml-sub-deactivated"
        );

        when(userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.SAML,
                "https://idp.example.com/saml",
                "saml-sub-deactivated"
        )).thenReturn(Optional.of(identity));

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticatedUserService.resolveUser(
                        IdentityProvider.SAML,
                        "https://idp.example.com/saml",
                        "saml-sub-deactivated"
                )
        );

        assertEquals("User account is not active", exception.getMessage());
        assertEquals(UserStatus.DEACTIVATED, deactivatedUser.getStatus());
    }

    // =========================================================================
    // D. Identity security boundaries & input validation
    // =========================================================================

    @Test
    void shouldNotFallBackToEmailMatchingWhenUserEmailIsSuppliedAsSubject() {
        when(userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "alice@example.com"
        )).thenReturn(Optional.empty());

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticatedUserService.resolveUser(
                        IdentityProvider.OIDC,
                        "https://login.example.com/oidc",
                        "alice@example.com"
                )
        );

        assertEquals("Authentication identity is not registered", exception.getMessage());
        verify(userIdentityRepository).findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "alice@example.com"
        );
        verifyNoMoreInteractions(userIdentityRepository);
    }

    @Test
    void shouldRejectDifferentEmailWithNoRegisteredIdentity() {
        when(userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "unregistered.other@example.com"
        )).thenReturn(Optional.empty());

        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticatedUserService.resolveUser(
                        IdentityProvider.OIDC,
                        "https://login.example.com/oidc",
                        "unregistered.other@example.com"
                )
        );

        assertEquals("Authentication identity is not registered", exception.getMessage());
        verify(userIdentityRepository).findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "unregistered.other@example.com"
        );
        verifyNoMoreInteractions(userIdentityRepository);
    }

    @Test
    void shouldRejectNullProviderWithoutQueryingRepository() {
        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticatedUserService.resolveUser(
                        null,
                        "https://login.example.com/oidc",
                        "oidc-sub-1001"
                )
        );

        assertEquals("Invalid authentication identity", exception.getMessage());
        verifyNoInteractions(userIdentityRepository);
    }

    @Test
    void shouldRejectNullIssuerWithoutQueryingRepository() {
        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticatedUserService.resolveUser(
                        IdentityProvider.OIDC,
                        null,
                        "oidc-sub-1001"
                )
        );

        assertEquals("Invalid authentication identity", exception.getMessage());
        verifyNoInteractions(userIdentityRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t\n"})
    void shouldRejectBlankIssuerWithoutQueryingRepository(String blankIssuer) {
        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticatedUserService.resolveUser(
                        IdentityProvider.OIDC,
                        blankIssuer,
                        "oidc-sub-1001"
                )
        );

        assertEquals("Invalid authentication identity", exception.getMessage());
        verifyNoInteractions(userIdentityRepository);
    }

    @Test
    void shouldRejectNullSubjectWithoutQueryingRepository() {
        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticatedUserService.resolveUser(
                        IdentityProvider.OIDC,
                        "https://login.example.com/oidc",
                        null
                )
        );

        assertEquals("Invalid authentication identity", exception.getMessage());
        verifyNoInteractions(userIdentityRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t\n"})
    void shouldRejectBlankSubjectWithoutQueryingRepository(String blankSubject) {
        BadCredentialsException exception = assertThrows(
                BadCredentialsException.class,
                () -> authenticatedUserService.resolveUser(
                        IdentityProvider.OIDC,
                        "https://login.example.com/oidc",
                        blankSubject
                )
        );

        assertEquals("Invalid authentication identity", exception.getMessage());
        verifyNoInteractions(userIdentityRepository);
    }
}

