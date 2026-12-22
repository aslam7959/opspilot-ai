package com.opspilot.ai.incident.service;

import com.opspilot.ai.common.exception.IncidentNotFoundException;
import com.opspilot.ai.incident.dto.CreateIncidentCommentRequest;
import com.opspilot.ai.incident.dto.CreateIncidentRequest;
import com.opspilot.ai.incident.dto.UpdateIncidentCommentRequest;
import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.CommentType;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentComment;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;
import com.opspilot.ai.incident.repository.IncidentCommentRepository;
import com.opspilot.ai.incident.repository.IncidentRepository;
import com.opspilot.ai.organization.model.Organization;
import com.opspilot.ai.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({IncidentService.class, IncidentWorkflowService.class, IncidentCommentService.class})
class IncidentCommentServiceIntegrationTest {

    @Autowired
    private IncidentService incidentService;

    @Autowired
    private IncidentWorkflowService workflowService;

    @Autowired
    private IncidentCommentService commentService;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private IncidentCommentRepository commentRepository;

    @Autowired
    private TestEntityManager entityManager;

    private Organization defaultOrganization;

    @BeforeEach
    void setUp() {
        defaultOrganization = entityManager.persistAndFlush(
                new Organization("OpsPilot Test Org")
        );
        TenantContext.setCurrentOrganizationId(defaultOrganization.getId());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void shouldPersistIncidentMilestonesAndResolutionMetadataAcrossLifecycle() {
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Checkout Outage",
                "Orders failing with 503",
                Severity.P1,
                "Aslam",
                "Backend Engineer"
        ));
        entityManager.flush();
        Long incidentId = created.getId();
        entityManager.clear();

        workflowService.transitionStatus(
                incidentId, 0L, IncidentStatus.ACKNOWLEDGED, "On-call engaged", "Aslam", ActorType.HUMAN);
        entityManager.flush();
        entityManager.clear();

        Incident afterAck = incidentRepository.findById(incidentId).orElseThrow();
        assertNotNull(afterAck.getAcknowledgedAt());
        assertNull(afterAck.getResolvedAt());

        workflowService.transitionStatus(
                incidentId, 1L, IncidentStatus.INVESTIGATING, "Checking logs", "Aslam", ActorType.HUMAN);
        entityManager.flush();
        workflowService.transitionStatus(
                incidentId, 2L, IncidentStatus.IN_PROGRESS, "Applying fix", "Aslam", ActorType.HUMAN);
        entityManager.flush();
        workflowService.transitionStatus(
                incidentId, 3L, IncidentStatus.RESOLVED, "Mitigated", "Aslam", ActorType.HUMAN);
        entityManager.flush();

        workflowService.updateResolution(
                incidentId,
                4L,
                "Connection leak in retry interceptor",
                "Reverted interceptor release and drained pool"
        );
        entityManager.flush();
        entityManager.clear();

        Incident resolved = incidentRepository.findById(incidentId).orElseThrow();
        assertNotNull(resolved.getAcknowledgedAt());
        assertNotNull(resolved.getResolvedAt());
        assertNull(resolved.getClosedAt());
        assertEquals("Connection leak in retry interceptor", resolved.getRootCauseSummary());
        assertEquals("Reverted interceptor release and drained pool", resolved.getResolutionSummary());

        workflowService.reopenIncident(incidentId, 5L, "Regression observed", "Priya", ActorType.HUMAN);
        entityManager.flush();
        entityManager.clear();

        Incident reopened = incidentRepository.findById(incidentId).orElseThrow();
        assertNotNull(reopened.getAcknowledgedAt());
        assertNull(reopened.getResolvedAt());
        assertEquals("Connection leak in retry interceptor", reopened.getRootCauseSummary());
    }

    @Test
    void shouldAddPaginateAndUpdateCommentsWithOptimisticLockingInH2() {
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Redis Evictions",
                "High cache miss ratio",
                Severity.P2,
                "Aslam",
                "Backend Engineer"
        ));
        entityManager.flush();
        Long incidentId = created.getId();

        CreateIncidentCommentRequest firstRequest = new CreateIncidentCommentRequest();
        firstRequest.setBody("Checking memory fragmentation");
        firstRequest.setAuthorName("Aslam");
        firstRequest.setAuthorType(ActorType.HUMAN);

        CreateIncidentCommentRequest secondRequest = new CreateIncidentCommentRequest();
        secondRequest.setCommentType(CommentType.AI_NOTE);
        secondRequest.setBody("Detected 4x key growth in session namespace");
        secondRequest.setAuthorName("ops-triage-agent");
        secondRequest.setAuthorType(ActorType.AI_AGENT);

        IncidentComment first = commentService.addComment(incidentId, firstRequest);
        IncidentComment second = commentService.addComment(incidentId, secondRequest);
        entityManager.flush();
        entityManager.clear();

        Page<IncidentComment> comments = commentService.getComments(incidentId, 0, 10);
        assertEquals(2, comments.getTotalElements());
        assertEquals(defaultOrganization.getId(), comments.getContent().get(0).getOrganizationId());
        assertEquals(CommentType.INVESTIGATION, comments.getContent().get(0).getCommentType());
        assertEquals(CommentType.AI_NOTE, comments.getContent().get(1).getCommentType());

        UpdateIncidentCommentRequest updateRequest = new UpdateIncidentCommentRequest();
        updateRequest.setExpectedVersion(0L);
        updateRequest.setBody("Confirmed eviction caused by missing TTL on session keys");
        updateRequest.setCommentType(CommentType.RESOLUTION);

        commentService.updateComment(incidentId, first.getId(), updateRequest);
        entityManager.flush();
        entityManager.clear();

        IncidentComment updated = commentRepository.findById(first.getId()).orElseThrow();
        assertEquals(1L, updated.getVersion());
        assertEquals("Confirmed eviction caused by missing TTL on session keys", updated.getBody());
        assertEquals(CommentType.RESOLUTION, updated.getCommentType());

        // Stale version update must fail
        UpdateIncidentCommentRequest staleRequest = new UpdateIncidentCommentRequest();
        staleRequest.setExpectedVersion(0L);
        staleRequest.setBody("Stale overwrite");

        assertThrows(OptimisticLockingFailureException.class,
                () -> commentService.updateComment(incidentId, first.getId(), staleRequest));

        // Archived incident comments stay readable, while new writes are rejected
        incidentService.deleteIncident(incidentId);
        entityManager.flush();
        entityManager.clear();

        assertEquals(2, commentService.getComments(incidentId, 0, 10).getTotalElements());
        assertThrows(IncidentNotFoundException.class,
                () -> commentService.addComment(incidentId, firstRequest));
        assertNotNull(second.getId());
    }
}

