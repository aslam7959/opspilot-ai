package com.opspilot.ai.security.service;

import com.opspilot.ai.security.config.Argon2Properties;
import com.opspilot.ai.security.config.PasswordSecurityConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordHashingServiceTest {

    private static final String SAMPLE_PASSWORD = "OpsPilot-Test-Passphrase#2026";
    private static final String WRONG_PASSWORD = "Wrong-Test-Passphrase#2026";

    private PasswordHashingService passwordHashingService;

    @BeforeEach
    void setUp() {
        Argon2Properties properties = new Argon2Properties();
        PasswordSecurityConfig config = new PasswordSecurityConfig();
        Argon2PasswordEncoder encoder = config.argon2PasswordEncoder(properties);
        passwordHashingService = new PasswordHashingService(encoder);
    }

    @Test
    void shouldGenerateArgon2idHashWithApprovedParametersAndNotExposePlaintext() {
        String encodedHash = passwordHashingService.hash(SAMPLE_PASSWORD);

        assertNotNull(encodedHash);
        assertFalse(encodedHash.isBlank());
        assertTrue(encodedHash.startsWith("$argon2id$v=19$m=19456,t=2,p=1$"));
        assertNotEquals(SAMPLE_PASSWORD, encodedHash);
        assertFalse(encodedHash.contains(SAMPLE_PASSWORD));
        assertFalse(passwordHashingService.needsRehash(encodedHash));
    }

    @Test
    void shouldGenerateDifferentHashesForSamePasswordDueToUniqueSalts() {
        String firstHash = passwordHashingService.hash(SAMPLE_PASSWORD);
        String secondHash = passwordHashingService.hash(SAMPLE_PASSWORD);

        assertNotEquals(firstHash, secondHash);
        assertTrue(passwordHashingService.matches(SAMPLE_PASSWORD, firstHash));
        assertTrue(passwordHashingService.matches(SAMPLE_PASSWORD, secondHash));
    }

    @Test
    void shouldVerifyCorrectPasswordSuccessfully() {
        String encodedHash = passwordHashingService.hash(SAMPLE_PASSWORD);

        assertTrue(passwordHashingService.matches(SAMPLE_PASSWORD, encodedHash));
    }

    @Test
    void shouldRejectIncorrectPassword() {
        String encodedHash = passwordHashingService.hash(SAMPLE_PASSWORD);

        assertFalse(passwordHashingService.matches(WRONG_PASSWORD, encodedHash));
        assertFalse(passwordHashingService.matches(SAMPLE_PASSWORD.toLowerCase(), encodedHash));
    }

    @Test
    void shouldRejectNullPasswordInHashAndMatches() {
        String encodedHash = passwordHashingService.hash(SAMPLE_PASSWORD);

        IllegalArgumentException hashException = assertThrows(
                IllegalArgumentException.class,
                () -> passwordHashingService.hash(null)
        );
        assertEquals("Password cannot be null or empty", hashException.getMessage());

        IllegalArgumentException matchesException = assertThrows(
                IllegalArgumentException.class,
                () -> passwordHashingService.matches(null, encodedHash)
        );
        assertEquals("Password cannot be null or empty", matchesException.getMessage());
        assertFalse(matchesException.getMessage().contains(encodedHash));
    }

    @Test
    void shouldRejectEmptyPasswordInHashAndMatches() {
        String encodedHash = passwordHashingService.hash(SAMPLE_PASSWORD);

        IllegalArgumentException hashException = assertThrows(
                IllegalArgumentException.class,
                () -> passwordHashingService.hash("")
        );
        assertEquals("Password cannot be null or empty", hashException.getMessage());

        IllegalArgumentException matchesException = assertThrows(
                IllegalArgumentException.class,
                () -> passwordHashingService.matches("", encodedHash)
        );
        assertEquals("Password cannot be null or empty", matchesException.getMessage());
        assertFalse(matchesException.getMessage().contains(encodedHash));
    }

    @Test
    void shouldReturnFalseForNullEmptyBlankAndInvalidEncodedHashesInMatches() {
        assertFalse(passwordHashingService.matches(SAMPLE_PASSWORD, null));
        assertFalse(passwordHashingService.matches(SAMPLE_PASSWORD, ""));
        assertFalse(passwordHashingService.matches(SAMPLE_PASSWORD, "   "));
        assertFalse(passwordHashingService.matches(SAMPLE_PASSWORD, "not-a-valid-argon2-hash"));
        assertFalse(passwordHashingService.matches(
                SAMPLE_PASSWORD,
                "$argon2id$v=19$m=invalid,t=2,p=1$c2FsdA$aGFzaA"
        ));
        assertFalse(passwordHashingService.matches(
                SAMPLE_PASSWORD,
                "$2a$10$7EqJtq98hPqEX7fNZaFWoOHi6c6u4H5kX8Y6kQ5eQ5eQ5eQ5eQ5e"
        ));
    }

    @Test
    void shouldDetectHashesRequiringRehashWhenParametersAreWeaker() {
        String currentHash = passwordHashingService.hash(SAMPLE_PASSWORD);
        assertFalse(passwordHashingService.needsRehash(currentHash));

        Argon2PasswordEncoder weakerMemoryEncoder = new Argon2PasswordEncoder(16, 32, 1, 4096, 2);
        String weakerMemoryHash = weakerMemoryEncoder.encode(SAMPLE_PASSWORD);
        assertTrue(passwordHashingService.matches(SAMPLE_PASSWORD, weakerMemoryHash));
        assertTrue(passwordHashingService.needsRehash(weakerMemoryHash));

        Argon2PasswordEncoder weakerIterationsEncoder = new Argon2PasswordEncoder(16, 32, 1, 19456, 1);
        String weakerIterationsHash = weakerIterationsEncoder.encode(SAMPLE_PASSWORD);
        assertTrue(passwordHashingService.matches(SAMPLE_PASSWORD, weakerIterationsHash));
        assertTrue(passwordHashingService.needsRehash(weakerIterationsHash));
    }

    @Test
    void shouldReturnTrueForNullEmptyBlankAndInvalidEncodedHashesInNeedsRehash() {
        assertTrue(passwordHashingService.needsRehash(null));
        assertTrue(passwordHashingService.needsRehash(""));
        assertTrue(passwordHashingService.needsRehash("   "));
        assertTrue(passwordHashingService.needsRehash("not-a-valid-argon2-hash"));
        assertTrue(passwordHashingService.needsRehash("$argon2id$v=19$m=invalid,t=2,p=1$c2FsdA$aGFzaA"));
        assertTrue(passwordHashingService.needsRehash(
                "$2a$10$7EqJtq98hPqEX7fNZaFWoOHi6c6u4H5kX8Y6kQ5eQ5eQ5eQ5eQ5e"
        ));
    }
}

