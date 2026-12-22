package com.opspilot.ai.organization.model;

import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.model.UserStatus;
import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "organization_memberships",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_membership_user_organization",
                        columnNames = {"user_id", "organization_id"}
                ),
                @UniqueConstraint(
                        name = "uk_membership_id_organization",
                        columnNames = {"id", "organization_id"}
                )
        },
        indexes = {
                @Index(
                        name = "idx_memberships_organization_status",
                        columnList = "organization_id, status"
                ),
                @Index(
                        name = "idx_memberships_user_status",
                        columnList = "user_id, status"
                )
        }
)
public class OrganizationMembership {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false, updatable = false)
    private Organization organization;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MembershipStatus status = MembershipStatus.INVITED;

    @Column(name = "joined_at")
    private LocalDateTime joinedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected OrganizationMembership() {
        // Required by JPA
    }

    public OrganizationMembership(User user, Organization organization) {

        if (user == null) {
            throw new IllegalArgumentException("User cannot be null");
        }

        if (organization == null) {
            throw new IllegalArgumentException("Organization cannot be null");
        }

        this.user = user;
        this.organization = organization;
        this.status = MembershipStatus.INVITED;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public Organization getOrganization() {
        return organization;
    }

    public MembershipStatus getStatus() {
        return status;
    }

    public LocalDateTime getJoinedAt() {
        return joinedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void activate() {
        if (user.getStatus() !=
                UserStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Inactive or suspended users cannot activate membership"
            );
        }

        if (organization.getStatus() != OrganizationStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Membership cannot be activated for an inactive organization"
            );
        }

        if (status != MembershipStatus.INVITED
                && status != MembershipStatus.SUSPENDED) {
            throw new IllegalStateException(
                    "Only invited or suspended memberships can be activated"
            );
        }

        this.status = MembershipStatus.ACTIVE;

        if (this.joinedAt == null) {
            this.joinedAt = LocalDateTime.now();
        }
    }

    public void suspend() {
        if (status != MembershipStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Only active memberships can be suspended"
            );
        }

        this.status = MembershipStatus.SUSPENDED;
    }

    public void deactivate() {
        if (status == MembershipStatus.INACTIVE) {
            return;
        }

        this.status = MembershipStatus.INACTIVE;
    }
}