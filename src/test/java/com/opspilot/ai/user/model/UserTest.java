package com.opspilot.ai.user.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UserTest {

    // =========================================================================
    // 1. Valid construction
    // =========================================================================

    @Test
    void shouldCreateUserWithTrimmedDisplayNameLowercasedEmailAndActiveStatus() {
        User user = new User("  Alice Johnson  ", "  Alice.Johnson@Example.COM  ");

        assertEquals("Alice Johnson", user.getDisplayName());
        assertEquals("alice.johnson@example.com", user.getEmail());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
        assertNull(user.getEmailVerifiedAt());
        assertNull(user.getId());
    }

    @Test
    void shouldAcceptDisplayNameOfExactly150CharactersAfterTrimming() {
        String exact150 = "A".repeat(150);

        User user = new User("  " + exact150 + "  ", "alice@example.com");

        assertEquals(exact150, user.getDisplayName());
        assertEquals(150, user.getDisplayName().length());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
    }

    @Test
    void shouldAcceptValidEmailOfExactly254Characters() {
        String localPart = "a".repeat(64);
        String domainPart = "b".repeat(185) + ".com";
        String email254 = localPart + "@" + domainPart;
        assertEquals(254, email254.length());

        User user = new User("Alice Johnson", "  " + email254.toUpperCase() + "  ");

        assertEquals(email254, user.getEmail());
        assertEquals(254, user.getEmail().length());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
    }

    // =========================================================================
    // 2. Display name validation
    // =========================================================================

    @Test
    void shouldRejectNullDisplayName() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new User(null, "alice@example.com")
        );

        assertEquals("User display name cannot be blank", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t\n"})
    void shouldRejectBlankDisplayName(String blankDisplayName) {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new User(blankDisplayName, "alice@example.com")
        );

        assertEquals("User display name cannot be blank", exception.getMessage());
    }

    @Test
    void shouldRejectDisplayNameExceeding150Characters() {
        String displayName151 = "A".repeat(151);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new User(displayName151, "alice@example.com")
        );

        assertEquals("User display name cannot exceed 150 characters", exception.getMessage());
    }

    // =========================================================================
    // 3. Email validation
    // =========================================================================

    @Test
    void shouldRejectNullEmail() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new User("Alice Johnson", null)
        );

        assertEquals("User email cannot be blank", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t\n"})
    void shouldRejectBlankEmail(String blankEmail) {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new User("Alice Johnson", blankEmail)
        );

        assertEquals("User email cannot be blank", exception.getMessage());
    }

    @Test
    void shouldRejectEmailWithoutAtSymbol() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new User("Alice Johnson", "alice.example.com")
        );

        assertEquals("Invalid email address", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"@example.com", "@"})
    void shouldRejectEmailWithAtSymbolAtBeginning(String invalidEmail) {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new User("Alice Johnson", invalidEmail)
        );

        assertEquals("Invalid email address", exception.getMessage());
    }

    @Test
    void shouldRejectEmailWithAtSymbolAtEnd() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new User("Alice Johnson", "alice@")
        );

        assertEquals("Invalid email address", exception.getMessage());
    }

    @Test
    void shouldRejectEmailExceeding254Characters() {
        String email255 = "a".repeat(64) + "@" + "b".repeat(186) + ".com";
        assertEquals(255, email255.length());

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new User("Alice Johnson", email255)
        );

        assertEquals("Email cannot exceed 254 characters", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "alice johnson@example.com",
            "alice@exam ple.com",
            "alice\tjohnson@example.com",
            "alice\njohnson@example.com"
    })
    void shouldRejectEmailContainingInternalWhitespace(String emailWithWhitespace) {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new User("Alice Johnson", emailWithWhitespace)
        );

        assertEquals("Email cannot contain whitespace", exception.getMessage());
    }

    // =========================================================================
    // 4. Email verification and change lifecycle
    // =========================================================================

    @Test
    void shouldSetEmailVerifiedAtWhenVerifyEmailIsCalled() {
        User user = new User("Alice Johnson", "alice@example.com");
        assertNull(user.getEmailVerifiedAt());

        Instant before = Instant.now();
        user.verifyEmail();
        Instant after = Instant.now();

        assertNotNull(user.getEmailVerifiedAt());
        assertFalse(user.getEmailVerifiedAt().isBefore(before));
        assertFalse(user.getEmailVerifiedAt().isAfter(after));
    }

    @Test
    void shouldPreserveOriginalTimestampWhenVerifyEmailIsCalledTwice() {
        User user = new User("Alice Johnson", "alice@example.com");

        user.verifyEmail();
        Instant originalVerifiedAt = user.getEmailVerifiedAt();
        assertNotNull(originalVerifiedAt);

        user.verifyEmail();

        assertSame(originalVerifiedAt, user.getEmailVerifiedAt());
        assertEquals(originalVerifiedAt, user.getEmailVerifiedAt());
    }

    @Test
    void shouldKeepEmailVerifiedAtNullWhenChangingUnverifiedEmail() {
        User user = new User("Alice Johnson", "alice@example.com");
        assertNull(user.getEmailVerifiedAt());

        user.changeEmail("new.alice@example.com");

        assertEquals("new.alice@example.com", user.getEmail());
        assertNull(user.getEmailVerifiedAt());
    }

    @Test
    void shouldResetEmailVerifiedAtToNullWhenChangingVerifiedEmail() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.verifyEmail();
        assertNotNull(user.getEmailVerifiedAt());

        user.changeEmail("new.alice@example.com");

        assertEquals("new.alice@example.com", user.getEmail());
        assertNull(user.getEmailVerifiedAt());
    }

    @Test
    void shouldTrimAndLowercaseNewEmailWhenChangingEmail() {
        User user = new User("Alice Johnson", "alice@example.com");

        user.changeEmail("  New.Alice@Example.ORG  ");

        assertEquals("new.alice@example.org", user.getEmail());
    }

    @Test
    void shouldPreserveVerificationWhenChangingEmailToSameNormalizedValue() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.verifyEmail();
        Instant originalVerifiedAt = user.getEmailVerifiedAt();
        assertNotNull(originalVerifiedAt);

        user.changeEmail("  ALICE@EXAMPLE.COM  ");

        assertEquals("alice@example.com", user.getEmail());
        assertSame(originalVerifiedAt, user.getEmailVerifiedAt());
    }

    @Test
    void shouldRejectNullEmailWhenChangingEmail() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.verifyEmail();
        Instant originalVerifiedAt = user.getEmailVerifiedAt();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> user.changeEmail(null)
        );

        assertEquals("User email cannot be blank", exception.getMessage());
        assertEquals("alice@example.com", user.getEmail());
        assertSame(originalVerifiedAt, user.getEmailVerifiedAt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t\n"})
    void shouldRejectBlankEmailWhenChangingEmail(String blankEmail) {
        User user = new User("Alice Johnson", "alice@example.com");
        user.verifyEmail();
        Instant originalVerifiedAt = user.getEmailVerifiedAt();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> user.changeEmail(blankEmail)
        );

        assertEquals("User email cannot be blank", exception.getMessage());
        assertEquals("alice@example.com", user.getEmail());
        assertSame(originalVerifiedAt, user.getEmailVerifiedAt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"alice.example.com", "@example.com", "@", "alice@"})
    void shouldRejectInvalidEmailAddressWhenChangingEmail(String invalidEmail) {
        User user = new User("Alice Johnson", "alice@example.com");
        user.verifyEmail();
        Instant originalVerifiedAt = user.getEmailVerifiedAt();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> user.changeEmail(invalidEmail)
        );

        assertEquals("Invalid email address", exception.getMessage());
        assertEquals("alice@example.com", user.getEmail());
        assertSame(originalVerifiedAt, user.getEmailVerifiedAt());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "alice johnson@example.com",
            "alice@exam ple.com",
            "alice\tjohnson@example.com"
    })
    void shouldRejectEmailWithInternalWhitespaceWhenChangingEmail(String emailWithWhitespace) {
        User user = new User("Alice Johnson", "alice@example.com");
        user.verifyEmail();
        Instant originalVerifiedAt = user.getEmailVerifiedAt();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> user.changeEmail(emailWithWhitespace)
        );

        assertEquals("Email cannot contain whitespace", exception.getMessage());
        assertEquals("alice@example.com", user.getEmail());
        assertSame(originalVerifiedAt, user.getEmailVerifiedAt());
    }

    @Test
    void shouldRejectEmailExceeding254CharactersWhenChangingEmail() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.verifyEmail();
        Instant originalVerifiedAt = user.getEmailVerifiedAt();
        String email255 = "a".repeat(64) + "@" + "b".repeat(186) + ".com";
        assertEquals(255, email255.length());

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> user.changeEmail(email255)
        );

        assertEquals("Email cannot exceed 254 characters", exception.getMessage());
        assertEquals("alice@example.com", user.getEmail());
        assertSame(originalVerifiedAt, user.getEmailVerifiedAt());
    }

    // =========================================================================
    // 5. User status lifecycle
    // =========================================================================

    @Test
    void shouldStartWithActiveStatusForNewUser() {
        User user = new User("Alice Johnson", "alice@example.com");

        assertEquals(UserStatus.ACTIVE, user.getStatus());
    }

    @Test
    void shouldSuspendActiveUser() {
        User user = new User("Alice Johnson", "alice@example.com");

        user.suspend();

        assertEquals(UserStatus.SUSPENDED, user.getStatus());
    }

    @Test
    void shouldReactivateSuspendedUser() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.suspend();

        user.reactivate();

        assertEquals(UserStatus.ACTIVE, user.getStatus());
    }

    @Test
    void shouldDeactivateActiveUser() {
        User user = new User("Alice Johnson", "alice@example.com");

        user.deactivate();

        assertEquals(UserStatus.DEACTIVATED, user.getStatus());
    }

    @Test
    void shouldDeactivateSuspendedUser() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.suspend();

        user.deactivate();

        assertEquals(UserStatus.DEACTIVATED, user.getStatus());
    }

    @Test
    void shouldRejectSuspendingAlreadySuspendedUserAndPreserveStatus() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.suspend();

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                user::suspend
        );

        assertEquals("Only active users can be suspended", exception.getMessage());
        assertEquals(UserStatus.SUSPENDED, user.getStatus());
    }

    @Test
    void shouldRejectReactivatingActiveUserAndPreserveStatus() {
        User user = new User("Alice Johnson", "alice@example.com");

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                user::reactivate
        );

        assertEquals("Only suspended users can be reactivated", exception.getMessage());
        assertEquals(UserStatus.ACTIVE, user.getStatus());
    }

    @Test
    void shouldRejectReactivatingDeactivatedUserAndPreserveStatus() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.deactivate();

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                user::reactivate
        );

        assertEquals("Only suspended users can be reactivated", exception.getMessage());
        assertEquals(UserStatus.DEACTIVATED, user.getStatus());
    }

    @Test
    void shouldRejectSuspendingDeactivatedUserAndPreserveStatus() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.deactivate();

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                user::suspend
        );

        assertEquals("Only active users can be suspended", exception.getMessage());
        assertEquals(UserStatus.DEACTIVATED, user.getStatus());
    }

    @Test
    void shouldRejectDeactivatingAlreadyDeactivatedUserAndPreserveStatus() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.deactivate();

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                user::deactivate
        );

        assertEquals("User is already deactivated", exception.getMessage());
        assertEquals(UserStatus.DEACTIVATED, user.getStatus());
    }

    // =========================================================================
    // 6. Multiple-@ email validation & inactive-user email guards
    // =========================================================================

    @ParameterizedTest
    @ValueSource(strings = {
            "alice@bob@example.com",
            "alice@@example.com",
            "alice@example.com@",
            "@@"
    })
    void shouldRejectConstructorEmailContainingMultipleAtSymbols(String invalidEmail) {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new User("Alice Johnson", invalidEmail)
        );

        assertEquals("Invalid email address", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "alice@bob@example.com",
            "alice@@example.com",
            "alice@example.com@"
    })
    void shouldRejectChangingEmailToAddressContainingMultipleAtSymbols(String invalidEmail) {
        User user = new User("Alice Johnson", "alice@example.com");
        user.verifyEmail();
        Instant originalVerifiedAt = user.getEmailVerifiedAt();

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> user.changeEmail(invalidEmail)
        );

        assertEquals("Invalid email address", exception.getMessage());
        assertEquals("alice@example.com", user.getEmail());
        assertSame(originalVerifiedAt, user.getEmailVerifiedAt());
    }

    @Test
    void shouldRejectVerifyingEmailForSuspendedUserAndPreserveState() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.suspend();

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                user::verifyEmail
        );

        assertEquals("Email operations are allowed only for active users", exception.getMessage());
        assertEquals("alice@example.com", user.getEmail());
        assertNull(user.getEmailVerifiedAt());
        assertEquals(UserStatus.SUSPENDED, user.getStatus());
    }

    @Test
    void shouldRejectVerifyingAlreadyVerifiedEmailForSuspendedUserAndPreserveTimestamp() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.verifyEmail();
        Instant originalVerifiedAt = user.getEmailVerifiedAt();
        user.suspend();

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                user::verifyEmail
        );

        assertEquals("Email operations are allowed only for active users", exception.getMessage());
        assertEquals("alice@example.com", user.getEmail());
        assertSame(originalVerifiedAt, user.getEmailVerifiedAt());
        assertEquals(UserStatus.SUSPENDED, user.getStatus());
    }

    @Test
    void shouldRejectChangingEmailForSuspendedUserAndPreserveState() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.verifyEmail();
        Instant originalVerifiedAt = user.getEmailVerifiedAt();
        user.suspend();

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> user.changeEmail("new.alice@example.com")
        );

        assertEquals("Email operations are allowed only for active users", exception.getMessage());
        assertEquals("alice@example.com", user.getEmail());
        assertSame(originalVerifiedAt, user.getEmailVerifiedAt());
        assertEquals(UserStatus.SUSPENDED, user.getStatus());
    }

    @Test
    void shouldRejectVerifyingEmailForDeactivatedUserAndPreserveState() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.deactivate();

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                user::verifyEmail
        );

        assertEquals("Email operations are allowed only for active users", exception.getMessage());
        assertEquals("alice@example.com", user.getEmail());
        assertNull(user.getEmailVerifiedAt());
        assertEquals(UserStatus.DEACTIVATED, user.getStatus());
    }

    @Test
    void shouldRejectVerifyingAlreadyVerifiedEmailForDeactivatedUserAndPreserveTimestamp() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.verifyEmail();
        Instant originalVerifiedAt = user.getEmailVerifiedAt();
        user.deactivate();

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                user::verifyEmail
        );

        assertEquals("Email operations are allowed only for active users", exception.getMessage());
        assertEquals("alice@example.com", user.getEmail());
        assertSame(originalVerifiedAt, user.getEmailVerifiedAt());
        assertEquals(UserStatus.DEACTIVATED, user.getStatus());
    }

    @Test
    void shouldRejectChangingEmailForDeactivatedUserAndPreserveState() {
        User user = new User("Alice Johnson", "alice@example.com");
        user.verifyEmail();
        Instant originalVerifiedAt = user.getEmailVerifiedAt();
        user.deactivate();

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> user.changeEmail("new.alice@example.com")
        );

        assertEquals("Email operations are allowed only for active users", exception.getMessage());
        assertEquals("alice@example.com", user.getEmail());
        assertSame(originalVerifiedAt, user.getEmailVerifiedAt());
        assertEquals(UserStatus.DEACTIVATED, user.getStatus());
    }
}

