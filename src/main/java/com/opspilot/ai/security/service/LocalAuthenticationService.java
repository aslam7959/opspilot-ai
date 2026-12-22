package com.opspilot.ai.security.service;

import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.security.repository.LocalCredentialRepository;
import com.opspilot.ai.user.model.UserStatus;
import com.opspilot.ai.user.validation.EmailNormalizer;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.security.authentication.BadCredentialsException;

import java.time.Instant;

@Service
public class LocalAuthenticationService {

    private final LocalCredentialRepository credentialRepository;
    private final PasswordHashingService passwordHashingService;
    private final LocalCredentialAttemptService attemptService;
    private final Argon2PasswordEncoder argon2PasswordEncoder;
    private final String dummyPasswordHash;
    private final LocalCredentialSuccessService successService;

    public LocalAuthenticationService(
            LocalCredentialRepository credentialRepository,
            PasswordHashingService passwordHashingService,
            LocalCredentialAttemptService attemptService,
            Argon2PasswordEncoder argon2PasswordEncoder,
            LocalCredentialSuccessService successService) {

        this.credentialRepository = credentialRepository;
        this.passwordHashingService = passwordHashingService;
        this.attemptService = attemptService;
        this.argon2PasswordEncoder = argon2PasswordEncoder;
        this.dummyPasswordHash = argon2PasswordEncoder.encode(
                "OpsPilot-Dummy-Password-Not-For-Authentication"
        );
        this.successService = successService;
    }


    private LocalCredential findCredentialByEmail(String email) {

        String normalizedEmail =
                EmailNormalizer.normalizeAndValidate(email);

        return credentialRepository
                .findWithUserByUser_Email(normalizedEmail)
                .orElse(null);
    }

    private void performDummyPasswordVerification(String rawPassword) {
        argon2PasswordEncoder.matches(rawPassword, dummyPasswordHash);
    }

    private void validateUserIsActive(
            LocalCredential credential,
            String rawPassword) {

        if (credential == null
                || credential.getUser().getStatus() != UserStatus.ACTIVE) {

            performDummyPasswordVerification(rawPassword);

            throw new BadCredentialsException("Authentication failed");
        }
    }
    private void validateAccountIsNotLocked(
            LocalCredential credential,
            String rawPassword) {

        if (credential.isLocked(Instant.now())) {
            performDummyPasswordVerification(rawPassword);
            throw new BadCredentialsException("Authentication failed");
        }
    }

    private boolean verifyPassword(
            String rawPassword,
            LocalCredential credential) {

        return passwordHashingService.matches(
                rawPassword,
                credential.getPasswordHash()
        );
    }

    private void handleFailedAuthentication(LocalCredential credential) {

        attemptService.recordFailedAttempt(
                credential.getUserId()
        );

        throw new BadCredentialsException("Authentication failed");
    }

    private void handleSuccessfulAuthentication(
            String rawPassword,
            LocalCredential credential) {

        String expectedPasswordHash = credential.getPasswordHash();

        String upgradedPasswordHash = null;

        if (passwordHashingService.needsRehash(expectedPasswordHash)) {
            upgradedPasswordHash = passwordHashingService.hash(rawPassword);
        }

        boolean authenticated = successService.completeSuccessfulAuthentication(
                credential.getUserId(),
                expectedPasswordHash,
                upgradedPasswordHash
        );

        if (!authenticated) {
            throw new BadCredentialsException("Authentication failed");
        }
    }


    public void authenticate(String email, String rawPassword) {

        // 1. Validate input
        if (email == null || email.isBlank()
                || rawPassword == null || rawPassword.isEmpty()) {
            throw new BadCredentialsException("Authentication failed");
        }

        // 2. Find credentials using normalized email
        LocalCredential credential;

        try {
            credential = findCredentialByEmail(email);
        } catch (IllegalArgumentException exception) {
            throw new BadCredentialsException("Authentication failed");
        }

        // 3. Handle unknown email or SSO-only account
        if (credential == null) {
            performDummyPasswordVerification(rawPassword);
            throw new BadCredentialsException("Authentication failed");
        }

        // 4. Validate user status
        validateUserIsActive(credential,rawPassword);

        // 5. Validate account lock
        validateAccountIsNotLocked(credential, rawPassword);

        // 6. Verify submitted password
        boolean passwordMatches =
                verifyPassword(rawPassword, credential);

        // 7. Handle incorrect password
        if (!passwordMatches) {
            handleFailedAuthentication(credential);
        }

        // 8. Handle successful authentication
        handleSuccessfulAuthentication(rawPassword, credential);
    }
}