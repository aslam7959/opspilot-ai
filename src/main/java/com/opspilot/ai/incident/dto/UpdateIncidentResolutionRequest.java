package com.opspilot.ai.incident.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public class UpdateIncidentResolutionRequest {

    @NotNull(message = "Incident version is required")
    @PositiveOrZero(message = "Incident version cannot be negative")
    private Long expectedVersion;

    @Size(max = 5000, message = "Root cause summary cannot exceed 5000 characters")
    private String rootCauseSummary;

    @Size(max = 5000, message = "Resolution summary cannot exceed 5000 characters")
    private String resolutionSummary;

    public Long getExpectedVersion() {
        return expectedVersion;
    }

    public void setExpectedVersion(Long expectedVersion) {
        this.expectedVersion = expectedVersion;
    }

    public String getRootCauseSummary() {
        return rootCauseSummary;
    }

    public void setRootCauseSummary(String rootCauseSummary) {
        this.rootCauseSummary = rootCauseSummary;
    }

    public String getResolutionSummary() {
        return resolutionSummary;
    }

    public void setResolutionSummary(String resolutionSummary) {
        this.resolutionSummary = resolutionSummary;
    }

    @AssertTrue(message = "At least one of rootCauseSummary or resolutionSummary must be provided")
    public boolean isAtLeastOneSummaryProvided() {
        return hasNonBlankText(rootCauseSummary) || hasNonBlankText(resolutionSummary);
    }

    private boolean hasNonBlankText(String value) {
        return value != null && !value.isBlank();
    }
}

