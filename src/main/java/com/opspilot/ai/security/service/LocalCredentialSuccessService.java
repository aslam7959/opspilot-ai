package com.opspilot.ai.security.service;

import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.security.repository.LocalCredentialRepository;
import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.model.UserStatus;
import com.opspilot.ai.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;

@Service
public class LocalCredentialSuccessService {

    private final LocalCredentialRepository credentialRepository;
    private final UserRepository userRepository;

    public LocalCredentialSuccessService(
            LocalCredentialRepository credentialRepository,
            UserRepository userRepository) {

        this.credentialRepository = credentialRepository;
        this.userRepository = userRepository;
    }

    @Transactional(
            propagation = Propagation.REQUIRES_NEW,
            timeout = 5
    )
    public boolean completeSuccessfulAuthentication(
            Long userId,
            String expectedPasswordHash,
            String upgradedPasswordHash) {

        // 1. Validate user ID
        if (userId == null) {
            throw new IllegalArgumentException("User ID cannot be null");
        }

        // 2. Lock User first (parent)
        User user = userRepository.findByIdForUpdate(userId)
                .orElse(null);

        // 3. Verify that User exists and is ACTIVE
        if (user == null || user.getStatus() != UserStatus.ACTIVE) {
            return false;
        }

        // 4. Lock LocalCredential second (child)
        LocalCredential credential =
                credentialRepository.findByUserIdForUpdate(userId)
                        .orElse(null);

        // 5. Verify credential exists
        if (credential == null) {
            return false;
        }

        // 6. Verify password hash has not changed concurrently
        if (!Objects.equals(
                credential.getPasswordHash(),
                expectedPasswordHash)) {
            return false;
        }

        // 7. Verify account is not actively locked
        if (credential.isLocked(Instant.now())) {
            return false;
        }

        // 8. Reset failed attempts and clear expired lock
        credential.unlock();

        // 9. Apply optional password hash upgrade
        if (upgradedPasswordHash != null) {
            credential.upgradePasswordHash(upgradedPasswordHash);
        }

        // 10. Save credential
        credentialRepository.save(credential);

        return true;
    }
}
