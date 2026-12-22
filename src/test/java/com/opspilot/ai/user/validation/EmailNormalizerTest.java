package com.opspilot.ai.user.validation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EmailNormalizerTest {

    // =========================================================================
    // 1. Valid normalization & boundary cases
    // =========================================================================

    @Test
    void shouldNormalizeUppercaseEmailToLowercase() {
        String normalized = EmailNormalizer.normalizeAndValidate("ALICE.JOHNSON@EXAMPLE.COM");

        assertEquals("alice.johnson@example.com", normalized);
    }

    @Test
    void shouldTrimLeadingAndTrailingWhitespace() {
        String normalized = EmailNormalizer.normalizeAndValidate("  \t Alice.Johnson@Example.COM \n ");

        assertEquals("alice.johnson@example.com", normalized);
    }

    @Test
    void shouldAcceptStructurallyValidEmailWithExactly254Characters() {
        String localPart = "a".repeat(64);
        String domainPart = "b".repeat(185) + ".com";
        String expected254 = localPart + "@" + domainPart;
        assertEquals(254, expected254.length());

        String normalized = EmailNormalizer.normalizeAndValidate("  " + expected254.toUpperCase(Locale.ROOT) + "  ");

        assertEquals(expected254, normalized);
        assertEquals(254, normalized.length());
    }

    @Test
    void shouldNormalizeUsingLocaleRootRegardlessOfDefaultJvmLocale() {
        Locale originalLocale = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));

            String normalized = EmailNormalizer.normalizeAndValidate("ADMIN_I@OPSPILOT.IO");

            assertEquals("admin_i@opspilot.io", normalized);
        } finally {
            Locale.setDefault(originalLocale);
        }
    }

    // =========================================================================
    // 2. Null, empty, blank & length validation
    // =========================================================================

    @Test
    void shouldRejectNullEmail() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> EmailNormalizer.normalizeAndValidate(null)
        );

        assertEquals("User email cannot be blank", exception.getMessage());
    }

    @Test
    void shouldRejectEmptyEmail() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> EmailNormalizer.normalizeAndValidate("")
        );

        assertEquals("User email cannot be blank", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", "   ", "\t\n"})
    void shouldRejectBlankEmail(String blankEmail) {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> EmailNormalizer.normalizeAndValidate(blankEmail)
        );

        assertEquals("User email cannot be blank", exception.getMessage());
    }

    @Test
    void shouldRejectEmailLongerThan254Characters() {
        String email255 = "a".repeat(64) + "@" + "b".repeat(186) + ".com";
        assertEquals(255, email255.length());

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> EmailNormalizer.normalizeAndValidate(email255)
        );

        assertEquals("Email cannot exceed 254 characters", exception.getMessage());
    }

    // =========================================================================
    // 3. Structural & whitespace validation
    // =========================================================================

    @ParameterizedTest
    @ValueSource(strings = {
            "alice@bob@example.com",
            "alice@@example.com",
            "alice@example.com@",
            "@@"
    })
    void shouldRejectEmailWithMultipleAtCharacters(String invalidEmail) {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> EmailNormalizer.normalizeAndValidate(invalidEmail)
        );

        assertEquals("Invalid email address", exception.getMessage());
    }

    @Test
    void shouldRejectEmailWithoutAtCharacter() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> EmailNormalizer.normalizeAndValidate("alice.example.com")
        );

        assertEquals("Invalid email address", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"@example.com", "@"})
    void shouldRejectEmailWithAtAtBeginning(String invalidEmail) {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> EmailNormalizer.normalizeAndValidate(invalidEmail)
        );

        assertEquals("Invalid email address", exception.getMessage());
    }

    @Test
    void shouldRejectEmailWithAtAtEnd() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> EmailNormalizer.normalizeAndValidate("alice@")
        );

        assertEquals("Invalid email address", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "alice johnson@example.com",
            "alice@exam ple.com",
            "alice\tjohnson@example.com",
            "alice\njohnson@example.com"
    })
    void shouldRejectEmailWithInternalWhitespace(String emailWithWhitespace) {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> EmailNormalizer.normalizeAndValidate(emailWithWhitespace)
        );

        assertEquals("Email cannot contain whitespace", exception.getMessage());
    }

    @Test
    void shouldRejectEmailContainingInteriorNonBreakingSpace() {
        String emailWithNbsp = "alice\u00A0johnson@example.com";

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> EmailNormalizer.normalizeAndValidate(emailWithNbsp)
        );

        assertEquals("Email cannot contain whitespace", exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "alice\u0000johnson@example.com",
            "alice\u001Bjohnson@example.com",
            "alice@example\u007F.com"
    })
    void shouldRejectEmailContainingInteriorIsoControlCharacters(String emailWithControlChar) {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> EmailNormalizer.normalizeAndValidate(emailWithControlChar)
        );

        assertEquals("Email cannot contain whitespace", exception.getMessage());
    }
}

