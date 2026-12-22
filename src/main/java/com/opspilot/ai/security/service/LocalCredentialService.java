package com.opspilot.ai.security.service;

import com.opspilot.ai.security.model.LocalCredential;
import org.springframework.stereotype.Service;

@Service
public class LocalCredentialService {

    private static final int MIN_PASSWORD_LENGTH = 12;
    private static final int MAX_PASSWORD_LENGTH = 128;

    private final PasswordHashingService passwordHashingService;
    private final LocalCredentialCreationService credentialCreationService;

    public LocalCredentialService(
            PasswordHashingService passwordHashingService,
            LocalCredentialCreationService credentialCreationService) {

        this.passwordHashingService = passwordHashingService;
        this.credentialCreationService = credentialCreationService;
    }

    public LocalCredential createCredential(Long userId, String rawPassword) {

        validateUserId(userId);

        validatePassword(rawPassword);

        // Perform expensive Argon2 hashing outside the database transaction.
        String passwordHash = passwordHashingService.hash(rawPassword);

        // Delegate database operations to a separate transactional service.
        return credentialCreationService.persistCredential(userId, passwordHash);
    }

    private void validateUserId(Long userId) {

        if (userId == null) {
            throw new IllegalArgumentException("User ID cannot be null");
        }
    }

    private void validatePassword(String rawPassword) {

        if (rawPassword == null || rawPassword.isBlank()) {
            throw new IllegalArgumentException("Password cannot be null or blank");
        }

        if (rawPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException(
                    "Password must contain at least 12 characters");
        }

        if (rawPassword.length() > MAX_PASSWORD_LENGTH) {
            throw new IllegalArgumentException(
                    "Password cannot exceed 128 characters");
        }
    }
}