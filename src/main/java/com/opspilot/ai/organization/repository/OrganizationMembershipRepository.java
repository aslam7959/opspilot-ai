package com.opspilot.ai.organization.repository;

import com.opspilot.ai.organization.model.MembershipStatus;
import com.opspilot.ai.organization.model.OrganizationMembership;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OrganizationMembershipRepository
        extends JpaRepository<OrganizationMembership, Long> {

    @EntityGraph(attributePaths = {"user", "organization"})
    Optional<OrganizationMembership>
    findByUser_IdAndOrganization_IdAndStatus(
            Long userId,
            Long organizationId,
            MembershipStatus status
    );
}