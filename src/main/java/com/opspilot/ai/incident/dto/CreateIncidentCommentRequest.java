package com.opspilot.ai.incident.dto;

import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.CommentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request DTO for creating an incident comment.
 *
 * <p>Note: {@code authorName} and {@code authorType} are retained temporarily for
 * compatibility with existing workflow DTOs until the security track derives
 * trusted actor identity from {@code SecurityContext}. They must not be treated
 * as authenticated identity.</p>
 */
public class CreateIncidentCommentRequest {

    @NotBlank(message = "Comment body is required")
    @Size(max = 5000, message = "Comment body cannot exceed 5000 characters")
    private String body;

    private CommentType commentType;

    @NotBlank(message = "Author name is required")
    @Size(max = 100, message = "Author name cannot exceed 100 characters")
    private String authorName;

    @NotNull(message = "Author type is required")
    private ActorType authorType;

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

    public String getAuthorName() {
        return authorName;
    }

    public void setAuthorName(String authorName) {
        this.authorName = authorName;
    }

    public ActorType getAuthorType() {
        return authorType;
    }

    public void setAuthorType(ActorType authorType) {
        this.authorType = authorType;
    }
}

