package com.opspilot.ai.user.model;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(
        name = "user_identities",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_user_identity_provider_issuer_subject",
                        columnNames = {"provider", "issuer", "subject"}
                )
        },
        indexes = {
                @Index(
                        name = "idx_user_identity_user",
                        columnList = "user_id"
                )
        }
)
public class UserIdentity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "user_id",
            nullable = false,
            updatable = false
    )
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private IdentityProvider provider;

    @Column(nullable = false, length = 500, updatable = false)
    private String issuer;

    @Column(nullable = false, length = 255, updatable = false)
    private String subject;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected UserIdentity() {
        // Required by JPA
    }

    public UserIdentity(
            User user,
            IdentityProvider provider,
            String issuer,
            String subject
    ) {

        if (user == null) {
            throw new IllegalArgumentException("User cannot be null");
        }

        if (provider == null) {
            throw new IllegalArgumentException("Identity provider cannot be null");
        }

        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException("Issuer cannot be blank");
        }

        String normalizedIssuer = issuer.trim();

        if (normalizedIssuer.length() > 500) {
            throw new IllegalArgumentException(
                    "Issuer cannot exceed 500 characters"
            );
        }

        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("Subject cannot be blank");
        }

        String normalizedSubject = subject.trim();

        if (normalizedSubject.length() > 255) {
            throw new IllegalArgumentException(
                    "Subject cannot exceed 255 characters"
            );
        }

        this.user = user;
        this.provider = provider;
        this.issuer = normalizedIssuer;
        this.subject = normalizedSubject;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public IdentityProvider getProvider() {
        return provider;
    }

    public String getIssuer() {
        return issuer;
    }

    public String getSubject() {
        return subject;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}