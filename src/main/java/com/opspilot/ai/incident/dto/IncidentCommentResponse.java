package com.opspilot.ai.incident.dto;

import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.CommentType;
import com.opspilot.ai.incident.model.IncidentComment;

import java.time.LocalDateTime;

public class IncidentCommentResponse {

    private Long id;
    private Long version;
    private Long incidentId;
    private CommentType commentType;
    private String body;
    private String authorName;
    private ActorType authorType;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public IncidentCommentResponse(IncidentComment comment) {
        this.id = comment.getId();
        this.version = comment.getVersion();
        this.incidentId = comment.getIncidentId();
        this.commentType = comment.getCommentType();
        this.body = comment.getBody();
        this.authorName = comment.getAuthorName();
        this.authorType = comment.getAuthorType();
        this.createdAt = comment.getCreatedAt();
        this.updatedAt = comment.getUpdatedAt();
    }

    public Long getId() {
        return id;
    }

    public Long getVersion() {
        return version;
    }

    public Long getIncidentId() {
        return incidentId;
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

