package com.opspilot.ai.incident.dto;

import com.opspilot.ai.incident.model.CommentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public class UpdateIncidentCommentRequest {

    @NotNull(message = "Comment version is required")
    @PositiveOrZero(message = "Comment version cannot be negative")
    private Long expectedVersion;

    @NotBlank(message = "Comment body is required")
    @Size(max = 5000, message = "Comment body cannot exceed 5000 characters")
    private String body;

    private CommentType commentType;

    public Long getExpectedVersion() {
        return expectedVersion;
    }

    public void setExpectedVersion(Long expectedVersion) {
        this.expectedVersion = expectedVersion;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public CommentType getCommentType() {
        return commentType;
    }

    public void setCommentType(CommentType commentType) {
        this.commentType = commentType;
    }
}

