package com.opspilot.ai.common.exception;

public class IncidentCommentNotFoundException extends RuntimeException {

    public IncidentCommentNotFoundException(Long commentId) {
        super("Incident comment not found with ID: " + commentId);
    }
}

