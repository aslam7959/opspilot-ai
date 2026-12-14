package com.opspilot.ai.incident.dto;

import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.IncidentStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public class ChangeIncidentStatusRequest {

    @NotNull(message = "Incident version is required")
    @PositiveOrZero(message = "Incident version cannot be negative")
    private Long expectedVersion;

    @NotNull(message = "New status is required")
    private IncidentStatus newStatus;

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

    public IncidentStatus getNewStatus() {
        return newStatus;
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


    public void setExpectedVersion(Long expectedVersion) {
        this.expectedVersion = expectedVersion;
    }

    public void setNewStatus(IncidentStatus newStatus) {
        this.newStatus = newStatus;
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
}