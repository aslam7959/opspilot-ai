
package com.opspilot.ai.organization.service;

import com.opspilot.ai.organization.model.MembershipStatus;
import com.opspilot.ai.organization.model.Organization;
import com.opspilot.ai.organization.model.OrganizationMembership;
import com.opspilot.ai.organization.model.OrganizationStatus;
import com.opspilot.ai.organization.repository.OrganizationMembershipRepository;
import com.opspilot.ai.user.model.User;
import com.opspilot.ai.user.model.UserStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrganizationAccessService {

    private final OrganizationMembershipRepository organizationMembershipRepository;

    public OrganizationAccessService(
            OrganizationMembershipRepository organizationMembershipRepository
    ) {
        this.organizationMembershipRepository = organizationMembershipRepository;
    }

    @Transactional(readOnly = true)
    public Organization validateActiveMembership(
            Long userId,
            Long organizationId
    ) {
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException("Invalid user ID");
        }

        if (organizationId == null || organizationId <= 0) {
            throw new IllegalArgumentException("Invalid organization ID");
        }

        OrganizationMembership membership =
                organizationMembershipRepository
                        .findByUser_IdAndOrganization_IdAndStatus(
                                userId,
                                organizationId,
                                MembershipStatus.ACTIVE
                        )
                        .orElseThrow(() -> new AccessDeniedException(
                                "User does not have an active membership in this organization"
                        ));

        if (membership.getStatus() != MembershipStatus.ACTIVE) {
            throw new AccessDeniedException(
                    "Organization membership is not active"
            );
        }

        User user = membership.getUser();
        if (user == null || user.getStatus() != UserStatus.ACTIVE) {
            throw new AccessDeniedException(
                    "User account is not active"
            );
        }

        Organization organization = membership.getOrganization();
        if (organization == null || organization.getStatus() != OrganizationStatus.ACTIVE) {
            throw new AccessDeniedException(
                    "Organization is not active"
            );
        }

        return organization;
    }
}