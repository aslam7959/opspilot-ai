package com.opspilot.ai.security.model;

import com.opspilot.ai.user.model.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

@Entity
@Table(name = "local_credentials")
public class LocalCredential {

    private static final int MAX_PASSWORD_HASH_LENGTH = 255;

    @Id
    @Column(name = "user_id")
    private Long userId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(name = "password_hash", nullable = false, length = MAX_PASSWORD_HASH_LENGTH)
    private String passwordHash;

    @Column(name = "password_updated_at", nullable = false)
    private Instant passwordUpdatedAt;

    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword;

    @Column(name = "failed_login_attempts", nullable = false)
    private int failedLoginAttempts;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected LocalCredential() {
        // Required by JPA
    }

    public LocalCredential(User user, String passwordHash) {
        this(user, passwordHash, false, Instant.now());
    }

    public LocalCredential(
            User user,
            String passwordHash,
            boolean mustChangePassword
    ) {
        this(user, passwordHash, mustChangePassword, Instant.now());
    }

    public LocalCredential(
            User user,
            String passwordHash,
            boolean mustChangePassword,
            Instant passwordUpdatedAt
    ) {
        if (user == null) {
            throw new IllegalArgumentException("User cannot be null");
        }
        if (passwordUpdatedAt == null) {
            throw new IllegalArgumentException(
                    "Password updated timestamp cannot be null"
            );
        }

        this.user = user;
        this.userId = user.getId();
        this.passwordHash = validatePasswordHash(passwordHash);
        this.passwordUpdatedAt = passwordUpdatedAt;
        this.mustChangePassword = mustChangePassword;
        this.failedLoginAttempts = 0;
        this.lockedUntil = null;
    }

    private static String validatePasswordHash(String passwordHash) {
        if (passwordHash == null || passwordHash.isBlank()) {
            throw new IllegalArgumentException("Password hash cannot be blank");
        }
        if (passwordHash.length() > MAX_PASSWORD_HASH_LENGTH) {
            throw new IllegalArgumentException(
                    "Password hash cannot exceed 255 characters"
            );
        }
        return passwordHash;
    }

    public void recordFailedLoginAttempt() {
        if (this.failedLoginAttempts < Integer.MAX_VALUE) {
            this.failedLoginAttempts++;
        }
    }

    public void resetFailedLoginAttempts() {
        this.failedLoginAttempts = 0;
    }

    public void lockUntil(Instant lockedUntil) {
        if (lockedUntil == null) {
            throw new IllegalArgumentException(
                    "Lock expiration timestamp cannot be null"
            );
        }
        this.lockedUntil = lockedUntil;
    }

    public void unlock() {
        this.lockedUntil = null;
        this.failedLoginAttempts = 0;
    }

    public boolean isLocked(Instant now) {
        if (now == null) {
            throw new IllegalArgumentException("Current timestamp cannot be null");
        }
        return this.lockedUntil != null && this.lockedUntil.isAfter(now);
    }

    public void replacePassword(String newPasswordHash) {
        replacePassword(newPasswordHash, false, Instant.now());
    }

    public void replacePassword(String newPasswordHash, Instant changedAt) {
        replacePassword(newPasswordHash, false, changedAt);
    }

    public void replacePassword(
            String newPasswordHash,
            boolean mustChangePassword,
            Instant changedAt
    ) {
        String validatedHash = validatePasswordHash(newPasswordHash);
        if (changedAt == null) {
            throw new IllegalArgumentException(
                    "Password updated timestamp cannot be null"
            );
        }

        this.passwordHash = validatedHash;
        this.passwordUpdatedAt = changedAt;
        this.mustChangePassword = mustChangePassword;
        this.failedLoginAttempts = 0;
        this.lockedUntil = null;
    }

    public void upgradePasswordHash(String upgradedPasswordHash) {
        this.passwordHash = validatePasswordHash(upgradedPasswordHash);
    }

    public Long getUserId() {
        return userId;
    }

    public User getUser() {
        return user;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public Instant getPasswordUpdatedAt() {
        return passwordUpdatedAt;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    public int getFailedLoginAttempts() {
        return failedLoginAttempts;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    @Override
    public String toString() {
        return "LocalCredential{"
                + "userId=" + userId
                + ", mustChangePassword=" + mustChangePassword
                + ", failedLoginAttempts=" + failedLoginAttempts
                + ", lockedUntil=" + lockedUntil
                + ", version=" + version
                + '}';
    }
}

