package com.opspilot.ai.support;

import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;
import com.opspilot.ai.organization.model.Organization;
import com.opspilot.ai.organization.model.OrganizationStatus;
import org.springframework.test.util.ReflectionTestUtils;

public final class TestFixtures {

    public static final Long DEFAULT_ORGANIZATION_ID = 1L;
    public static final String DEFAULT_ORGANIZATION_NAME = "OpsPilot Test Org";

    private TestFixtures() {
        // Utility class
    }

    public static Organization defaultOrganization() {
        return organizationWithId(DEFAULT_ORGANIZATION_ID, DEFAULT_ORGANIZATION_NAME);
    }

    public static Organization organizationWithId(Long id, String name) {
        Organization organization = new Organization(name);
        ReflectionTestUtils.setField(organization, "id", id);
        return organization;
    }

    public static Organization organizationWithStatus(
            Long id,
            String name,
            OrganizationStatus status
    ) {
        Organization organization = organizationWithId(id, name);
        ReflectionTestUtils.setField(organization, "status", status);
        return organization;
    }

    public static Incident incident(
            String title,
            Severity severity,
            IncidentStatus status,
            Organization organization
    ) {
        return new Incident(
                title,
                "Description for " + title,
                severity,
                status,
                "Aslam",
                "Backend Engineer",
                organization
        );
    }
}

