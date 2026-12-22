package com.opspilot.ai.incident.model;

import com.opspilot.ai.common.exception.InvalidIncidentStatusTransitionException;
import com.opspilot.ai.organization.model.Organization;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "incidents")
public class Incident
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @NotBlank(message = "Incident title cannot be blank")
    @Column(name = "title", nullable = false)
    private String title;

    @NotBlank(message = "Incident description cannot be blank")
    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @NotNull(message = "Incident severity is required")
    @Enumerated(EnumType.STRING)
    @Column(name = "severity", length = 10)
    private Severity severity;

    @NotNull(message = "Incident status is required")
    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private IncidentStatus status;

    @NotBlank(message = "Assignee name cannot be blank")
    @Column(name = "assignee_name")
    private String assigneeName;

    @NotBlank(message = "Assignee role cannot be blank")
    @Column(name = "assignee_role")
    private String assigneeRole;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "archived_at")
    private LocalDateTime archivedAt;

    @Column(name = "acknowledged_at")
    private LocalDateTime acknowledgedAt;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Column(name = "root_cause_summary", columnDefinition = "TEXT")
    private String rootCauseSummary;

    @Column(name = "resolution_summary", columnDefinition = "TEXT")
    private String resolutionSummary;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "organization_id",
            nullable = false,
            updatable = false
    )
    private Organization organization;

    protected Incident() {
    }

    public Incident(
            String title,
            String description,
            Severity severity,
            IncidentStatus status,
            String assigneeName,
            String assigneeRole,
            Organization organization
    ) {
        if (organization == null) {
            throw new IllegalArgumentException(
                    "Incident must belong to an organization"
            );
        }

        this.title = title;
        this.description = description;
        this.severity = severity;
        this.status = status;
        this.assigneeName = assigneeName;
        this.assigneeRole = assigneeRole;
        this.organization = organization;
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

    public Organization getOrganization() {
        return organization;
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





    public void transitionTo(IncidentStatus newStatus) {
        if (newStatus == null) {
            throw new IllegalArgumentException("New incident status cannot be null");
        }

        boolean isValidTransition = switch (this.status) {

            case REPORTED ->
                    newStatus == IncidentStatus.ACKNOWLEDGED ||
                            newStatus == IncidentStatus.INVESTIGATING;

            case ACKNOWLEDGED ->
                    newStatus == IncidentStatus.INVESTIGATING;

            case INVESTIGATING ->
                    newStatus == IncidentStatus.IN_PROGRESS;

            case IN_PROGRESS ->
                    newStatus == IncidentStatus.RESOLVED;

            case RESOLVED ->
                    newStatus == IncidentStatus.CLOSED;

            case CLOSED -> false;
        };

        if (!isValidTransition) {
            throw new InvalidIncidentStatusTransitionException(
                    this.status,
                    newStatus
            );
        }

        this.status = newStatus;

        if ((newStatus == IncidentStatus.ACKNOWLEDGED || newStatus == IncidentStatus.INVESTIGATING)
                && this.acknowledgedAt == null) {
            this.acknowledgedAt = LocalDateTime.now();
        } else if (newStatus == IncidentStatus.RESOLVED) {
            this.resolvedAt = LocalDateTime.now();
        } else if (newStatus == IncidentStatus.CLOSED && this.closedAt == null) {
            this.closedAt = LocalDateTime.now();
        }
    }

    public void reopen() {
        if (this.status != IncidentStatus.RESOLVED) {
            throw new InvalidIncidentStatusTransitionException(
                    "Only RESOLVED incidents can be reopened. Current status: " + this.status
            );
        }

        this.status = IncidentStatus.INVESTIGATING;
        this.resolvedAt = null;
    }

    public void updateResolution(String rootCauseSummary, String resolutionSummary) {
        String normalizedRootCause = normalizeOptionalText(rootCauseSummary);
        String normalizedResolution = normalizeOptionalText(resolutionSummary);

        if (normalizedRootCause == null && normalizedResolution == null) {
            throw new IllegalArgumentException(
                    "At least one of rootCauseSummary or resolutionSummary must be provided"
            );
        }

        if (normalizedRootCause != null) {
            this.rootCauseSummary = normalizedRootCause;
        }

        if (normalizedResolution != null) {
            this.resolutionSummary = normalizedResolution;
        }
    }

    private String normalizeOptionalText(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    public void reassign(String assigneeName, String assigneeRole) {
        if (this.status == IncidentStatus.CLOSED) {
            throw new InvalidIncidentStatusTransitionException(
                    "Cannot reassign a CLOSED incident"
            );
        }

        if (assigneeName == null || assigneeName.isBlank()) {
            throw new IllegalArgumentException("Assignee name cannot be blank");
        }

        if (assigneeRole == null || assigneeRole.isBlank()) {
            throw new IllegalArgumentException("Assignee role cannot be blank");
        }

        String trimmedName = assigneeName.trim();
        String trimmedRole = assigneeRole.trim();

        if (trimmedName.equals(this.assigneeName)
                && trimmedRole.equals(this.assigneeRole)) {
            return;
        }

        this.assigneeName = trimmedName;
        this.assigneeRole = trimmedRole;
    }

    public void archive() {
        if (this.archivedAt == null) {
            this.archivedAt = LocalDateTime.now();
        }
    }
}
