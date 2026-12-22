package com.opspilot.ai.organization.service;

import com.opspilot.ai.organization.model.Organization;
import com.opspilot.ai.tenant.TenantContext;
import org.springframework.stereotype.Service;

@Service
public class OrganizationContextService {

    private final OrganizationAccessService organizationAccessService;

    public OrganizationContextService(
            OrganizationAccessService organizationAccessService
    ) {
        this.organizationAccessService = organizationAccessService;
    }

    public Organization activateOrganization(
            Long userId,
            Long organizationId
    ) {

        // 1. Validate the user's organization membership
        Organization organization =
                organizationAccessService.validateActiveMembership(
                        userId,
                        organizationId
                );

        // 2. Establish tenant context only after validation
        TenantContext.setCurrentOrganizationId(
                organization.getId()
        );

        return organization;
    }
}

