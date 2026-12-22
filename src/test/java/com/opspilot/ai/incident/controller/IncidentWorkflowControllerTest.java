package com.opspilot.ai.incident.controller;

import com.opspilot.ai.common.exception.IncidentNotFoundException;
import com.opspilot.ai.common.exception.InvalidIncidentStatusTransitionException;
import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentHistory;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;
import com.opspilot.ai.incident.service.IncidentWorkflowService;
import com.opspilot.ai.support.TestFixtures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IncidentWorkflowController.class)
class IncidentWorkflowControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IncidentWorkflowService workflowService;

    // -------------------------------------------------------------------------
    // 1. Successful status transition
    // -------------------------------------------------------------------------

    @Test
    void shouldTransitionIncidentStatusSuccessfully() throws Exception {

        // Arrange
        Incident updatedIncident = new Incident(
                "Database Connection Failure",
                "Primary database connections exhausted",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );

        when(workflowService.transitionStatus(
                1L,
                0L,
                IncidentStatus.INVESTIGATING,
                "APM traces confirm DB pool saturation",
                "Aslam",
                ActorType.HUMAN
        )).thenReturn(updatedIncident);

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "newStatus": "INVESTIGATING",
                                    "reason": "APM traces confirm DB pool saturation",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Database Connection Failure"))
                .andExpect(jsonPath("$.description").value("Primary database connections exhausted"))
                .andExpect(jsonPath("$.severity").value("P1"))
                .andExpect(jsonPath("$.status").value("INVESTIGATING"))
                .andExpect(jsonPath("$.assigneeName").value("Aslam"))
                .andExpect(jsonPath("$.assigneeRole").value("Backend Engineer"))
                .andExpect(jsonPath("$.archivedAt").value(nullValue()));

        verify(workflowService).transitionStatus(
                1L,
                0L,
                IncidentStatus.INVESTIGATING,
                "APM traces confirm DB pool saturation",
                "Aslam",
                ActorType.HUMAN
        );
    }

    @Test
    void shouldTransitionIncidentStatusWhenOptionalReasonIsOmitted() throws Exception {

        // Arrange
        Incident updatedIncident = new Incident(
                "Cache Cluster Degradation",
                "Redis evictions elevated",
                Severity.P2,
                IncidentStatus.ACKNOWLEDGED,
                "Rahul",
                "SRE",
                TestFixtures.defaultOrganization()
        );

        when(workflowService.transitionStatus(
                2L,
                0L,
                IncidentStatus.ACKNOWLEDGED,
                null,
                "ops-triage-agent",
                ActorType.AI_AGENT
        )).thenReturn(updatedIncident);

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/2/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "newStatus": "ACKNOWLEDGED",
                                    "actorName": "ops-triage-agent",
                                    "actorType": "AI_AGENT",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Cache Cluster Degradation"))
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));

        verify(workflowService).transitionStatus(
                2L,
                0L,
                IncidentStatus.ACKNOWLEDGED,
                null,
                "ops-triage-agent",
                ActorType.AI_AGENT
        );
    }

    // -------------------------------------------------------------------------
    // 2. Invalid request validation (HTTP 400)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn400WhenNewStatusIsMissing() throws Exception {

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "reason": "Status missing",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.newStatus").isNotEmpty());

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenActorNameIsMissingOrBlank() throws Exception {

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "newStatus": "ACKNOWLEDGED",
                                    "reason": "Blank actor name",
                                    "actorName": "   ",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.actorName").isNotEmpty());

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenActorTypeIsMissing() throws Exception {

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "newStatus": "ACKNOWLEDGED",
                                    "reason": "Missing actor type",
                                    "actorName": "Aslam",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.actorType").isNotEmpty());

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenAllRequiredFieldsAreMissing() throws Exception {

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.newStatus").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.actorName").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.actorType").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.expectedVersion").isNotEmpty());

        verifyNoInteractions(workflowService);
    }

    // -------------------------------------------------------------------------
    // 3. Missing incident (HTTP 404)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn404WhenIncidentDoesNotExist() throws Exception {

        // Arrange
        when(workflowService.transitionStatus(
                999L,
                0L,
                IncidentStatus.ACKNOWLEDGED,
                "Investigating alert",
                "Aslam",
                ActorType.HUMAN
        )).thenThrow(new IncidentNotFoundException(999L));

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/999/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "newStatus": "ACKNOWLEDGED",
                                    "reason": "Investigating alert",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Incident not found with ID: 999"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());
    }

    // -------------------------------------------------------------------------
    // 4. Invalid status transition (HTTP 409 Conflict)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn409ConflictWhenStatusTransitionIsInvalid() throws Exception {

        // Arrange
        when(workflowService.transitionStatus(
                1L,
                0L,
                IncidentStatus.CLOSED,
                "Attempted direct close",
                "Aslam",
                ActorType.HUMAN
        )).thenThrow(new InvalidIncidentStatusTransitionException(
                IncidentStatus.REPORTED,
                IncidentStatus.CLOSED
        ));

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "newStatus": "CLOSED",
                                    "reason": "Attempted direct close",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid incident status transition: REPORTED -> CLOSED"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());
    }

    // -------------------------------------------------------------------------
    // 5. Malformed JSON & invalid enum body (HTTP 400)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn400WhenRequestBodyHasMalformedJson() throws Exception {

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"newStatus\": \"INVESTIGATING\" "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid request payload. Please verify the JSON syntax and field values."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(content().string(not(containsString("Jackson"))))
                .andExpect(content().string(not(containsString("JsonParseException"))));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenRequestBodyHasInvalidEnumValue() throws Exception {

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "newStatus": "INVALID_STATUS",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid request payload. Please verify the JSON syntax and field values."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(content().string(not(containsString("com.opspilot"))));

        verifyNoInteractions(workflowService);
    }

    // =========================================================================
    // POST /api/incidents/{id}/reopen
    // =========================================================================

    // -------------------------------------------------------------------------
    // 6. Successful incident reopen (HTTP 200)
    // -------------------------------------------------------------------------

    @Test
    void shouldReopenResolvedIncidentSuccessfully() throws Exception {

        // Arrange
        LocalDateTime createdAt = LocalDateTime.of(2026, 4, 10, 9, 30, 15);
        LocalDateTime updatedAt = LocalDateTime.of(2026, 4, 10, 11, 45, 30);

        Incident reopenedIncident = new Incident(
                "Payment Gateway Timeout",
                "Checkout API timing out under load",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(reopenedIncident, "id", 10L);
        ReflectionTestUtils.setField(reopenedIncident, "version", 2L);
        ReflectionTestUtils.setField(reopenedIncident, "createdAt", createdAt);
        ReflectionTestUtils.setField(reopenedIncident, "updatedAt", updatedAt);

        when(workflowService.reopenIncident(
                10L,
                1L,
                "Error rate spiked again after hotfix deployment",
                "Priya",
                ActorType.HUMAN
        )).thenReturn(reopenedIncident);

        // Act & Assert
        mockMvc.perform(post("/api/incidents/10/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "reason": "Error rate spiked again after hotfix deployment",
                                    "actorName": "Priya",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 1
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.title").value("Payment Gateway Timeout"))
                .andExpect(jsonPath("$.description").value("Checkout API timing out under load"))
                .andExpect(jsonPath("$.severity").value("P1"))
                .andExpect(jsonPath("$.status").value("INVESTIGATING"))
                .andExpect(jsonPath("$.assigneeName").value("Aslam"))
                .andExpect(jsonPath("$.assigneeRole").value("Backend Engineer"))
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.createdAt").value("2026-04-10T09:30:15"))
                .andExpect(jsonPath("$.updatedAt").value("2026-04-10T11:45:30"))
                .andExpect(jsonPath("$.archivedAt").value(nullValue()));

        verify(workflowService).reopenIncident(
                10L,
                1L,
                "Error rate spiked again after hotfix deployment",
                "Priya",
                ActorType.HUMAN
        );
    }

    // -------------------------------------------------------------------------
    // 7. Reopen request validation (HTTP 400)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn400WhenReopenReasonIsMissing() throws Exception {

        // Act & Assert
        mockMvc.perform(post("/api/incidents/10/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "actorName": "Priya",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 1
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.reason").isNotEmpty());

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReopenReasonIsBlank() throws Exception {

        // Act & Assert
        mockMvc.perform(post("/api/incidents/10/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "reason": "   ",
                                    "actorName": "Priya",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 1
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.reason").isNotEmpty());

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReopenActorNameIsMissing() throws Exception {

        // Act & Assert
        mockMvc.perform(post("/api/incidents/10/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "reason": "Regression observed in production",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 1
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.actorName").isNotEmpty());

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReopenActorTypeIsMissing() throws Exception {

        // Act & Assert
        mockMvc.perform(post("/api/incidents/10/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "reason": "Regression observed in production",
                                    "actorName": "Priya",
                                    "expectedVersion": 1
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.actorType").isNotEmpty());

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReopenFieldsExceedMaxLength() throws Exception {

        // Arrange
        String oversizedReason = "R".repeat(501);
        String oversizedActorName = "A".repeat(101);
        String payload = """
                {
                    "reason": "%s",
                    "actorName": "%s",
                    "actorType": "HUMAN",
                    "expectedVersion": 1
                }
                """.formatted(oversizedReason, oversizedActorName);

        // Act & Assert
        mockMvc.perform(post("/api/incidents/10/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.reason").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.actorName").isNotEmpty());

        verifyNoInteractions(workflowService);
    }

    // -------------------------------------------------------------------------
    // 8. Nonexistent and archived incident reopen rejection (HTTP 404)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn404WhenReopeningNonexistentIncident() throws Exception {

        // Arrange
        when(workflowService.reopenIncident(
                999L,
                0L,
                "Customer reports issue still active",
                "Priya",
                ActorType.HUMAN
        )).thenThrow(new IncidentNotFoundException(999L));

        // Act & Assert
        mockMvc.perform(post("/api/incidents/999/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "reason": "Customer reports issue still active",
                                    "actorName": "Priya",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Incident not found with ID: 999"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verify(workflowService).reopenIncident(
                999L,
                0L,
                "Customer reports issue still active",
                "Priya",
                ActorType.HUMAN
        );
    }

    @Test
    void shouldReturn404WhenReopeningArchivedIncident() throws Exception {

        // Arrange — IncidentWorkflowService.findActiveIncidentById rejects archived
        // incidents with IncidentNotFoundException so archived records cannot be reopened.
        when(workflowService.reopenIncident(
                42L,
                0L,
                "Attempt to reopen archived incident",
                "Priya",
                ActorType.HUMAN
        )).thenThrow(new IncidentNotFoundException(42L));

        // Act & Assert
        mockMvc.perform(post("/api/incidents/42/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "reason": "Attempt to reopen archived incident",
                                    "actorName": "Priya",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Incident not found with ID: 42"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verify(workflowService).reopenIncident(
                42L,
                0L,
                "Attempt to reopen archived incident",
                "Priya",
                ActorType.HUMAN
        );
    }

    // -------------------------------------------------------------------------
    // 9. Invalid reopening state (HTTP 409 Conflict)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn409ConflictWhenReopeningIncidentInInvalidState() throws Exception {

        // Arrange
        when(workflowService.reopenIncident(
                10L,
                0L,
                "Attempt to reopen non-resolved incident",
                "Priya",
                ActorType.HUMAN
        )).thenThrow(new InvalidIncidentStatusTransitionException(
                "Only RESOLVED incidents can be reopened. Current status: REPORTED"
        ));

        // Act & Assert
        mockMvc.perform(post("/api/incidents/10/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "reason": "Attempt to reopen non-resolved incident",
                                    "actorName": "Priya",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message")
                        .value("Only RESOLVED incidents can be reopened. Current status: REPORTED"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verify(workflowService).reopenIncident(
                10L,
                0L,
                "Attempt to reopen non-resolved incident",
                "Priya",
                ActorType.HUMAN
        );
    }

    // -------------------------------------------------------------------------
    // 10. Malformed JSON & invalid enum body on reopen (HTTP 400)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn400WhenReopenRequestBodyHasMalformedJson() throws Exception {

        // Act & Assert
        mockMvc.perform(post("/api/incidents/10/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"reason\": \"Regression detected\" "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid request payload. Please verify the JSON syntax and field values."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(content().string(not(containsString("Jackson"))))
                .andExpect(content().string(not(containsString("JsonParseException"))));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReopenRequestBodyHasInvalidActorType() throws Exception {

        // Act & Assert
        mockMvc.perform(post("/api/incidents/10/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "reason": "Regression detected",
                                    "actorName": "Priya",
                                    "actorType": "INVALID_ACTOR",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid request payload. Please verify the JSON syntax and field values."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(content().string(not(containsString("com.opspilot"))));

        verifyNoInteractions(workflowService);
    }

    // =========================================================================
    // PATCH /api/incidents/{id}/assignee
    // =========================================================================

    // -------------------------------------------------------------------------
    // 11. Successful reassignment, optional reason & same-assignee no-op (HTTP 200)
    // -------------------------------------------------------------------------

    @Test
    void shouldReassignIncidentSuccessfully() throws Exception {

        // Arrange
        LocalDateTime createdAt = LocalDateTime.of(2026, 4, 10, 9, 30, 15);
        LocalDateTime updatedAt = LocalDateTime.of(2026, 4, 10, 12, 15, 45);

        Incident reassignedIncident = new Incident(
                "Cache Cluster Degradation",
                "Redis eviction rate elevated",
                Severity.P2,
                IncidentStatus.INVESTIGATING,
                "Priya",
                "Senior SRE",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(reassignedIncident, "id", 15L);
        ReflectionTestUtils.setField(reassignedIncident, "version", 3L);
        ReflectionTestUtils.setField(reassignedIncident, "createdAt", createdAt);
        ReflectionTestUtils.setField(reassignedIncident, "updatedAt", updatedAt);

        when(workflowService.reassignIncident(
                15L,
                2L,
                "Priya",
                "Senior SRE",
                "Shift handoff to on-call SRE",
                "Aslam",
                ActorType.HUMAN
        )).thenReturn(reassignedIncident);

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "Priya",
                                    "assigneeRole": "Senior SRE",
                                    "reason": "Shift handoff to on-call SRE",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 2
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(15))
                .andExpect(jsonPath("$.title").value("Cache Cluster Degradation"))
                .andExpect(jsonPath("$.description").value("Redis eviction rate elevated"))
                .andExpect(jsonPath("$.severity").value("P2"))
                .andExpect(jsonPath("$.status").value("INVESTIGATING"))
                .andExpect(jsonPath("$.assigneeName").value("Priya"))
                .andExpect(jsonPath("$.assigneeRole").value("Senior SRE"))
                .andExpect(jsonPath("$.version").value(3))
                .andExpect(jsonPath("$.createdAt").value("2026-04-10T09:30:15"))
                .andExpect(jsonPath("$.updatedAt").value("2026-04-10T12:15:45"))
                .andExpect(jsonPath("$.archivedAt").value(nullValue()));

        verify(workflowService).reassignIncident(
                15L,
                2L,
                "Priya",
                "Senior SRE",
                "Shift handoff to on-call SRE",
                "Aslam",
                ActorType.HUMAN
        );
    }

    @Test
    void shouldReassignIncidentWhenOptionalReasonIsOmitted() throws Exception {

        // Arrange
        Incident reassignedIncident = new Incident(
                "API Latency Alert",
                "p99 latency above threshold",
                Severity.P2,
                IncidentStatus.INVESTIGATING,
                "Rahul",
                "Platform Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(reassignedIncident, "id", 16L);

        when(workflowService.reassignIncident(
                16L,
                0L,
                "Rahul",
                "Platform Engineer",
                null,
                "ops-routing-agent",
                ActorType.AI_AGENT
        )).thenReturn(reassignedIncident);

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/16/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "Rahul",
                                    "assigneeRole": "Platform Engineer",
                                    "actorName": "ops-routing-agent",
                                    "actorType": "AI_AGENT",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(16))
                .andExpect(jsonPath("$.assigneeName").value("Rahul"))
                .andExpect(jsonPath("$.assigneeRole").value("Platform Engineer"));

        verify(workflowService).reassignIncident(
                16L,
                0L,
                "Rahul",
                "Platform Engineer",
                null,
                "ops-routing-agent",
                ActorType.AI_AGENT
        );
    }

    @Test
    void shouldReturn200WhenReassigningToSameAssignee() throws Exception {

        // Arrange — IncidentWorkflowService treats identical normalized assignment as a no-op
        // (returning the unchanged incident without creating duplicate REASSIGNED history).
        Incident unchangedIncident = new Incident(
                "API Latency Alert",
                "p99 latency above threshold",
                Severity.P2,
                IncidentStatus.INVESTIGATING,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(unchangedIncident, "id", 17L);

        when(workflowService.reassignIncident(
                17L,
                0L,
                "Aslam",
                "Backend Engineer",
                "Re-confirming current owner",
                "Aslam",
                ActorType.HUMAN
        )).thenReturn(unchangedIncident);

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/17/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "Aslam",
                                    "assigneeRole": "Backend Engineer",
                                    "reason": "Re-confirming current owner",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(17))
                .andExpect(jsonPath("$.assigneeName").value("Aslam"))
                .andExpect(jsonPath("$.assigneeRole").value("Backend Engineer"));

        verify(workflowService).reassignIncident(
                17L,
                0L,
                "Aslam",
                "Backend Engineer",
                "Re-confirming current owner",
                "Aslam",
                ActorType.HUMAN
        );
    }

    // -------------------------------------------------------------------------
    // 12. Reassignment request validation (HTTP 400)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn400WhenReassignAssigneeNameIsMissing() throws Exception {

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeRole": "Senior SRE",
                                    "reason": "Shift handoff",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.assigneeName").value("Assignee name is required"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReassignAssigneeNameIsBlank() throws Exception {

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "   ",
                                    "assigneeRole": "Senior SRE",
                                    "reason": "Shift handoff",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.assigneeName").value("Assignee name is required"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReassignAssigneeRoleIsMissing() throws Exception {

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "Priya",
                                    "reason": "Shift handoff",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.assigneeRole").value("Assignee role is required"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReassignAssigneeRoleIsBlank() throws Exception {

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "Priya",
                                    "assigneeRole": "   ",
                                    "reason": "Shift handoff",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.assigneeRole").value("Assignee role is required"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReassignActorNameIsMissing() throws Exception {

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "Priya",
                                    "assigneeRole": "Senior SRE",
                                    "reason": "Shift handoff",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.actorName").isNotEmpty());

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReassignActorTypeIsMissing() throws Exception {

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "Priya",
                                    "assigneeRole": "Senior SRE",
                                    "reason": "Shift handoff",
                                    "actorName": "Aslam",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.actorType").isNotEmpty());

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReassignReasonExceeds500Characters() throws Exception {

        // Arrange
        String payload = """
                {
                    "assigneeName": "Priya",
                    "assigneeRole": "Senior SRE",
                    "reason": "%s",
                    "actorName": "Aslam",
                    "actorType": "HUMAN",
                    "expectedVersion": 0
                }
                """.formatted("R".repeat(501));

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.reason").isNotEmpty());

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReassignActorNameExceeds100Characters() throws Exception {

        // Arrange
        String payload = """
                {
                    "assigneeName": "Priya",
                    "assigneeRole": "Senior SRE",
                    "reason": "Shift handoff",
                    "actorName": "%s",
                    "actorType": "HUMAN",
                    "expectedVersion": 0
                }
                """.formatted("A".repeat(101));

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.actorName").isNotEmpty());

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReassignAssigneeNameAndRoleExceed100Characters() throws Exception {

        // Arrange
        String payload = """
                {
                    "assigneeName": "%s",
                    "assigneeRole": "%s",
                    "reason": "Shift handoff",
                    "actorName": "Aslam",
                    "actorType": "HUMAN",
                    "expectedVersion": 0
                }
                """.formatted("N".repeat(101), "R".repeat(101));

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.assigneeName").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.assigneeRole").isNotEmpty());

        verifyNoInteractions(workflowService);
    }

    // -------------------------------------------------------------------------
    // 13. Nonexistent & archived incident reassignment rejection (HTTP 404)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn404WhenReassigningNonexistentIncident() throws Exception {

        // Arrange
        when(workflowService.reassignIncident(
                999L,
                0L,
                "Priya",
                "Senior SRE",
                "Shift handoff",
                "Aslam",
                ActorType.HUMAN
        )).thenThrow(new IncidentNotFoundException(999L));

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/999/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "Priya",
                                    "assigneeRole": "Senior SRE",
                                    "reason": "Shift handoff",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Incident not found with ID: 999"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verify(workflowService).reassignIncident(
                999L,
                0L,
                "Priya",
                "Senior SRE",
                "Shift handoff",
                "Aslam",
                ActorType.HUMAN
        );
    }

    @Test
    void shouldReturn404WhenReassigningArchivedIncident() throws Exception {

        // Arrange — IncidentWorkflowService.findActiveIncidentById rejects archived
        // incidents with IncidentNotFoundException so archived records cannot be reassigned.
        when(workflowService.reassignIncident(
                42L,
                0L,
                "Priya",
                "Senior SRE",
                "Attempt to reassign archived incident",
                "Aslam",
                ActorType.HUMAN
        )).thenThrow(new IncidentNotFoundException(42L));

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/42/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "Priya",
                                    "assigneeRole": "Senior SRE",
                                    "reason": "Attempt to reassign archived incident",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Incident not found with ID: 42"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verify(workflowService).reassignIncident(
                42L,
                0L,
                "Priya",
                "Senior SRE",
                "Attempt to reassign archived incident",
                "Aslam",
                ActorType.HUMAN
        );
    }

    // -------------------------------------------------------------------------
    // 14. Closed incident reassignment rejection (HTTP 409 Conflict)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn409ConflictWhenReassigningClosedIncident() throws Exception {

        // Arrange
        when(workflowService.reassignIncident(
                15L,
                0L,
                "Priya",
                "Senior SRE",
                "Attempt to reassign closed incident",
                "Aslam",
                ActorType.HUMAN
        )).thenThrow(new InvalidIncidentStatusTransitionException(
                "Cannot reassign a CLOSED incident"
        ));

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "Priya",
                                    "assigneeRole": "Senior SRE",
                                    "reason": "Attempt to reassign closed incident",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value("Cannot reassign a CLOSED incident"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verify(workflowService).reassignIncident(
                15L,
                0L,
                "Priya",
                "Senior SRE",
                "Attempt to reassign closed incident",
                "Aslam",
                ActorType.HUMAN
        );
    }

    // -------------------------------------------------------------------------
    // 15. Malformed JSON & invalid enum body on reassignment (HTTP 400)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn400WhenReassignRequestBodyHasMalformedJson() throws Exception {

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"assigneeName\": \"Priya\" "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid request payload. Please verify the JSON syntax and field values."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(content().string(not(containsString("Jackson"))))
                .andExpect(content().string(not(containsString("JsonParseException"))));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReassignRequestBodyHasInvalidActorType() throws Exception {

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "Priya",
                                    "assigneeRole": "Senior SRE",
                                    "actorName": "Aslam",
                                    "actorType": "UNKNOWN_ACTOR",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid request payload. Please verify the JSON syntax and field values."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(content().string(not(containsString("com.opspilot"))));

        verifyNoInteractions(workflowService);
    }

    // =========================================================================
    // GET /api/incidents/{id}/history
    // =========================================================================

    // -------------------------------------------------------------------------
    // 16. Successful history retrieval & default/custom pagination (HTTP 200)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturnIncidentHistoryWithAllEventTypesAndDefaultPagination() throws Exception {

        // Arrange
        Incident incident = new Incident(
                "Payment Gateway Timeout",
                "Checkout API timing out",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(incident, "id", 1L);

        IncidentHistory reopenedEvent = IncidentHistory.forReopen(
                incident,
                "Error rate spiked again after hotfix",
                "Priya",
                ActorType.HUMAN
        );
        ReflectionTestUtils.setField(reopenedEvent, "id", 4L);
        ReflectionTestUtils.setField(reopenedEvent, "changedAt", LocalDateTime.of(2026, 4, 10, 12, 0, 15));

        IncidentHistory reassignedEvent = IncidentHistory.forReassignment(
                incident,
                "Aslam",
                "Backend Engineer",
                "Priya",
                "Senior SRE",
                "Shift handoff to on-call SRE",
                "Aslam",
                ActorType.HUMAN
        );
        ReflectionTestUtils.setField(reassignedEvent, "id", 3L);
        ReflectionTestUtils.setField(reassignedEvent, "changedAt", LocalDateTime.of(2026, 4, 10, 11, 0, 15));

        IncidentHistory statusChangedEvent = IncidentHistory.forStatusChange(
                incident,
                IncidentStatus.REPORTED,
                IncidentStatus.INVESTIGATING,
                null,
                "ops-triage-agent",
                ActorType.AI_AGENT
        );
        ReflectionTestUtils.setField(statusChangedEvent, "id", 2L);
        ReflectionTestUtils.setField(statusChangedEvent, "changedAt", LocalDateTime.of(2026, 4, 10, 10, 0, 15));

        IncidentHistory createdEvent = IncidentHistory.forCreation(
                incident,
                "SYSTEM",
                ActorType.SYSTEM
        );
        ReflectionTestUtils.setField(createdEvent, "id", 1L);
        ReflectionTestUtils.setField(createdEvent, "changedAt", LocalDateTime.of(2026, 4, 10, 9, 0, 15));

        Page<IncidentHistory> historyPage = new PageImpl<>(
                List.of(reopenedEvent, reassignedEvent, statusChangedEvent, createdEvent),
                PageRequest.of(0, 20),
                4
        );

        when(workflowService.getIncidentHistory(1L, 0, 20)).thenReturn(historyPage);

        // Act & Assert — default page=0 and size=20 when query params are omitted
        mockMvc.perform(get("/api/incidents/1/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4))
                .andExpect(jsonPath("$.content").doesNotExist())
                .andExpect(jsonPath("$.pageable").doesNotExist())
                // Newest event first: REOPENED
                .andExpect(jsonPath("$.items[0].id").value(4))
                .andExpect(jsonPath("$.items[0].incidentId").value(1))
                .andExpect(jsonPath("$.items[0].eventType").value("REOPENED"))
                .andExpect(jsonPath("$.items[0].previousStatus").value("RESOLVED"))
                .andExpect(jsonPath("$.items[0].newStatus").value("INVESTIGATING"))
                .andExpect(jsonPath("$.items[0].previousAssigneeName").value(nullValue()))
                .andExpect(jsonPath("$.items[0].previousAssigneeRole").value(nullValue()))
                .andExpect(jsonPath("$.items[0].newAssigneeName").value(nullValue()))
                .andExpect(jsonPath("$.items[0].newAssigneeRole").value(nullValue()))
                .andExpect(jsonPath("$.items[0].reason").value("Error rate spiked again after hotfix"))
                .andExpect(jsonPath("$.items[0].actorName").value("Priya"))
                .andExpect(jsonPath("$.items[0].actorType").value("HUMAN"))
                .andExpect(jsonPath("$.items[0].changedAt").value("2026-04-10T12:00:15"))
                // Second event: REASSIGNED
                .andExpect(jsonPath("$.items[1].id").value(3))
                .andExpect(jsonPath("$.items[1].incidentId").value(1))
                .andExpect(jsonPath("$.items[1].eventType").value("REASSIGNED"))
                .andExpect(jsonPath("$.items[1].previousStatus").value(nullValue()))
                .andExpect(jsonPath("$.items[1].newStatus").value(nullValue()))
                .andExpect(jsonPath("$.items[1].previousAssigneeName").value("Aslam"))
                .andExpect(jsonPath("$.items[1].previousAssigneeRole").value("Backend Engineer"))
                .andExpect(jsonPath("$.items[1].newAssigneeName").value("Priya"))
                .andExpect(jsonPath("$.items[1].newAssigneeRole").value("Senior SRE"))
                .andExpect(jsonPath("$.items[1].reason").value("Shift handoff to on-call SRE"))
                .andExpect(jsonPath("$.items[1].actorName").value("Aslam"))
                .andExpect(jsonPath("$.items[1].actorType").value("HUMAN"))
                .andExpect(jsonPath("$.items[1].changedAt").value("2026-04-10T11:00:15"))
                // Third event: STATUS_CHANGED with nullable reason
                .andExpect(jsonPath("$.items[2].id").value(2))
                .andExpect(jsonPath("$.items[2].incidentId").value(1))
                .andExpect(jsonPath("$.items[2].eventType").value("STATUS_CHANGED"))
                .andExpect(jsonPath("$.items[2].previousStatus").value("REPORTED"))
                .andExpect(jsonPath("$.items[2].newStatus").value("INVESTIGATING"))
                .andExpect(jsonPath("$.items[2].previousAssigneeName").value(nullValue()))
                .andExpect(jsonPath("$.items[2].newAssigneeName").value(nullValue()))
                .andExpect(jsonPath("$.items[2].reason").value(nullValue()))
                .andExpect(jsonPath("$.items[2].actorName").value("ops-triage-agent"))
                .andExpect(jsonPath("$.items[2].actorType").value("AI_AGENT"))
                .andExpect(jsonPath("$.items[2].changedAt").value("2026-04-10T10:00:15"))
                // Oldest event: CREATED
                .andExpect(jsonPath("$.items[3].id").value(1))
                .andExpect(jsonPath("$.items[3].incidentId").value(1))
                .andExpect(jsonPath("$.items[3].eventType").value("CREATED"))
                .andExpect(jsonPath("$.items[3].previousStatus").value(nullValue()))
                .andExpect(jsonPath("$.items[3].newStatus").value("REPORTED"))
                .andExpect(jsonPath("$.items[3].previousAssigneeName").value(nullValue()))
                .andExpect(jsonPath("$.items[3].previousAssigneeRole").value(nullValue()))
                .andExpect(jsonPath("$.items[3].newAssigneeName").value("Aslam"))
                .andExpect(jsonPath("$.items[3].newAssigneeRole").value("Backend Engineer"))
                .andExpect(jsonPath("$.items[3].reason").value(nullValue()))
                .andExpect(jsonPath("$.items[3].actorName").value("SYSTEM"))
                .andExpect(jsonPath("$.items[3].actorType").value("SYSTEM"))
                .andExpect(jsonPath("$.items[3].changedAt").value("2026-04-10T09:00:15"))
                // PageResponse metadata
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(false));

        verify(workflowService).getIncidentHistory(1L, 0, 20);
    }

    @Test
    void shouldReturnPaginatedIncidentHistoryWithCustomPageAndSize() throws Exception {

        // Arrange — middle page (page=1, size=2) out of 5 total events
        Incident incident = new Incident(
                "Cache Cluster Degradation",
                "Redis evictions elevated",
                Severity.P2,
                IncidentStatus.INVESTIGATING,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(incident, "id", 1L);

        IncidentHistory newerOnPage = IncidentHistory.forStatusChange(
                incident,
                IncidentStatus.ACKNOWLEDGED,
                IncidentStatus.INVESTIGATING,
                "Started root-cause investigation",
                "Aslam",
                ActorType.HUMAN
        );
        ReflectionTestUtils.setField(newerOnPage, "id", 3L);
        ReflectionTestUtils.setField(newerOnPage, "changedAt", LocalDateTime.of(2026, 4, 10, 10, 30, 15));

        IncidentHistory olderOnPage = IncidentHistory.forStatusChange(
                incident,
                IncidentStatus.REPORTED,
                IncidentStatus.ACKNOWLEDGED,
                "Alert acknowledged",
                "Aslam",
                ActorType.HUMAN
        );
        ReflectionTestUtils.setField(olderOnPage, "id", 2L);
        ReflectionTestUtils.setField(olderOnPage, "changedAt", LocalDateTime.of(2026, 4, 10, 10, 0, 15));

        Page<IncidentHistory> historyPage = new PageImpl<>(
                List.of(newerOnPage, olderOnPage),
                PageRequest.of(1, 2),
                5
        );

        when(workflowService.getIncidentHistory(1L, 1, 2)).thenReturn(historyPage);

        // Act & Assert
        mockMvc.perform(get("/api/incidents/1/history")
                        .param("page", "1")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(3))
                .andExpect(jsonPath("$.items[0].incidentId").value(1))
                .andExpect(jsonPath("$.items[1].id").value(2))
                .andExpect(jsonPath("$.items[1].incidentId").value(1))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.hasPrevious").value(true));

        verify(workflowService).getIncidentHistory(1L, 1, 2);
    }

    @Test
    void shouldReturnLastPageMetadataWhenRequestingFinalHistoryPage() throws Exception {

        // Arrange — final page (page=2, size=2) out of 5 total events
        Incident incident = new Incident(
                "Cache Cluster Degradation",
                "Redis evictions elevated",
                Severity.P2,
                IncidentStatus.REPORTED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(incident, "id", 1L);

        IncidentHistory oldestEvent = IncidentHistory.forCreation(incident, "SYSTEM", ActorType.SYSTEM);
        ReflectionTestUtils.setField(oldestEvent, "id", 1L);
        ReflectionTestUtils.setField(oldestEvent, "changedAt", LocalDateTime.of(2026, 4, 10, 9, 0, 15));

        Page<IncidentHistory> historyPage = new PageImpl<>(
                List.of(oldestEvent),
                PageRequest.of(2, 2),
                5
        );

        when(workflowService.getIncidentHistory(1L, 2, 2)).thenReturn(historyPage);

        // Act & Assert
        mockMvc.perform(get("/api/incidents/1/history")
                        .param("page", "2")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(1))
                .andExpect(jsonPath("$.items[0].incidentId").value(1))
                .andExpect(jsonPath("$.items[0].eventType").value("CREATED"))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(true));

        verify(workflowService).getIncidentHistory(1L, 2, 2);
    }

    // -------------------------------------------------------------------------
    // 17. Archived incident history accessibility & incident validation
    // -------------------------------------------------------------------------

    @Test
    void shouldReturnHistoryForArchivedIncidentIncludingArchivedEvent() throws Exception {

        // Arrange
        Incident archivedIncident = new Incident(
                "Archived Audit Incident",
                "Resolved and archived incident",
                Severity.P3,
                IncidentStatus.CLOSED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(archivedIncident, "id", 42L);
        archivedIncident.archive();

        IncidentHistory archivedEvent = IncidentHistory.forArchival(
                archivedIncident,
                "SYSTEM",
                ActorType.SYSTEM
        );
        ReflectionTestUtils.setField(archivedEvent, "id", 20L);
        ReflectionTestUtils.setField(archivedEvent, "changedAt", LocalDateTime.of(2026, 4, 10, 15, 0, 15));

        IncidentHistory createdEvent = IncidentHistory.forCreation(
                archivedIncident,
                "SYSTEM",
                ActorType.SYSTEM
        );
        ReflectionTestUtils.setField(createdEvent, "id", 19L);
        ReflectionTestUtils.setField(createdEvent, "changedAt", LocalDateTime.of(2026, 4, 10, 9, 0, 15));

        Page<IncidentHistory> historyPage = new PageImpl<>(
                List.of(archivedEvent, createdEvent),
                PageRequest.of(0, 20),
                2
        );

        when(workflowService.getIncidentHistory(42L, 0, 20)).thenReturn(historyPage);

        // Act & Assert
        mockMvc.perform(get("/api/incidents/42/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(20))
                .andExpect(jsonPath("$.items[0].incidentId").value(42))
                .andExpect(jsonPath("$.items[0].eventType").value("ARCHIVED"))
                .andExpect(jsonPath("$.items[0].previousStatus").value(nullValue()))
                .andExpect(jsonPath("$.items[0].newStatus").value(nullValue()))
                .andExpect(jsonPath("$.items[0].previousAssigneeName").value(nullValue()))
                .andExpect(jsonPath("$.items[0].newAssigneeName").value(nullValue()))
                .andExpect(jsonPath("$.items[0].reason").value("Incident archived"))
                .andExpect(jsonPath("$.items[0].actorName").value("SYSTEM"))
                .andExpect(jsonPath("$.items[0].actorType").value("SYSTEM"))
                .andExpect(jsonPath("$.items[0].changedAt").value("2026-04-10T15:00:15"))
                .andExpect(jsonPath("$.items[1].id").value(19))
                .andExpect(jsonPath("$.items[1].incidentId").value(42))
                .andExpect(jsonPath("$.items[1].eventType").value("CREATED"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(false));

        verify(workflowService).getIncidentHistory(42L, 0, 20);
    }

    @Test
    void shouldReturnEmptyPageResponseWhenIncidentHasNoHistory() throws Exception {

        // Arrange
        Page<IncidentHistory> emptyPage = Page.empty(PageRequest.of(0, 20));
        when(workflowService.getIncidentHistory(55L, 0, 20)).thenReturn(emptyPage);

        // Act & Assert
        mockMvc.perform(get("/api/incidents/55/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(false))
                .andExpect(jsonPath("$.content").doesNotExist())
                .andExpect(jsonPath("$.pageable").doesNotExist());

        verify(workflowService).getIncidentHistory(55L, 0, 20);
    }

    @Test
    void shouldReturn404WhenGettingHistoryForNonexistentIncident() throws Exception {

        // Arrange
        when(workflowService.getIncidentHistory(999L, 0, 20))
                .thenThrow(new IncidentNotFoundException(999L));

        // Act & Assert
        mockMvc.perform(get("/api/incidents/999/history"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Incident not found with ID: 999"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verify(workflowService).getIncidentHistory(999L, 0, 20);
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L})
    void shouldReturn400WhenGettingHistoryWithNonPositiveIncidentId(Long invalidIncidentId) throws Exception {

        // Arrange
        when(workflowService.getIncidentHistory(invalidIncidentId, 0, 20))
                .thenThrow(new IllegalArgumentException("Invalid incident ID"));

        // Act & Assert
        mockMvc.perform(get("/api/incidents/" + invalidIncidentId + "/history"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Invalid incident ID"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verify(workflowService).getIncidentHistory(invalidIncidentId, 0, 20);
    }

    @Test
    void shouldReturn400WhenGettingHistoryWithNonNumericIncidentId() throws Exception {

        // Act & Assert
        mockMvc.perform(get("/api/incidents/abc/history"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Invalid value or format for parameter: id"))
                .andExpect(jsonPath("$.fieldErrors.id").value("Please provide a valid value"));

        verifyNoInteractions(workflowService);
    }

    // -------------------------------------------------------------------------
    // 18. History pagination validation (HTTP 400)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn400WhenHistoryPageIsNegative() throws Exception {

        // Arrange
        when(workflowService.getIncidentHistory(1L, -1, 20))
                .thenThrow(new IllegalArgumentException("Page number cannot be negative"));

        // Act & Assert
        mockMvc.perform(get("/api/incidents/1/history")
                        .param("page", "-1")
                        .param("size", "20"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Page number cannot be negative"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verify(workflowService).getIncidentHistory(1L, -1, 20);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -5, 101})
    void shouldReturn400WhenHistorySizeIsInvalid(int invalidSize) throws Exception {

        // Arrange
        when(workflowService.getIncidentHistory(1L, 0, invalidSize))
                .thenThrow(new IllegalArgumentException("Page size must be between 1 and 100"));

        // Act & Assert
        mockMvc.perform(get("/api/incidents/1/history")
                        .param("page", "0")
                        .param("size", String.valueOf(invalidSize)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Page size must be between 1 and 100"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verify(workflowService).getIncidentHistory(1L, 0, invalidSize);
    }

    @ParameterizedTest
    @CsvSource({
            "abc, 20, page",
            "0, xyz, size"
    })
    void shouldReturn400WhenHistoryPaginationParamsAreNonNumeric(
            String page,
            String size,
            String expectedInvalidParam) throws Exception {

        // Act & Assert
        mockMvc.perform(get("/api/incidents/1/history")
                        .param("page", page)
                        .param("size", size))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid value or format for parameter: " + expectedInvalidParam))
                .andExpect(jsonPath("$.fieldErrors." + expectedInvalidParam)
                        .value("Please provide a valid value"));

        verifyNoInteractions(workflowService);
    }

    // -------------------------------------------------------------------------
    // 19. Optimistic locking version serialization & HTTP 409 conflict mapping
    // -------------------------------------------------------------------------

    @Test
    void shouldReturnVersionFieldInWorkflowIncidentResponse() throws Exception {

        // Arrange
        Incident updatedIncident = new Incident(
                "Database Connection Failure",
                "Primary database connections exhausted",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(updatedIncident, "id", 1L);
        ReflectionTestUtils.setField(updatedIncident, "version", 2L);

        when(workflowService.transitionStatus(
                1L,
                1L,
                IncidentStatus.INVESTIGATING,
                "Investigating root cause",
                "Aslam",
                ActorType.HUMAN
        )).thenReturn(updatedIncident);

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "newStatus": "INVESTIGATING",
                                    "reason": "Investigating root cause",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 1
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.status").value("INVESTIGATING"))
                .andExpect(jsonPath("$.archivedAt").value(nullValue()));
    }

    @Test
    void shouldReturn409ConflictWhenOptimisticLockingFailureOccursDuringWorkflowMutation() throws Exception {

        // Arrange
        when(workflowService.transitionStatus(
                1L,
                0L,
                IncidentStatus.INVESTIGATING,
                "Concurrent status transition",
                "Aslam",
                ActorType.HUMAN
        )).thenThrow(new ObjectOptimisticLockingFailureException(Incident.class, 1L));

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "newStatus": "INVESTIGATING",
                                    "reason": "Concurrent status transition",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message")
                        .value("This resource was modified by another user. Please refresh and try again."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(content().string(not(containsString("ObjectOptimisticLockingFailureException"))))
                .andExpect(content().string(not(containsString("com.opspilot"))));
    }

    // -------------------------------------------------------------------------
    // 20. Stage A — Workflow DTO size & custom validation message hardening
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn400WhenStatusChangeFieldsExceedMaxLength() throws Exception {

        // Arrange
        String payload = """
                {
                    "newStatus": "INVESTIGATING",
                    "reason": "%s",
                    "actorName": "%s",
                    "actorType": "HUMAN",
                    "expectedVersion": 0
                }
                """.formatted("R".repeat(501), "A".repeat(101));

        // Act & Assert
        mockMvc.perform(patch("/api/incidents/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.reason").value("Reason cannot exceed 500 characters"))
                .andExpect(jsonPath("$.fieldErrors.actorName").value("Actor name cannot exceed 100 characters"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturnClearValidationMessagesWhenStatusChangeRequiredFieldsAreMissing() throws Exception {

        mockMvc.perform(patch("/api/incidents/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.newStatus").value("New status is required"))
                .andExpect(jsonPath("$.fieldErrors.actorName").value("Actor name is required"))
                .andExpect(jsonPath("$.fieldErrors.actorType").value("Actor type is required"))
                .andExpect(jsonPath("$.fieldErrors.expectedVersion").value("Incident version is required"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturnClearValidationMessagesWhenReopenRequiredFieldsAreMissing() throws Exception {

        mockMvc.perform(post("/api/incidents/1/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.reason").value("Reopen reason is required"))
                .andExpect(jsonPath("$.fieldErrors.actorName").value("Actor name is required"))
                .andExpect(jsonPath("$.fieldErrors.actorType").value("Actor type is required"))
                .andExpect(jsonPath("$.fieldErrors.expectedVersion").value("Incident version is required"));

        verifyNoInteractions(workflowService);
    }

    // -------------------------------------------------------------------------
    // 21. Stage B — Workflow expectedVersion validation & stale-client conflicts
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn400WhenStatusChangeExpectedVersionIsMissing() throws Exception {

        mockMvc.perform(patch("/api/incidents/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "newStatus": "INVESTIGATING",
                                    "reason": "Missing expected version",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.expectedVersion").value("Incident version is required"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenStatusChangeExpectedVersionIsNegative() throws Exception {

        mockMvc.perform(patch("/api/incidents/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "newStatus": "INVESTIGATING",
                                    "reason": "Negative expected version",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": -1
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.expectedVersion").value("Incident version cannot be negative"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReopenExpectedVersionIsMissing() throws Exception {

        mockMvc.perform(post("/api/incidents/10/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "reason": "Regression observed in production",
                                    "actorName": "Priya",
                                    "actorType": "HUMAN"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.expectedVersion").value("Incident version is required"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReopenExpectedVersionIsNegative() throws Exception {

        mockMvc.perform(post("/api/incidents/10/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "reason": "Regression observed in production",
                                    "actorName": "Priya",
                                    "actorType": "HUMAN",
                                    "expectedVersion": -1
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.expectedVersion").value("Incident version cannot be negative"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReassignExpectedVersionIsMissing() throws Exception {

        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "Priya",
                                    "assigneeRole": "Senior SRE",
                                    "reason": "Shift handoff",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.expectedVersion").value("Incident version is required"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenReassignExpectedVersionIsNegative() throws Exception {

        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "Priya",
                                    "assigneeRole": "Senior SRE",
                                    "reason": "Shift handoff",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": -1
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.expectedVersion").value("Incident version cannot be negative"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn409ConflictWhenReopenHasStaleExpectedVersion() throws Exception {

        when(workflowService.reopenIncident(
                10L,
                0L,
                "Regression observed in production",
                "Priya",
                ActorType.HUMAN
        )).thenThrow(new OptimisticLockingFailureException(
                "This incident was modified by another user. Please refresh and try again."
        ));

        mockMvc.perform(post("/api/incidents/10/reopen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "reason": "Regression observed in production",
                                    "actorName": "Priya",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message")
                        .value("This resource was modified by another user. Please refresh and try again."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(content().string(not(containsString("OptimisticLockingFailureException"))))
                .andExpect(content().string(not(containsString("com.opspilot"))));

        verify(workflowService).reopenIncident(
                10L,
                0L,
                "Regression observed in production",
                "Priya",
                ActorType.HUMAN
        );
    }

    @Test
    void shouldReturn409ConflictWhenReassignHasStaleExpectedVersion() throws Exception {

        when(workflowService.reassignIncident(
                15L,
                0L,
                "Priya",
                "Senior SRE",
                "Shift handoff",
                "Aslam",
                ActorType.HUMAN
        )).thenThrow(new OptimisticLockingFailureException(
                "This incident was modified by another user. Please refresh and try again."
        ));

        mockMvc.perform(patch("/api/incidents/15/assignee")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "assigneeName": "Priya",
                                    "assigneeRole": "Senior SRE",
                                    "reason": "Shift handoff",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN",
                                    "expectedVersion": 0
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message")
                        .value("This resource was modified by another user. Please refresh and try again."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(content().string(not(containsString("OptimisticLockingFailureException"))))
                .andExpect(content().string(not(containsString("com.opspilot"))));

        verify(workflowService).reassignIncident(
                15L,
                0L,
                "Priya",
                "Senior SRE",
                "Shift handoff",
                "Aslam",
                ActorType.HUMAN
        );
    }

    // -------------------------------------------------------------------------
    // 20. Incident resolution metadata & milestone timestamp serialization
    // -------------------------------------------------------------------------

    @Test
    void shouldUpdateResolutionMetadataAndSerializeMilestonesInResponse() throws Exception {
        LocalDateTime acknowledgedAt = LocalDateTime.of(2026, 4, 10, 9, 35, 0);
        LocalDateTime resolvedAt = LocalDateTime.of(2026, 4, 10, 10, 15, 0);

        Incident resolvedIncident = new Incident(
                "Payment Gateway Timeout",
                "Checkout API timing out",
                Severity.P1,
                IncidentStatus.RESOLVED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(resolvedIncident, "id", 21L);
        ReflectionTestUtils.setField(resolvedIncident, "version", 3L);
        ReflectionTestUtils.setField(resolvedIncident, "acknowledgedAt", acknowledgedAt);
        ReflectionTestUtils.setField(resolvedIncident, "resolvedAt", resolvedAt);
        resolvedIncident.updateResolution(
                "Connection pool exhaustion under traffic spike",
                "Increased Hikari pool size and restarted workers"
        );

        when(workflowService.updateResolution(
                21L,
                2L,
                "Connection pool exhaustion under traffic spike",
                "Increased Hikari pool size and restarted workers"
        )).thenReturn(resolvedIncident);

        mockMvc.perform(patch("/api/incidents/21/resolution")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": 2,
                                    "rootCauseSummary": "Connection pool exhaustion under traffic spike",
                                    "resolutionSummary": "Increased Hikari pool size and restarted workers"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(21))
                .andExpect(jsonPath("$.version").value(3))
                .andExpect(jsonPath("$.acknowledgedAt").value("2026-04-10T09:35:00"))
                .andExpect(jsonPath("$.resolvedAt").value("2026-04-10T10:15:00"))
                .andExpect(jsonPath("$.closedAt").value(nullValue()))
                .andExpect(jsonPath("$.rootCauseSummary")
                        .value("Connection pool exhaustion under traffic spike"))
                .andExpect(jsonPath("$.resolutionSummary")
                        .value("Increased Hikari pool size and restarted workers"));

        verify(workflowService).updateResolution(
                21L,
                2L,
                "Connection pool exhaustion under traffic spike",
                "Increased Hikari pool size and restarted workers"
        );
    }

    @Test
    void shouldReturn400WhenResolutionUpdateIsMissingExpectedVersion() throws Exception {
        mockMvc.perform(patch("/api/incidents/21/resolution")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "rootCauseSummary": "Missing version"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.expectedVersion")
                        .value("Incident version is required"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn409WhenResolutionUpdateHasStaleExpectedVersion() throws Exception {
        when(workflowService.updateResolution(21L, 0L, "Root cause", null))
                .thenThrow(new OptimisticLockingFailureException(
                        "This incident was modified by another user. Please refresh and try again."
                ));

        mockMvc.perform(patch("/api/incidents/21/resolution")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": 0,
                                    "rootCauseSummary": "Root cause"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message")
                        .value("This resource was modified by another user. Please refresh and try again."))
                .andExpect(content().string(not(containsString("OptimisticLockingFailureException"))));
    }

    @Test
    void shouldReturn400BeforeCallingServiceWhenBothResolutionSummariesAreOmittedOrBlank() throws Exception {
        mockMvc.perform(patch("/api/incidents/21/resolution")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": 0,
                                    "rootCauseSummary": "   "
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.atLeastOneSummaryProvided")
                        .value("At least one of rootCauseSummary or resolutionSummary must be provided"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenResolutionUpdateHasNegativeExpectedVersion() throws Exception {
        mockMvc.perform(patch("/api/incidents/21/resolution")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": -1,
                                    "rootCauseSummary": "Root cause"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.expectedVersion")
                        .value("Incident version cannot be negative"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn400WhenResolutionSummariesExceedMaxLength() throws Exception {
        String tooLong = "x".repeat(5001);
        mockMvc.perform(patch("/api/incidents/21/resolution")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": 0,
                                    "rootCauseSummary": "%s",
                                    "resolutionSummary": "%s"
                                }
                                """.formatted(tooLong, tooLong)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.rootCauseSummary")
                        .value("Root cause summary cannot exceed 5000 characters"))
                .andExpect(jsonPath("$.fieldErrors.resolutionSummary")
                        .value("Resolution summary cannot exceed 5000 characters"));

        verifyNoInteractions(workflowService);
    }

    @Test
    void shouldReturn404WhenUpdatingResolutionOfMissingIncident() throws Exception {
        when(workflowService.updateResolution(999L, 0L, "Root cause", null))
                .thenThrow(new IncidentNotFoundException(999L));

        mockMvc.perform(patch("/api/incidents/999/resolution")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": 0,
                                    "rootCauseSummary": "Root cause"
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Incident not found with ID: 999"));
    }

    @Test
    void shouldReturn400WhenResolutionUpdateBodyIsMalformedJson() throws Exception {
        mockMvc.perform(patch("/api/incidents/21/resolution")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ invalid json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(workflowService);
    }
}
