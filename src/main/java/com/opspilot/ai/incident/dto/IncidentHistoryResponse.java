package com.opspilot.ai.incident.dto;

import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.IncidentHistory;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.IncidentEventType;

import java.time.LocalDateTime;

public class IncidentHistoryResponse {

    private Long id;
    private Long incidentId;
    private IncidentEventType eventType;

    private IncidentStatus previousStatus;
    private IncidentStatus newStatus;

    private String previousAssigneeName;
    private String newAssigneeName;

    private String previousAssigneeRole;
    private String newAssigneeRole;

    private String reason;

    private String actorName;
    private ActorType actorType;

    private LocalDateTime changedAt;

    public IncidentHistoryResponse(IncidentHistory history) {
        this.id = history.getId();
        this.incidentId = history.getIncidentId();
        this.eventType = history.getEventType();

        this.previousStatus = history.getPreviousStatus();
        this.newStatus = history.getNewStatus();

        this.previousAssigneeName = history.getPreviousAssigneeName();
        this.newAssigneeName = history.getNewAssigneeName();

        this.previousAssigneeRole = history.getPreviousAssigneeRole();
        this.newAssigneeRole = history.getNewAssigneeRole();

        this.reason = history.getReason();

        this.actorName = history.getActorName();
        this.actorType = history.getActorType();

        this.changedAt = history.getChangedAt();
    }

    public Long getId() {
        return id;
    }

    public Long getIncidentId() {
        return incidentId;
    }

    public IncidentEventType getEventType() {
        return eventType;
    }

    public IncidentStatus getPreviousStatus() {
        return previousStatus;
    }

    public IncidentStatus getNewStatus() {
        return newStatus;
    }

    public String getPreviousAssigneeName() {
        return previousAssigneeName;
    }

    public String getNewAssigneeName() {
        return newAssigneeName;
    }

    public String getPreviousAssigneeRole() {
        return previousAssigneeRole;
    }

    public String getNewAssigneeRole() {
        return newAssigneeRole;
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

    public LocalDateTime getChangedAt() {
        return changedAt;
    }
}