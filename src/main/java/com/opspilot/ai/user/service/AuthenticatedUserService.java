package com.opspilot.ai.user.service;

import com.opspilot.ai.user.model.IdentityProvider;
import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.model.UserIdentity;
import com.opspilot.ai.user.model.UserStatus;
import com.opspilot.ai.user.repository.UserIdentityRepository;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthenticatedUserService {

    private final UserIdentityRepository userIdentityRepository;

    public AuthenticatedUserService(
            UserIdentityRepository userIdentityRepository
    ) {
        this.userIdentityRepository = userIdentityRepository;
    }

    @Transactional(readOnly = true)
    public User resolveUser(
            IdentityProvider provider,
            String issuer,
            String subject
    ) {

        if (provider == null
                || issuer == null || issuer.isBlank()
                || subject == null || subject.isBlank()) {

            throw new BadCredentialsException(
                    "Invalid authentication identity"
            );
        }

        String normalizedIssuer = issuer.trim();
        String normalizedSubject = subject.trim();

        UserIdentity identity =
                userIdentityRepository
                        .findByProviderAndIssuerAndSubject(
                                provider,
                                normalizedIssuer,
                                normalizedSubject
                        )
                        .orElseThrow(() ->
                                new BadCredentialsException(
                                        "Authentication identity is not registered"
                                )
                        );

        User user = identity.getUser();

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new BadCredentialsException(
                    "User account is not active"
            );
        }

        return user;
    }
}