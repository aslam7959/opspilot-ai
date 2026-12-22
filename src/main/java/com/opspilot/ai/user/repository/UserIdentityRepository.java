package com.opspilot.ai.user.repository;

import com.opspilot.ai.user.model.IdentityProvider;
import com.opspilot.ai.user.model.UserIdentity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserIdentityRepository
        extends JpaRepository<UserIdentity, Long> {

    @EntityGraph(attributePaths = {"user"})
    Optional<UserIdentity> findByProviderAndIssuerAndSubject(
            IdentityProvider provider,
            String issuer,
            String subject
    );
}