package com.opspilot.ai.user.model;

import org.hibernate.annotations.Immutable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UserIdentityTest {

    private User validUser() {
        return new User("Alice Johnson", "alice@example.com");
    }

    // =========================================================================
    // 1. Valid construction, trimming & immutability metadata
    // =========================================================================

    @Test
    void shouldAssignValidIdentityFieldsCorrectly() {
        User user = validUser();

        UserIdentity identity = new UserIdentity(
                user,
                IdentityProvider.OIDC,
                "https://login.example.com/tenant-1",
                "sub-AbC-12345"
        );

        assertSame(user, identity.getUser());
        assertEquals(IdentityProvider.OIDC, identity.getProvider());
        assertEquals("https://login.example.com/tenant-1", identity.getIssuer());
        assertEquals("sub-AbC-12345", identity.getSubject());
        assertNull(identity.getId());
        assertNull(identity.getCreatedAt());
    }

    @Test
    void shouldTrimIssuerAndSubjectBeforeStorageWhilePreservingCase() {
        User user = validUser();

        UserIdentity identity = new UserIdentity(
                user,
                IdentityProvider.SAML,
                "  https://IdP.Example.COM/sso  ",
                "  NameID-MixedCase-987  "
        );

        assertEquals("https://IdP.Example.COM/sso", identity.getIssuer());
        assertEquals("NameID-MixedCase-987", identity.getSubject());
    }

    @Test
    void shouldAcceptIssuerWithExactly500Characters() {
        User user = validUser();
        String issuer500 = "https://idp.example.com/" + "a".repeat(476);
        assertEquals(500, issuer500.length());

        UserIdentity identity = new UserIdentity(
                user,
                IdentityProvider.OIDC,
                "  " + issuer500 + "  ",
                "subject-123"
        );

        assertEquals(issuer500, identity.getIssuer());
        assertEquals(500, identity.getIssuer().length());
    }

    @Test
    void shouldAcceptSubjectWithExactly255Characters() {
        User user = validUser();
        String subject255 = "s".repeat(255);
        assertEquals(255, subject255.length());

        UserIdentity identity = new UserIdentity(
                user,
                IdentityProvider.LOCAL,
                "opspilot-local",
                "  " + subject255 + "  "
        );

        assertEquals(subject255, identity.getSubject());
        assertEquals(255, identity.getSubject().length());
    }

    @Test
    void shouldDeclareHibernateImmutableAnnotationAtEntityLevel() {
        assertNotNull(UserIdentity.class.getAnnotation(Immutable.class));
    }

    // =========================================================================
    // 2. Null and blank validation
    // =========================================================================

    @Test
    void shouldRejectNullUser() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new UserIdentity(null, IdentityProvider.OIDC, "https://idp.example.com", "sub-1")
        );

        assertEquals("User cannot be null", exception.getMessage());
    }

    @Test
    void shouldRejectNullIdentityProvider() {
        User user = validUser();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new UserIdentity(user, null, "https://idp.example.com", "sub-1")
        );

        assertEquals("Identity provider cannot be null", exception.getMessage());
    }

    @Test
    void shouldRejectNullIssuer() {
        User user = validUser();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new UserIdentity(user, IdentityProvider.OIDC, null, "sub-1")
        );

        assertEquals("Issuer cannot be blank", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t\n"})
    void shouldRejectBlankIssuer(String blankIssuer) {
        User user = validUser();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new UserIdentity(user, IdentityProvider.OIDC, blankIssuer, "sub-1")
        );

        assertEquals("Issuer cannot be blank", exception.getMessage());
    }

    @Test
    void shouldRejectNullSubject() {
        User user = validUser();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new UserIdentity(user, IdentityProvider.OIDC, "https://idp.example.com", null)
        );

        assertEquals("Subject cannot be blank", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t\n"})
    void shouldRejectBlankSubject(String blankSubject) {
        User user = validUser();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new UserIdentity(user, IdentityProvider.OIDC, "https://idp.example.com", blankSubject)
        );

        assertEquals("Subject cannot be blank", exception.getMessage());
    }

    // =========================================================================
    // 3. Length boundary validation
    // =========================================================================

    @Test
    void shouldRejectIssuerWith501Characters() {
        User user = validUser();
        String issuer501 = "https://idp.example.com/" + "a".repeat(477);
        assertEquals(501, issuer501.length());

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new UserIdentity(user, IdentityProvider.OIDC, issuer501, "sub-1")
        );

        assertEquals("Issuer cannot exceed 500 characters", exception.getMessage());
    }

    @Test
    void shouldRejectSubjectWith256Characters() {
        User user = validUser();
        String subject256 = "s".repeat(256);
        assertEquals(256, subject256.length());

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new UserIdentity(user, IdentityProvider.OIDC, "https://idp.example.com", subject256)
        );

        assertEquals("Subject cannot exceed 255 characters", exception.getMessage());
    }
}

