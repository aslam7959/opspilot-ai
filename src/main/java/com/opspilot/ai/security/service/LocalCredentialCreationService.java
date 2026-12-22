package com.opspilot.ai.security.service;

import com.opspilot.ai.security.model.LocalCredential;
import com.opspilot.ai.security.repository.LocalCredentialRepository;
import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.model.UserStatus;
import com.opspilot.ai.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LocalCredentialCreationService {

    private final UserRepository userRepository;
    private final LocalCredentialRepository credentialRepository;

    public LocalCredentialCreationService(
            UserRepository userRepository,
            LocalCredentialRepository credentialRepository) {

        this.userRepository = userRepository;
        this.credentialRepository = credentialRepository;
    }

    @Transactional(timeout = 5)
    public LocalCredential persistCredential(Long userId, String passwordHash) {

        if (userId == null) {
            throw new IllegalArgumentException("User ID cannot be null");
        }

        if (passwordHash == null || passwordHash.isBlank()) {
            throw new IllegalArgumentException("Password hash cannot be null or blank");
        }

        // Step 1: Lock the parent User row first.
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() ->
                        new IllegalArgumentException("User not found"));

        // Step 2: Verify that the user is active.
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Credentials cannot be created for an inactive user");
        }

        // Step 3: Check whether a credential already exists.
        if (credentialRepository.existsById(userId)) {
            throw new IllegalStateException(
                    "Credentials already exist for this user");
        }

        // Step 4: Create credential using the managed User entity.
        LocalCredential credential = new LocalCredential(user, passwordHash);

        // Step 5: Persist and flush inside the transaction.
        return credentialRepository.saveAndFlush(credential);
    }
}
