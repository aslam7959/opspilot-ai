package com.opspilot.ai.incident.controller;

import com.opspilot.ai.common.exception.IncidentCommentNotFoundException;
import com.opspilot.ai.common.exception.IncidentNotFoundException;
import com.opspilot.ai.incident.dto.CreateIncidentCommentRequest;
import com.opspilot.ai.incident.dto.UpdateIncidentCommentRequest;
import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.CommentType;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentComment;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;
import com.opspilot.ai.incident.service.IncidentCommentService;
import com.opspilot.ai.support.TestFixtures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IncidentCommentController.class)
class IncidentCommentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IncidentCommentService commentService;

    @Test
    void shouldCreateIncidentCommentAndReturn201WithSerializedFields() throws Exception {
        Incident incident = sampleIncident(10L);
        IncidentComment created = new IncidentComment(
                incident,
                CommentType.INVESTIGATION,
                "Verified read-replica lag metrics",
                "Aslam",
                ActorType.HUMAN
        );
        ReflectionTestUtils.setField(created, "id", 101L);
        ReflectionTestUtils.setField(created, "version", 0L);
        ReflectionTestUtils.setField(created, "createdAt", LocalDateTime.of(2026, 5, 1, 10, 0, 0));
        ReflectionTestUtils.setField(created, "updatedAt", LocalDateTime.of(2026, 5, 1, 10, 0, 0));

        when(commentService.addComment(eq(10L), any(CreateIncidentCommentRequest.class)))
                .thenReturn(created);

        mockMvc.perform(post("/api/incidents/10/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "commentType": "INVESTIGATION",
                                    "body": "Verified read-replica lag metrics",
                                    "authorName": "Aslam",
                                    "authorType": "HUMAN"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(101))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.incidentId").value(10))
                .andExpect(jsonPath("$.commentType").value("INVESTIGATION"))
                .andExpect(jsonPath("$.body").value("Verified read-replica lag metrics"))
                .andExpect(jsonPath("$.authorName").value("Aslam"))
                .andExpect(jsonPath("$.authorType").value("HUMAN"))
                .andExpect(jsonPath("$.createdAt").value("2026-05-01T10:00:00"))
                .andExpect(jsonPath("$.updatedAt").value("2026-05-01T10:00:00"));
    }

    @Test
    void shouldReturn400WhenCreateCommentHasInvalidRequiredFields() throws Exception {
        mockMvc.perform(post("/api/incidents/10/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "body": "   ",
                                    "authorName": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.body").value("Comment body is required"))
                .andExpect(jsonPath("$.fieldErrors.authorName").value("Author name is required"))
                .andExpect(jsonPath("$.fieldErrors.authorType").value("Author type is required"));

        verifyNoInteractions(commentService);
    }

    @Test
    void shouldReturnPaginatedCommentsUsingPageResponseContract() throws Exception {
        Incident incident = sampleIncident(10L);
        IncidentComment comment = new IncidentComment(
                incident, CommentType.AI_NOTE, "Automated log correlation", "ops-ai", ActorType.AI_AGENT);
        ReflectionTestUtils.setField(comment, "id", 102L);
        ReflectionTestUtils.setField(comment, "version", 0L);

        Page<IncidentComment> page = new PageImpl<>(List.of(comment), PageRequest.of(0, 20), 1);
        when(commentService.getComments(10L, 0, 20)).thenReturn(page);

        mockMvc.perform(get("/api/incidents/10/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(102))
                .andExpect(jsonPath("$.items[0].incidentId").value(10))
                .andExpect(jsonPath("$.items[0].commentType").value("AI_NOTE"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(false));

        verify(commentService).getComments(10L, 0, 20);
    }

    @Test
    void shouldReturn404WhenGettingCommentsForMissingIncident() throws Exception {
        when(commentService.getComments(999L, 0, 20))
                .thenThrow(new IncidentNotFoundException(999L));

        mockMvc.perform(get("/api/incidents/999/comments"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Incident not found with ID: 999"));
    }

    @Test
    void shouldUpdateCommentAndReturn200() throws Exception {
        Incident incident = sampleIncident(10L);
        IncidentComment updated = new IncidentComment(
                incident, CommentType.RESOLUTION, "Updated root-cause note", "Aslam", ActorType.HUMAN);
        ReflectionTestUtils.setField(updated, "id", 101L);
        ReflectionTestUtils.setField(updated, "version", 1L);

        when(commentService.updateComment(eq(10L), eq(101L), any(UpdateIncidentCommentRequest.class)))
                .thenReturn(updated);

        mockMvc.perform(put("/api/incidents/10/comments/101")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": 0,
                                    "body": "Updated root-cause note",
                                    "commentType": "RESOLUTION"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(101))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.commentType").value("RESOLUTION"))
                .andExpect(jsonPath("$.body").value("Updated root-cause note"));
    }

    @Test
    void shouldReturn400WhenUpdateCommentIsMissingExpectedVersion() throws Exception {
        mockMvc.perform(put("/api/incidents/10/comments/101")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "body": "Missing version"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.expectedVersion")
                        .value("Comment version is required"));

        verifyNoInteractions(commentService);
    }

    @Test
    void shouldReturn404WhenUpdatingNonExistentComment() throws Exception {
        when(commentService.updateComment(eq(10L), eq(999L), any(UpdateIncidentCommentRequest.class)))
                .thenThrow(new IncidentCommentNotFoundException(999L));

        mockMvc.perform(put("/api/incidents/10/comments/999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": 0,
                                    "body": "Updated body"
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Incident comment not found with ID: 999"));
    }

    @Test
    void shouldReturn409WithResourceAgnosticMessageWhenUpdatingCommentWithStaleExpectedVersion() throws Exception {
        when(commentService.updateComment(eq(10L), eq(101L), any(UpdateIncidentCommentRequest.class)))
                .thenThrow(new OptimisticLockingFailureException("Stale comment version"));

        mockMvc.perform(put("/api/incidents/10/comments/101")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": 0,
                                    "body": "Stale edit"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message")
                        .value("This resource was modified by another user. Please refresh and try again."))
                .andExpect(content().string(not(containsString("OptimisticLockingFailureException"))))
                .andExpect(content().string(not(containsString("This incident was modified"))));
    }

    @Test
    void shouldAcceptMaxBoundaryLengthsForCommentBodyAndAuthorName() throws Exception {
        String maxBody = "b".repeat(5000);
        String maxAuthor = "a".repeat(100);
        Incident incident = sampleIncident(10L);
        IncidentComment created = new IncidentComment(
                incident, CommentType.INVESTIGATION, maxBody, maxAuthor, ActorType.HUMAN);
        ReflectionTestUtils.setField(created, "id", 105L);
        ReflectionTestUtils.setField(created, "version", 0L);

        when(commentService.addComment(eq(10L), any(CreateIncidentCommentRequest.class)))
                .thenReturn(created);

        mockMvc.perform(post("/api/incidents/10/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "body": "%s",
                                    "authorName": "%s",
                                    "authorType": "HUMAN"
                                }
                                """.formatted(maxBody, maxAuthor)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(105))
                .andExpect(jsonPath("$.body").value(maxBody))
                .andExpect(jsonPath("$.authorName").value(maxAuthor));
    }

    @Test
    void shouldReturn400WhenCreateCommentBodyOrAuthorNameExceedsMaxLength() throws Exception {
        String tooLongBody = "b".repeat(5001);
        String tooLongAuthor = "a".repeat(101);

        mockMvc.perform(post("/api/incidents/10/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "body": "%s",
                                    "authorName": "%s",
                                    "authorType": "HUMAN"
                                }
                                """.formatted(tooLongBody, tooLongAuthor)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.body")
                        .value("Comment body cannot exceed 5000 characters"))
                .andExpect(jsonPath("$.fieldErrors.authorName")
                        .value("Author name cannot exceed 100 characters"));

        verifyNoInteractions(commentService);
    }

    @Test
    void shouldReturn400WhenUpdateCommentHasNegativeVersionBlankBodyOrOverlengthBody() throws Exception {
        String tooLongBody = "b".repeat(5001);

        mockMvc.perform(put("/api/incidents/10/comments/101")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": -1,
                                    "body": "   "
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.expectedVersion")
                        .value("Comment version cannot be negative"))
                .andExpect(jsonPath("$.fieldErrors.body")
                        .value("Comment body is required"));

        mockMvc.perform(put("/api/incidents/10/comments/101")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": 0,
                                    "body": "%s"
                                }
                                """.formatted(tooLongBody)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.body")
                        .value("Comment body cannot exceed 5000 characters"));

        verifyNoInteractions(commentService);
    }

    @Test
    void shouldReturn400WhenCreateOrUpdateCommentHasMalformedJsonOrInvalidEnum() throws Exception {
        mockMvc.perform(post("/api/incidents/10/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ malformed"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(post("/api/incidents/10/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "commentType": "UNKNOWN_TYPE",
                                    "body": "Valid body",
                                    "authorName": "Aslam",
                                    "authorType": "HUMAN"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(commentService);
    }

    @Test
    void shouldReturnEmptyPageResponseWhenIncidentHasNoComments() throws Exception {
        when(commentService.getComments(10L, 0, 20))
                .thenReturn(Page.empty(PageRequest.of(0, 20)));

        mockMvc.perform(get("/api/incidents/10/comments"))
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
                .andExpect(jsonPath("$.hasPrevious").value(false));
    }

    @ParameterizedTest
    @CsvSource({
            "-1, 20, Page number cannot be negative",
            "0, 0, Page size must be between 1 and 100",
            "0, -5, Page size must be between 1 and 100",
            "0, 101, Page size must be between 1 and 100"
    })
    void shouldReturn400ForInvalidCommentPaginationParameters(
            int page,
            int size,
            String expectedMessage
    ) throws Exception {
        when(commentService.getComments(10L, page, size))
                .thenThrow(new IllegalArgumentException(expectedMessage));

        mockMvc.perform(get("/api/incidents/10/comments")
                        .param("page", String.valueOf(page))
                        .param("size", String.valueOf(size)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(expectedMessage));
    }

    @Test
    void shouldReturn400ForNonNumericCommentPaginationParameters() throws Exception {
        mockMvc.perform(get("/api/incidents/10/comments")
                        .param("page", "abc")
                        .param("size", "20"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        verifyNoInteractions(commentService);
    }

    private Incident sampleIncident(Long id) {
        Incident incident = TestFixtures.incident(
                "Database Connection Failure",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(incident, "id", id);
        return incident;
    }
}

