package com.opspilot.ai.security.service;

import com.opspilot.ai.security.config.LoginSecurityProperties;
import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.security.repository.LocalCredentialRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
public class LocalCredentialAttemptService {

    private final LocalCredentialRepository credentialRepository;
    private final LoginSecurityProperties loginSecurityProperties;

    public LocalCredentialAttemptService(
            LocalCredentialRepository credentialRepository,
            LoginSecurityProperties loginSecurityProperties) {

        this.credentialRepository = credentialRepository;
        this.loginSecurityProperties = loginSecurityProperties;
    }

    @Transactional(
            propagation = Propagation.REQUIRES_NEW,
            timeout = 5
    )
    public void recordFailedAttempt(Long userId) {

        // 1. Validate user ID
        if (userId == null) {
            throw new IllegalArgumentException("User ID cannot be null");
        }

        // 2. Acquire database row lock
        LocalCredential credential = credentialRepository
                .findByUserIdForUpdate(userId)
                .orElseThrow(() ->
                        new IllegalStateException("Credential not found"));

        // 3. Capture time after acquiring the lock
        Instant now = Instant.now();

        // 4. Check whether the previous lock has expired
        if (credential.getLockedUntil() != null
                && !credential.isLocked(now)) {

            credential.unlock();
        }

        // 5. Reject increment when account is still locked
        if (credential.isLocked(now)) {
            return;
        }

        // 6. Increment failed login attempts
        credential.recordFailedLoginAttempt();

        // 7. Apply account lock when threshold is reached
        if (credential.getFailedLoginAttempts()
                >= loginSecurityProperties.getMaxFailedAttempts()) {

            Instant lockTime = now.plus(
                    loginSecurityProperties.getLockDurationMinutes(),
                    ChronoUnit.MINUTES
            );

            credential.lockUntil(lockTime);
        }

        // 8. Persist changes
        credentialRepository.save(credential);
    }
}