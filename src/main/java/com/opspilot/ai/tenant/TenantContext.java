package com.opspilot.ai.tenant;

public final class TenantContext {

    private static final ThreadLocal<Long> CURRENT_TENANT =
            new ThreadLocal<>();

    private TenantContext() {
        // Prevent object creation
    }

    public static void setCurrentOrganizationId(Long organizationId) {

        if (organizationId == null || organizationId <= 0) {
            throw new IllegalArgumentException(
                    "Invalid organization ID"
            );
        }

        CURRENT_TENANT.set(organizationId);
    }

    public static Long getCurrentOrganizationId() {
        return CURRENT_TENANT.get();
    }

    public static Long getRequiredOrganizationId() {

        Long organizationId = CURRENT_TENANT.get();

        if (organizationId == null) {
            throw new IllegalStateException(
                    "No active organization found in the current context"
            );
        }

        return organizationId;
    }

    public static void clear() {
        CURRENT_TENANT.remove();
    }
}