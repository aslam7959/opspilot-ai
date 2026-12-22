package com.opspilot.ai.incident.dto;

import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;

import java.time.LocalDateTime;

public class IncidentResponse {

    private Long id;
    private Long version;
    private String title;
    private String description;
    private Severity severity;
    private IncidentStatus status;
    private String assigneeName;
    private String assigneeRole;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime archivedAt;
    private LocalDateTime acknowledgedAt;
    private LocalDateTime resolvedAt;
    private LocalDateTime closedAt;
    private String rootCauseSummary;
    private String resolutionSummary;



    public IncidentResponse(Incident incident) {
        this.id = incident.getId();
        this.version = incident.getVersion();
        this.title = incident.getTitle();
        this.description = incident.getDescription();
        this.severity = incident.getSeverity();
        this.status = incident.getStatus();
        this.assigneeName = incident.getAssigneeName();
        this.assigneeRole = incident.getAssigneeRole();
        this.createdAt = incident.getCreatedAt();
        this.updatedAt = incident.getUpdatedAt();
        this.archivedAt = incident.getArchivedAt();
        this.acknowledgedAt = incident.getAcknowledgedAt();
        this.resolvedAt = incident.getResolvedAt();
        this.closedAt = incident.getClosedAt();
        this.rootCauseSummary = incident.getRootCauseSummary();
        this.resolutionSummary = incident.getResolutionSummary();
    }

    public Long getId() {
        return id;
    }

    public Long getVersion() {
        return version;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public Severity getSeverity() {
        return severity;
    }

    public IncidentStatus getStatus() {
        return status;
    }

    public String getAssigneeName() {
        return assigneeName;
    }

    public String getAssigneeRole() {
        return assigneeRole;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public LocalDateTime getArchivedAt() {
        return archivedAt;
    }

    public LocalDateTime getAcknowledgedAt() {
        return acknowledgedAt;
    }

    public LocalDateTime getResolvedAt() {
        return resolvedAt;
    }

    public LocalDateTime getClosedAt() {
        return closedAt;
    }

    public String getRootCauseSummary() {
        return rootCauseSummary;
    }

    public String getResolutionSummary() {
        return resolutionSummary;
    }
}