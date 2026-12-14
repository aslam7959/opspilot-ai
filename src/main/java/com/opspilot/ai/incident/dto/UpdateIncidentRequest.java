package com.opspilot.ai.incident.dto;

import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.Severity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public class UpdateIncidentRequest {
    @NotNull(message = "Incident version is required")
    @PositiveOrZero(message = "Incident version cannot be negative")
    private Long expectedVersion;

    @NotBlank(message = "Incident title is required")
    @Size(max = 255, message = "Incident title cannot exceed 255 characters")
    private String title;

    @NotBlank(message = "Incident description is required")
    @Size(max = 10000, message = "Incident description cannot exceed 10000 characters")
    private String description;

    @NotNull(message = "Incident severity is required")
    private Severity severity;

    @NotBlank(message = "Assignee name is required")
    @Size(max = 100, message = "Assignee name cannot exceed 100 characters")
    private String assigneeName;

    @NotBlank(message = "Assignee role is required")
    @Size(max = 100, message = "Assignee role cannot exceed 100 characters")
    private String assigneeRole;

    @Size(max = 500, message = "Reason cannot exceed 500 characters")
    private String reason;

    @NotBlank(message = "Actor name is required")
    @Size(max = 100, message = "Actor name cannot exceed 100 characters")
    private String actorName;

    @NotNull(message = "Actor type is required")
    private ActorType actorType;

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public Severity getSeverity() {
        return severity;
    }

    public String getAssigneeName() {
        return assigneeName;
    }

    public String getAssigneeRole() {
        return assigneeRole;
    }

    public Long getExpectedVersion() {
        return expectedVersion;
    }

    public void setExpectedVersion(Long expectedVersion) {
        this.expectedVersion = expectedVersion;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public void setSeverity(Severity severity) {
        this.severity = severity;
    }

    public void setAssigneeName(String assigneeName) {
        this.assigneeName = assigneeName;
    }

    public void setAssigneeRole(String assigneeRole) {
        this.assigneeRole = assigneeRole;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getActorName() {
        return actorName;
    }

    public void setActorName(String actorName) {
        this.actorName = actorName;
    }

    public ActorType getActorType() {
        return actorType;
    }

    public void setActorType(ActorType actorType) {
        this.actorType = actorType;
    }
}