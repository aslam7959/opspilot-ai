package com.opspilot.ai.incident.model;

import com.opspilot.ai.organization.model.Organization;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.Objects;

@Entity
@Table(
        name = "incident_comments",
        indexes = {
                @Index(
                        name = "idx_incident_comments_incident_timeline",
                        columnList = "incident_id, created_at ASC, id ASC"
                ),
                @Index(
                        name = "idx_incident_comments_organization",
                        columnList = "organization_id"
                )
        }
)
public class IncidentComment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false, updatable = false)
    private Incident incident;

    @Column(name = "incident_id", insertable = false, updatable = false)
    private Long incidentId;

    @Column(name = "organization_id", nullable = false, updatable = false)
    private Long organizationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "comment_type", nullable = false, length = 30)
    private CommentType commentType;

    @Column(name = "body", nullable = false, columnDefinition = "TEXT")
    private String body;

    @Column(name = "author_name", nullable = false, updatable = false, length = 100)
    private String authorName;

    @Enumerated(EnumType.STRING)
    @Column(name = "author_type", nullable = false, updatable = false, length = 20)
    private ActorType authorType;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected IncidentComment() {
        // Required by JPA
    }

    public IncidentComment(
            Incident incident,
            CommentType commentType,
            String body,
            String authorName,
            ActorType authorType
    ) {
        Objects.requireNonNull(incident, "Incident cannot be null");
        Objects.requireNonNull(commentType, "Comment type cannot be null");
        Objects.requireNonNull(authorType, "Author type cannot be null");

        if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("Comment body cannot be blank");
        }

        if (authorName == null || authorName.isBlank()) {
            throw new IllegalArgumentException("Author name cannot be blank");
        }

        this.incident = incident;
        this.organizationId = extractOrganizationId(incident);
        this.commentType = commentType;
        this.body = body.trim();
        this.authorName = authorName.trim();
        this.authorType = authorType;
    }

    private static Long extractOrganizationId(Incident incident) {
        Organization organization = incident.getOrganization();
        if (organization == null) {
            throw new IllegalStateException(
                    "Incident must belong to an organization before creating a comment"
            );
        }

        Long organizationId = organization.getId();
        if (organizationId == null || organizationId <= 0) {
            throw new IllegalStateException(
                    "Incident organization must have a valid persisted ID before creating a comment"
            );
        }

        return organizationId;
    }

    public void updateContent(String body, CommentType commentType) {
        if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("Comment body cannot be blank");
        }

        this.body = body.trim();
        if (commentType != null) {
            this.commentType = commentType;
        }
    }

    public Long getId() {
        return id;
    }

    public Long getVersion() {
        return version;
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

    public CommentType getCommentType() {
        return commentType;
    }

    public String getBody() {
        return body;
    }

    public String getAuthorName() {
        return authorName;
    }

    public ActorType getAuthorType() {
        return authorType;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}

