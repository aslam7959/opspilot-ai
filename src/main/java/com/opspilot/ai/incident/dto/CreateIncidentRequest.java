package com.opspilot.ai.incident.dto;

import com.opspilot.ai.incident.model.Severity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class CreateIncidentRequest {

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

    public CreateIncidentRequest(
            String title,
            String description,
            Severity severity,
            String assigneeName,
            String assigneeRole) {

        this.title = title;
        this.description = description;
        this.severity = severity;
        this.assigneeName = assigneeName;
        this.assigneeRole = assigneeRole;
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

    public String getAssigneeName() {
        return assigneeName;
    }

    public String getAssigneeRole() {
        return assigneeRole;
    }
}