package com.opspilot.ai.user.model;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.time.LocalDateTime;
import com.opspilot.ai.user.validation.EmailNormalizer;

@Entity
@Table(
        name = "users",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_users_email",
                        columnNames = "email"
                )
        }
)
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "display_name", nullable = false, length = 150)
    private String displayName;

    @Column(name = "email", nullable = false, length = 254)
    private String email;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status = UserStatus.ACTIVE;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected User() {
        // Required by JPA
    }

    public User(String displayName, String email) {
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException(
                    "User display name cannot be blank"
            );
        }

        String normalizedDisplayName = displayName.trim();

        if (normalizedDisplayName.length() > 150) {
            throw new IllegalArgumentException(
                    "User display name cannot exceed 150 characters"
            );
        }

        this.displayName = normalizedDisplayName;
        this.email = EmailNormalizer.normalizeAndValidate(email);
    }



    public Long getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getEmail() {
        return email;
    }

    public Instant getEmailVerifiedAt() {
        return emailVerifiedAt;
    }

    public UserStatus getStatus() {
        return status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }



    public void verifyEmail() {

        if (this.status != UserStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Email operations are allowed only for active users"
            );
        }

        if (this.emailVerifiedAt != null) {
            return;
        }

        this.emailVerifiedAt = Instant.now();
    }


    public void changeEmail(String newEmail) {
        if (this.status != UserStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Email operations are allowed only for active users"
            );
        }

        String normalizedEmail =
                EmailNormalizer.normalizeAndValidate(newEmail);

        if (this.email.equals(normalizedEmail)) {
            return;
        }

        this.email = normalizedEmail;
        this.emailVerifiedAt = null;
    }

    public void suspend() {
        if (this.status != UserStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Only active users can be suspended"
            );
        }

        this.status = UserStatus.SUSPENDED;
    }

    public void reactivate() {
        if (this.status != UserStatus.SUSPENDED) {
            throw new IllegalStateException(
                    "Only suspended users can be reactivated"
            );
        }

        this.status = UserStatus.ACTIVE;
    }


    public void deactivate() {
        if (this.status == UserStatus.DEACTIVATED) {
            throw new IllegalStateException(
                    "User is already deactivated"
            );
        }

        this.status = UserStatus.DEACTIVATED;
    }
}