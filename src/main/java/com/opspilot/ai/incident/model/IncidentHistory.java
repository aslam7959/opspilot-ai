package com.opspilot.ai.incident.model;

import com.opspilot.ai.organization.model.Organization;
import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;

import org.hibernate.annotations.Immutable;
import java.time.LocalDateTime;
import java.util.Objects;

@Entity
@Immutable
@Table(
        name = "incident_history",
        indexes = {
                @Index(
                        name = "idx_incident_history_timeline",
                        columnList = "incident_id, changed_at DESC, id DESC"
                ),
                @Index(
                        name = "idx_incident_history_organization",
                        columnList = "organization_id"
                )
        }
)
public class IncidentHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false, updatable = false)
    private Incident incident;

    @Column(name = "incident_id", insertable = false, updatable = false)
    private Long incidentId;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private Long organizationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, updatable = false, length = 30)
    private IncidentEventType eventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_status", updatable = false, length = 30)
    private IncidentStatus previousStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", updatable = false, length = 30)
    private IncidentStatus newStatus;

    @Column(name = "previous_assignee_name", updatable = false, length = 100)
    private String previousAssigneeName;

    @Column(name = "previous_assignee_role", updatable = false, length = 100)
    private String previousAssigneeRole;

    @Column(name = "new_assignee_name", updatable = false, length = 100)
    private String newAssigneeName;

    @Column(name = "new_assignee_role", updatable = false, length = 100)
    private String newAssigneeRole;

    @Column(name = "reason", updatable = false, length = 500)
    private String reason;

    @Column(name = "actor_name", nullable = false, updatable = false, length = 100)
    private String actorName;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_type", nullable = false, updatable = false, length = 20)
    private ActorType actorType;

    @CreationTimestamp
    @Column(name = "changed_at", nullable = false, updatable = false)
    private LocalDateTime changedAt;


    protected IncidentHistory() {
        // Required by JPA
    }

    private IncidentHistory(
            Incident incident,
            IncidentEventType eventType,
            IncidentStatus previousStatus,
            IncidentStatus newStatus,
            String previousAssigneeName,
            String previousAssigneeRole,
            String newAssigneeName,
            String newAssigneeRole,
            String reason,
            String actorName,
            ActorType actorType
    ) {
        this.incident = incident;
        this.organizationId = extractOrganizationId(incident);
        this.eventType = eventType;
        this.previousStatus = previousStatus;
        this.newStatus = newStatus;
        this.previousAssigneeName = previousAssigneeName;
        this.previousAssigneeRole = previousAssigneeRole;
        this.newAssigneeName = newAssigneeName;
        this.newAssigneeRole = newAssigneeRole;
        this.reason = reason;
        this.actorName = actorName;
        this.actorType = actorType;
    }

    private static Long extractOrganizationId(Incident incident) {
        Objects.requireNonNull(incident, "Incident cannot be null");

        Organization organization = incident.getOrganization();
        if (organization == null) {
            throw new IllegalStateException(
                    "Incident must belong to an organization before creating history"
            );
        }

        Long organizationId = organization.getId();
        if (organizationId == null || organizationId <= 0) {
            throw new IllegalStateException(
                    "Incident organization must have a valid persisted ID before creating history"
            );
        }

        return organizationId;
    }

    public static IncidentHistory forCreation(
            Incident incident,
            String actorName,
            ActorType actorType
    ) {

        Objects.requireNonNull(incident, "Incident cannot be null");
        Objects.requireNonNull(actorType, "Actor type cannot be null");

        if (actorName == null || actorName.isBlank()) {
            throw new IllegalArgumentException("Actor name cannot be blank");
        }
        actorName = actorName.trim();
        return new IncidentHistory(
                incident,
                IncidentEventType.CREATED,
                null,
                IncidentStatus.REPORTED,
                null,
                null,
                incident.getAssigneeName(),
                incident.getAssigneeRole(),
                null,
                actorName,
                actorType
        );
    }


    public static IncidentHistory forStatusChange(
            Incident incident,
            IncidentStatus previousStatus,
            IncidentStatus newStatus,
            String actorName,
            ActorType actorType
    ) {
        return forStatusChange(
                incident,
                previousStatus,
                newStatus,
                null,
                actorName,
                actorType
        );
    }

    public static IncidentHistory forStatusChange(
            Incident incident,
            IncidentStatus previousStatus,
            IncidentStatus newStatus,
            String reason,
            String actorName,
            ActorType actorType
    ) {
        Objects.requireNonNull(incident, "Incident cannot be null");
        Objects.requireNonNull(previousStatus, "Previous status cannot be null");
        Objects.requireNonNull(newStatus, "New status cannot be null");
        Objects.requireNonNull(actorType, "Actor type cannot be null");

        if (actorName == null || actorName.isBlank()) {
            throw new IllegalArgumentException("Actor name cannot be blank");
        }

        if (previousStatus == newStatus) {
            throw new IllegalArgumentException(
                    "Previous and new status cannot be the same"
            );
        }

        actorName = actorName.trim();

        if (reason != null) {
            reason = reason.isBlank() ? null : reason.trim();
        }

        return new IncidentHistory(
                incident,
                IncidentEventType.STATUS_CHANGED,
                previousStatus,
                newStatus,
                null,
                null,
                null,
                null,
                reason,
                actorName,
                actorType
        );
    }

    public static IncidentHistory forReopen(
            Incident incident,
            String reason,
            String actorName,
            ActorType actorType
    ) {
        Objects.requireNonNull(incident, "Incident cannot be null");
        Objects.requireNonNull(actorType, "Actor type cannot be null");
        if (incident.getStatus() != IncidentStatus.INVESTIGATING) {
            throw new IllegalArgumentException(
                    "Incident must be in INVESTIGATING status after reopening"
            );
        }

        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Reopen reason cannot be blank");
        }

        if (actorName == null || actorName.isBlank()) {
            throw new IllegalArgumentException("Actor name cannot be blank");
        }

        reason = reason.trim();
        actorName = actorName.trim();

        return new IncidentHistory(
                incident,
                IncidentEventType.REOPENED,
                IncidentStatus.RESOLVED,
                IncidentStatus.INVESTIGATING,
                null,
                null,
                null,
                null,
                reason,
                actorName,
                actorType
        );
    }

    public static IncidentHistory forAssignment(
            Incident incident,
            String assigneeName,
            String assigneeRole,
            String actorName,
            ActorType actorType
    ) {
        Objects.requireNonNull(incident, "Incident cannot be null");
        Objects.requireNonNull(actorType, "Actor type cannot be null");

        if (assigneeName == null || assigneeName.isBlank()) {
            throw new IllegalArgumentException("Assignee name cannot be blank");
        }

        if (assigneeRole == null || assigneeRole.isBlank()) {
            throw new IllegalArgumentException("Assignee role cannot be blank");
        }

        if (actorName == null || actorName.isBlank()) {
            throw new IllegalArgumentException("Actor name cannot be blank");
        }

        assigneeName = assigneeName.trim();
        assigneeRole = assigneeRole.trim();
        actorName = actorName.trim();

        return new IncidentHistory(
                incident,
                IncidentEventType.ASSIGNED,
                null,
                null,
                null,
                null,
                assigneeName,
                assigneeRole,
                null,
                actorName,
                actorType
        );
    }

    public static IncidentHistory forReassignment(
            Incident incident,
            String previousAssigneeName,
            String previousAssigneeRole,
            String newAssigneeName,
            String newAssigneeRole,
            String actorName,
            ActorType actorType
    ) {
        return forReassignment(
                incident,
                previousAssigneeName,
                previousAssigneeRole,
                newAssigneeName,
                newAssigneeRole,
                null,
                actorName,
                actorType
        );
    }

    public static IncidentHistory forReassignment(
            Incident incident,
            String previousAssigneeName,
            String previousAssigneeRole,
            String newAssigneeName,
            String newAssigneeRole,
            String reason,
            String actorName,
            ActorType actorType
    ) {
        Objects.requireNonNull(incident, "Incident cannot be null");
        Objects.requireNonNull(actorType, "Actor type cannot be null");

        if (previousAssigneeName == null || previousAssigneeName.isBlank()
                || previousAssigneeRole == null || previousAssigneeRole.isBlank()) {
            throw new IllegalArgumentException("Previous assignee details are required");
        }

        if (newAssigneeName == null || newAssigneeName.isBlank()
                || newAssigneeRole == null || newAssigneeRole.isBlank()) {
            throw new IllegalArgumentException("New assignee details are required");
        }

        if (actorName == null || actorName.isBlank()) {
            throw new IllegalArgumentException("Actor name cannot be blank");
        }

        previousAssigneeName = previousAssigneeName.trim();
        previousAssigneeRole = previousAssigneeRole.trim();
        newAssigneeName = newAssigneeName.trim();
        newAssigneeRole = newAssigneeRole.trim();
        actorName = actorName.trim();

        if (previousAssigneeName.equals(newAssigneeName)
                && previousAssigneeRole.equals(newAssigneeRole)) {
            throw new IllegalArgumentException(
                    "Cannot reassign incident to the same assignee"
            );
        }

        if (reason != null) {
            reason = reason.isBlank() ? null : reason.trim();
        }

        return new IncidentHistory(
                incident,
                IncidentEventType.REASSIGNED,
                null,
                null,
                previousAssigneeName,
                previousAssigneeRole,
                newAssigneeName,
                newAssigneeRole,
                reason,
                actorName,
                actorType
        );
    }

    public Long getId() {
        return id;
    }

    public Incident getIncident() {
        return incident;
    }

    public Long getIncidentId() {
        if (this.incidentId != null) {
            return this.incidentId;
        }
        return this.incident != null ? this.incident.getId() : null;
    }

    public Long getOrganizationId() {
        return organizationId;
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

    public String getPreviousAssigneeRole() {
        return previousAssigneeRole;
    }

    public String getNewAssigneeName() {
        return newAssigneeName;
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

    public static IncidentHistory forArchival(
            Incident incident,
            String actorName,
            ActorType actorType
    ) {
        Objects.requireNonNull(incident, "Incident cannot be null");
        Objects.requireNonNull(actorType, "Actor type cannot be null");

        if (incident.getArchivedAt() == null) {
            throw new IllegalArgumentException(
                    "Incident must be archived before creating archival history"
            );
        }

        if (actorName == null || actorName.isBlank()) {
            throw new IllegalArgumentException("Actor name cannot be blank");
        }

        return new IncidentHistory(
                incident,
                IncidentEventType.ARCHIVED,
                null,
                null,
                null,
                null,
                null,
                null,
                "Incident archived",
                actorName.trim(),
                actorType
        );
    }
}
