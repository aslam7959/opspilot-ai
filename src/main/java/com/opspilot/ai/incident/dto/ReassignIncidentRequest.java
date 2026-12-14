package com.opspilot.ai.incident.dto;

import com.opspilot.ai.incident.model.ActorType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public class ReassignIncidentRequest
{
    @NotNull(message = "Incident version is required")
    @PositiveOrZero(message = "Incident version cannot be negative")
    private Long expectedVersion;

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

    public Long getExpectedVersion() {
        return expectedVersion;
    }

    public String getReason() {
        return reason;
    }

    public String getActorName() {
        return actorName;
    }

    public ActorType getActorType() {
        return actorType;
    }

    public String getAssigneeName() {
        return assigneeName;
    }

    public String getAssigneeRole() {
        return assigneeRole;
    }

    public void setExpectedVersion(Long expectedVersion) {
        this.expectedVersion = expectedVersion;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public void setActorName(String actorName) {
        this.actorName = actorName;
    }

    public void setActorType(ActorType actorType) {
        this.actorType = actorType;
    }

    public void setAssigneeName(String assigneeName) {
        this.assigneeName=assigneeName;
    }

    public void setAssigneeRole(String assigneeRole) {
        this.assigneeRole= assigneeRole;
    }
}
