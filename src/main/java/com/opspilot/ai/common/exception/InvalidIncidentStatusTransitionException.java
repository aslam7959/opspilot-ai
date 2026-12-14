package com.opspilot.ai.common.exception;

import com.opspilot.ai.incident.model.IncidentStatus;

/**
 * Thrown when an operation attempts an invalid incident lifecycle state change,
 * such as an unsupported status transition, reopening a non-resolved incident,
 * or mutating a closed incident.
 *
 * <p>Extends {@link IllegalStateException} to remain backward-compatible with
 * callers and tests that expect a standard Java illegal-state exception while
 * enabling dedicated HTTP 409 Conflict mapping at the API boundary.</p>
 */
public class InvalidIncidentStatusTransitionException extends IllegalStateException {

    public InvalidIncidentStatusTransitionException(String message) {
        super(message);
    }

    public InvalidIncidentStatusTransitionException(
            IncidentStatus currentStatus,
            IncidentStatus targetStatus) {
        super("Invalid incident status transition: " + currentStatus + " -> " + targetStatus);
    }
}
