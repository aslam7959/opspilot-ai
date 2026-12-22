package com.opspilot.ai.incident.service;

import com.opspilot.ai.common.dto.PageResponse;
import com.opspilot.ai.incident.dto.CreateIncidentCommentRequest;
import com.opspilot.ai.incident.dto.CreateIncidentRequest;
import com.opspilot.ai.incident.dto.IncidentCommentResponse;
import com.opspilot.ai.incident.dto.IncidentResponse;
import com.opspilot.ai.incident.dto.UpdateIncidentCommentRequest;
import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.CommentType;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentComment;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;
import com.opspilot.ai.incident.repository.IncidentCommentRepository;
import com.opspilot.ai.incident.repository.IncidentHistoryRepository;
import com.opspilot.ai.incident.repository.IncidentRepository;
import com.opspilot.ai.organization.model.Organization;
import com.opspilot.ai.organization.repository.OrganizationRepository;
import com.opspilot.ai.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Non-transactional integration tests verifying detached entity DTO mapping,
 * optimistic version increments, and timestamp persistence after real service
 * transactions commit with {@code spring.jpa.open-in-view=false}.
 */
@SpringBootTest
@ActiveProfiles("test")
class IncidentCommentDetachedIntegrationTest {

    @Autowired
    private Environment environment;

    @Autowired
    private IncidentService incidentService;

    @Autowired
    private IncidentWorkflowService workflowService;

    @Autowired
    private IncidentCommentService commentService;

    @Autowired
    private IncidentCommentRepository commentRepository;

    @Autowired
    private IncidentHistoryRepository historyRepository;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    private Organization defaultOrganization;

    @BeforeEach
    void setUp() {
        defaultOrganization = organizationRepository.saveAndFlush(
                new Organization("OpsPilot Detached Test Org")
        );
        TenantContext.setCurrentOrganizationId(defaultOrganization.getId());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        commentRepository.deleteAll();
        historyRepository.deleteAll();
        incidentRepository.deleteAll();
        organizationRepository.deleteAll();
    }

    @Test
    void shouldMapDetachedCommentResponsesAndIncrementVersionAndUpdatedAtAfterCommit() {
        assertEquals("false", environment.getProperty("spring.jpa.open-in-view"));

        Incident createdIncident = incidentService.createIncident(new CreateIncidentRequest(
                "Detached Comment Mapping Check",
                "Verify comment creation and update after transaction commit",
                Severity.P1,
                "Aslam",
                "Backend Engineer"
        ));
        Long incidentId = createdIncident.getId();

        // 1. Add comment (commits inside IncidentCommentService.addComment)
        CreateIncidentCommentRequest createRequest = new CreateIncidentCommentRequest();
        createRequest.setCommentType(CommentType.INVESTIGATION);
        createRequest.setBody("Initial investigation note");
        createRequest.setAuthorName("Aslam");
        createRequest.setAuthorType(ActorType.HUMAN);

        IncidentComment createdComment = commentService.addComment(incidentId, createRequest);

        // Map outside any active Hibernate session (open-in-view=false)
        IncidentCommentResponse createdResponse = new IncidentCommentResponse(createdComment);
        assertNotNull(createdResponse.getId());
        assertEquals(0L, createdResponse.getVersion());
        assertEquals(incidentId, createdResponse.getIncidentId());
        assertEquals(CommentType.INVESTIGATION, createdResponse.getCommentType());
        assertEquals("Initial investigation note", createdResponse.getBody());
        assertEquals("Aslam", createdResponse.getAuthorName());
        assertEquals(ActorType.HUMAN, createdResponse.getAuthorType());
        assertNotNull(createdResponse.getCreatedAt());
        assertNotNull(createdResponse.getUpdatedAt());

        LocalDateTime initialCreatedAt = createdResponse.getCreatedAt();
        LocalDateTime initialUpdatedAt = createdResponse.getUpdatedAt();

        // 2. Read paginated comments (commits read-only transaction, then maps detached page)
        Page<IncidentComment> commentPage = commentService.getComments(incidentId, 0, 20);
        PageResponse<IncidentCommentResponse> pageResponse =
                PageResponse.from(commentPage, IncidentCommentResponse::new);
        assertEquals(1, pageResponse.getTotalElements());
        assertEquals(incidentId, pageResponse.getItems().get(0).getIncidentId());
        assertEquals(0L, pageResponse.getItems().get(0).getVersion());

        // 3. Update comment (commits inside IncidentCommentService.updateComment)
        UpdateIncidentCommentRequest updateRequest = new UpdateIncidentCommentRequest();
        updateRequest.setExpectedVersion(0L);
        updateRequest.setBody("Confirmed connection leak in payment worker");
        updateRequest.setCommentType(CommentType.RESOLUTION);

        IncidentComment updatedComment =
                commentService.updateComment(incidentId, createdComment.getId(), updateRequest);

        // Map detached updated entity outside transaction
        IncidentCommentResponse updatedResponse = new IncidentCommentResponse(updatedComment);
        assertEquals(createdComment.getId(), updatedResponse.getId());
        assertEquals(1L, updatedResponse.getVersion());
        assertEquals(incidentId, updatedResponse.getIncidentId());
        assertEquals(CommentType.RESOLUTION, updatedResponse.getCommentType());
        assertEquals("Confirmed connection leak in payment worker", updatedResponse.getBody());
        assertEquals(initialCreatedAt, updatedResponse.getCreatedAt());
        assertNotNull(updatedResponse.getUpdatedAt());
        assertFalse(updatedResponse.getUpdatedAt().isBefore(initialUpdatedAt));

        // 4. Stale version update must fail and preserve persisted state
        UpdateIncidentCommentRequest staleRequest = new UpdateIncidentCommentRequest();
        staleRequest.setExpectedVersion(0L);
        staleRequest.setBody("Stale overwrite attempt");

        assertThrows(
                OptimisticLockingFailureException.class,
                () -> commentService.updateComment(incidentId, createdComment.getId(), staleRequest)
        );

        IncidentComment reloaded = commentRepository.findById(createdComment.getId()).orElseThrow();
        assertEquals(1L, reloaded.getVersion());
        assertEquals("Confirmed connection leak in payment worker", reloaded.getBody());
    }

    @Test
    void shouldAllowCommentingAndEditingOnClosedNonArchivedIncidentAcrossCommittedTransactions() {
        Incident closed = incidentRepository.saveAndFlush(new Incident(
                "Closed Post-Incident Review",
                "Incident already closed but not archived",
                Severity.P2,
                IncidentStatus.CLOSED,
                "Aslam",
                "Backend Engineer",
                defaultOrganization
        ));

        CreateIncidentCommentRequest createRequest = new CreateIncidentCommentRequest();
        createRequest.setCommentType(CommentType.RESOLUTION);
        createRequest.setBody("Added post-closure validation link");
        createRequest.setAuthorName("Aslam");
        createRequest.setAuthorType(ActorType.HUMAN);

        IncidentComment created = commentService.addComment(closed.getId(), createRequest);
        IncidentCommentResponse createdDto = new IncidentCommentResponse(created);
        assertEquals(0L, createdDto.getVersion());
        assertEquals(closed.getId(), createdDto.getIncidentId());

        UpdateIncidentCommentRequest updateRequest = new UpdateIncidentCommentRequest();
        updateRequest.setExpectedVersion(0L);
        updateRequest.setBody("Updated post-closure validation link");

        IncidentComment updated = commentService.updateComment(closed.getId(), created.getId(), updateRequest);
        IncidentCommentResponse updatedDto = new IncidentCommentResponse(updated);
        assertEquals(1L, updatedDto.getVersion());
        assertEquals("Updated post-closure validation link", updatedDto.getBody());
    }

    @Test
    void shouldPersistRepeatedReopenResolveCyclesAndMapDetachedIncidentResponseSafely() {
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Repeated Reopen Cycle",
                "Verify milestone timestamps across committed transactions",
                Severity.P1,
                "Aslam",
                "Backend Engineer"
        ));
        Long incidentId = created.getId();

        workflowService.transitionStatus(
                incidentId, 0L, IncidentStatus.ACKNOWLEDGED, "Ack", "Aslam", ActorType.HUMAN);
        LocalDateTime firstAckAt = incidentRepository.findById(incidentId).orElseThrow().getAcknowledgedAt();
        assertNotNull(firstAckAt);

        workflowService.transitionStatus(
                incidentId, 1L, IncidentStatus.INVESTIGATING, "Investigate", "Aslam", ActorType.HUMAN);
        workflowService.transitionStatus(
                incidentId, 2L, IncidentStatus.IN_PROGRESS, "Fix", "Aslam", ActorType.HUMAN);
        Incident firstResolved = workflowService.transitionStatus(
                incidentId, 3L, IncidentStatus.RESOLVED, "Resolved 1", "Aslam", ActorType.HUMAN);
        IncidentResponse firstResolvedDto = new IncidentResponse(firstResolved);
        assertEquals(firstAckAt, firstResolvedDto.getAcknowledgedAt());
        assertNotNull(firstResolvedDto.getResolvedAt());
        assertNull(firstResolvedDto.getClosedAt());
        LocalDateTime firstResolvedAt = firstResolvedDto.getResolvedAt();

        // Reopen 1
        Incident reopened1 = workflowService.reopenIncident(
                incidentId, 4L, "Regression 1", "Priya", ActorType.HUMAN);
        IncidentResponse reopened1Dto = new IncidentResponse(reopened1);
        assertEquals(firstAckAt, reopened1Dto.getAcknowledgedAt());
        assertNull(reopened1Dto.getResolvedAt());

        // Resolve 2
        workflowService.transitionStatus(
                incidentId, 5L, IncidentStatus.IN_PROGRESS, "Fix 2", "Priya", ActorType.HUMAN);
        Incident secondResolved = workflowService.transitionStatus(
                incidentId, 6L, IncidentStatus.RESOLVED, "Resolved 2", "Priya", ActorType.HUMAN);
        IncidentResponse secondResolvedDto = new IncidentResponse(secondResolved);
        assertEquals(firstAckAt, secondResolvedDto.getAcknowledgedAt());
        assertNotNull(secondResolvedDto.getResolvedAt());
        assertFalse(secondResolvedDto.getResolvedAt().isBefore(firstResolvedAt));
        LocalDateTime secondResolvedAt = secondResolvedDto.getResolvedAt();

        // Reopen 2 -> Resolve 3 -> Update resolution -> Close
        workflowService.reopenIncident(incidentId, 7L, "Regression 2", "Priya", ActorType.HUMAN);
        workflowService.transitionStatus(
                incidentId, 8L, IncidentStatus.IN_PROGRESS, "Fix 3", "Priya", ActorType.HUMAN);
        Incident thirdResolved = workflowService.transitionStatus(
                incidentId, 9L, IncidentStatus.RESOLVED, "Resolved 3", "Priya", ActorType.HUMAN);
        assertFalse(thirdResolved.getResolvedAt().isBefore(secondResolvedAt));

        Incident withResolution = workflowService.updateResolution(
                incidentId, 10L, "Root cause confirmed", "Permanent fix deployed");
        IncidentResponse resolutionDto = new IncidentResponse(withResolution);
        assertEquals(11L, resolutionDto.getVersion());
        assertEquals("Root cause confirmed", resolutionDto.getRootCauseSummary());
        assertEquals("Permanent fix deployed", resolutionDto.getResolutionSummary());

        Incident closed = workflowService.transitionStatus(
                incidentId, 11L, IncidentStatus.CLOSED, "Closed", "Aslam", ActorType.HUMAN);
        IncidentResponse closedDto = new IncidentResponse(closed);
        assertEquals(firstAckAt, closedDto.getAcknowledgedAt());
        assertNotNull(closedDto.getResolvedAt());
        assertNotNull(closedDto.getClosedAt());
    }
}

