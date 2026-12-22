package com.opspilot.ai.user.repository;

import com.opspilot.ai.user.model.IdentityProvider;
import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.model.UserIdentity;
import com.opspilot.ai.user.model.UserStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class UserIdentityRepositoryTest {

    @Autowired
    private UserIdentityRepository userIdentityRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Test
    void shouldPersistAndReloadValidUserIdentityAssociatedWithExistingUser() {
        User user = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );

        UserIdentity saved = userIdentityRepository.saveAndFlush(
                new UserIdentity(
                        user,
                        IdentityProvider.OIDC,
                        "https://login.example.com/oidc",
                        "oidc-sub-1001"
                )
        );
        Long savedId = saved.getId();
        assertNotNull(savedId);

        entityManager.clear();

        UserIdentity reloaded = userIdentityRepository.findById(savedId).orElseThrow();
        assertEquals(savedId, reloaded.getId());
        assertEquals(IdentityProvider.OIDC, reloaded.getProvider());
        assertEquals("https://login.example.com/oidc", reloaded.getIssuer());
        assertEquals("oidc-sub-1001", reloaded.getSubject());
        assertNotNull(reloaded.getCreatedAt());
        assertNotNull(reloaded.getUser());
        assertEquals(user.getId(), reloaded.getUser().getId());
        assertEquals("Alice Johnson", reloaded.getUser().getDisplayName());
        assertEquals("alice@example.com", reloaded.getUser().getEmail());
    }

    @Test
    void shouldStoreTrimmedIssuerAndSubjectValuesAsImplementedByEntity() {
        User user = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );

        UserIdentity saved = userIdentityRepository.saveAndFlush(
                new UserIdentity(
                        user,
                        IdentityProvider.SAML,
                        "  https://IdP.Example.COM/saml  ",
                        "  saml-nameid-AbC-42  "
                )
        );
        Long savedId = saved.getId();
        entityManager.clear();

        UserIdentity reloaded = userIdentityRepository.findById(savedId).orElseThrow();
        assertEquals("https://IdP.Example.COM/saml", reloaded.getIssuer());
        assertEquals("saml-nameid-AbC-42", reloaded.getSubject());

        Optional<UserIdentity> found = userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.SAML,
                "https://IdP.Example.COM/saml",
                "saml-nameid-AbC-42"
        );
        assertTrue(found.isPresent());
        assertEquals(savedId, found.get().getId());
    }

    @Test
    void shouldFindIdentityByProviderIssuerAndSubjectWithUserEagerlyLoaded() {
        User user = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );
        UserIdentity saved = userIdentityRepository.saveAndFlush(
                new UserIdentity(
                        user,
                        IdentityProvider.OIDC,
                        "https://login.example.com/oidc",
                        "oidc-sub-2002"
                )
        );
        entityManager.clear();

        Optional<UserIdentity> result = userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "oidc-sub-2002"
        );
        assertTrue(result.isPresent());

        // Clear persistence context to verify @EntityGraph eagerly loaded the associated User.
        entityManager.clear();

        UserIdentity found = result.get();
        assertEquals(saved.getId(), found.getId());
        assertEquals(IdentityProvider.OIDC, found.getProvider());
        assertEquals("https://login.example.com/oidc", found.getIssuer());
        assertEquals("oidc-sub-2002", found.getSubject());
        assertEquals(user.getId(), found.getUser().getId());
        assertEquals(UserStatus.ACTIVE, found.getUser().getStatus());
    }

    @Test
    void shouldReturnEmptyWhenProviderDoesNotMatch() {
        User user = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );
        userIdentityRepository.saveAndFlush(
                new UserIdentity(
                        user,
                        IdentityProvider.OIDC,
                        "https://login.example.com/idp",
                        "ext-sub-3003"
                )
        );
        entityManager.clear();

        Optional<UserIdentity> result = userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.SAML,
                "https://login.example.com/idp",
                "ext-sub-3003"
        );

        assertTrue(result.isEmpty());
    }

    @Test
    void shouldReturnEmptyWhenIssuerDoesNotMatch() {
        User user = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );
        userIdentityRepository.saveAndFlush(
                new UserIdentity(
                        user,
                        IdentityProvider.OIDC,
                        "https://login.example.com/tenant-a",
                        "ext-sub-4004"
                )
        );
        entityManager.clear();

        Optional<UserIdentity> result = userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://login.example.com/tenant-b",
                "ext-sub-4004"
        );

        assertTrue(result.isEmpty());
    }

    @Test
    void shouldReturnEmptyWhenSubjectDoesNotMatch() {
        User user = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );
        userIdentityRepository.saveAndFlush(
                new UserIdentity(
                        user,
                        IdentityProvider.OIDC,
                        "https://login.example.com/oidc",
                        "ext-sub-5005"
                )
        );
        entityManager.clear();

        Optional<UserIdentity> result = userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://login.example.com/oidc",
                "ext-sub-different"
        );

        assertTrue(result.isEmpty());
    }

    @Test
    void shouldReturnEmptyForUnknownIdentity() {
        Optional<UserIdentity> result = userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://unknown-idp.example.com",
                "nonexistent-subject"
        );

        assertTrue(result.isEmpty());
    }

    @Test
    void shouldAllowMultipleDistinctIdentitiesForSameUser() {
        User user = userRepository.saveAndFlush(
                new User("Alice Johnson", "alice@example.com")
        );
        userIdentityRepository.saveAndFlush(
                new UserIdentity(
                        user,
                        IdentityProvider.OIDC,
                        "https://okta.example.com/oauth2",
                        "okta-sub-6006"
                )
        );
        userIdentityRepository.saveAndFlush(
                new UserIdentity(
                        user,
                        IdentityProvider.SAML,
                        "https://adfs.example.com/saml",
                        "adfs-nameid-6006"
                )
        );
        entityManager.clear();

        Optional<UserIdentity> oidc = userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.OIDC,
                "https://okta.example.com/oauth2",
                "okta-sub-6006"
        );
        Optional<UserIdentity> saml = userIdentityRepository.findByProviderAndIssuerAndSubject(
                IdentityProvider.SAML,
                "https://adfs.example.com/saml",
                "adfs-nameid-6006"
        );

        assertTrue(oidc.isPresent());
        assertTrue(saml.isPresent());
        assertEquals(user.getId(), oidc.get().getUser().getId());
        assertEquals(user.getId(), saml.get().getUser().getId());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldEnforceDatabaseUniqueConstraintForDuplicateExternalIdentity() {
        AtomicReference<Long> firstUserId = new AtomicReference<>();
        AtomicReference<Long> secondUserId = new AtomicReference<>();

        try {
            transactionTemplate.executeWithoutResult(status -> {
                User firstUser = userRepository.saveAndFlush(
                        new User("Alice First", "alice.first@example.com")
                );
                User secondUser = userRepository.saveAndFlush(
                        new User("Bob Second", "bob.second@example.com")
                );
                firstUserId.set(firstUser.getId());
                secondUserId.set(secondUser.getId());

                userIdentityRepository.saveAndFlush(
                        new UserIdentity(
                                firstUser,
                                IdentityProvider.OIDC,
                                "https://login.example.com/oidc",
                                "ext-sub-unique-99"
                        )
                );
            });

            // Attempt inserting the same (provider, issuer, subject) linked to a second user
            // with surrounding whitespace that trims to the identical key, verifying database
            // unique constraint uk_user_identity_provider_issuer_subject rejects the duplicate.
            assertThrows(
                    DataIntegrityViolationException.class,
                    () -> transactionTemplate.executeWithoutResult(status -> {
                        User secondUser = userRepository.findById(secondUserId.get()).orElseThrow();
                        userIdentityRepository.saveAndFlush(
                                new UserIdentity(
                                        secondUser,
                                        IdentityProvider.OIDC,
                                        "  https://login.example.com/oidc  ",
                                        "  ext-sub-unique-99  "
                                )
                        );
                    })
            );

            // Verify failed transaction rolled back cleanly and original identity remains linked to firstUser.
            transactionTemplate.executeWithoutResult(status -> {
                assertEquals(1L, userIdentityRepository.count());
                UserIdentity persisted = userIdentityRepository
                        .findByProviderAndIssuerAndSubject(
                                IdentityProvider.OIDC,
                                "https://login.example.com/oidc",
                                "ext-sub-unique-99"
                        )
                        .orElseThrow();
                assertEquals(firstUserId.get(), persisted.getUser().getId());
            });
        } finally {
            transactionTemplate.executeWithoutResult(status -> {
                userIdentityRepository.deleteAll();
                userRepository.deleteAll();
            });
        }
    }
}

