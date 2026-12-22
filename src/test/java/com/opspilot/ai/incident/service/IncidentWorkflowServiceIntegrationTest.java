package com.opspilot.ai.incident.service;

import com.opspilot.ai.common.exception.IncidentNotFoundException;
import com.opspilot.ai.incident.dto.CreateIncidentRequest;
import com.opspilot.ai.incident.dto.IncidentHistoryResponse;
import com.opspilot.ai.incident.dto.IncidentResponse;
import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentEventType;
import com.opspilot.ai.incident.model.IncidentHistory;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;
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
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

@SpringBootTest
@ActiveProfiles("test")
class IncidentWorkflowServiceIntegrationTest {

    @Autowired
    private IncidentWorkflowService workflowService;

    @Autowired
    private IncidentService incidentService;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private OrganizationRepository organizationRepository;

    @MockitoSpyBean
    private IncidentHistoryRepository incidentHistoryRepository;

    private Organization defaultOrganization;

    @BeforeEach
    void setUp() {
        defaultOrganization = organizationRepository.saveAndFlush(
                new Organization("OpsPilot Test Org")
        );
        TenantContext.setCurrentOrganizationId(defaultOrganization.getId());
    }

    @AfterEach
    void cleanUp() {
        TenantContext.clear();
        reset(incidentHistoryRepository);
        incidentHistoryRepository.deleteAll();
        incidentRepository.deleteAll();
        organizationRepository.deleteAll();
    }

    // -------------------------------------------------------------------------
    // 1. Status transition
    // -------------------------------------------------------------------------

    @Test
    void shouldPersistStatusTransitionAndStatusChangedHistory() {

        // Arrange
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Database Connection Failure",
                "Primary database pool exhausted",
                Severity.P1,
                "Aslam",
                "Backend Engineer"
        ));
        Long incidentId = created.getId();

        // Act — runs inside IncidentWorkflowService's own @Transactional boundary
        workflowService.transitionStatus(
                incidentId,
                0L,
                IncidentStatus.INVESTIGATING,
                "APM traces confirm DB pool saturation",
                "Aslam",
                ActorType.HUMAN
        );

        // Assert — reload in a fresh transaction/persistence context from H2
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals(IncidentStatus.INVESTIGATING, reloaded.getStatus());

        Page<IncidentHistory> historyPage = workflowService.getIncidentHistory(incidentId, 0, 10);
        assertEquals(2, historyPage.getTotalElements());

        List<IncidentHistory> statusEvents = historyPage.getContent().stream()
                .filter(h -> h.getEventType() == IncidentEventType.STATUS_CHANGED)
                .toList();
        assertEquals(1, statusEvents.size());

        IncidentHistory statusEvent = statusEvents.get(0);
        assertEquals(incidentId, statusEvent.getIncident().getId());
        assertEquals(defaultOrganization.getId(), statusEvent.getOrganizationId());
        assertEquals(IncidentStatus.REPORTED, statusEvent.getPreviousStatus());
        assertEquals(IncidentStatus.INVESTIGATING, statusEvent.getNewStatus());
        assertEquals("APM traces confirm DB pool saturation", statusEvent.getReason());
        assertEquals("Aslam", statusEvent.getActorName());
        assertEquals(ActorType.HUMAN, statusEvent.getActorType());
        assertNotNull(statusEvent.getChangedAt());
    }

    // -------------------------------------------------------------------------
    // 2. Reopen
    // -------------------------------------------------------------------------

    @Test
    void shouldPersistReopenOfResolvedIncidentAndReopenedHistory() {

        // Arrange
        Incident resolved = incidentRepository.saveAndFlush(new Incident(
                "Payment Gateway Timeout",
                "Checkout API timing out",
                Severity.P1,
                IncidentStatus.RESOLVED,
                "Aslam",
                "Backend Engineer",
                defaultOrganization
        ));
        Long incidentId = resolved.getId();

        // Act
        workflowService.reopenIncident(
                incidentId,
                0L,
                "Error rate spiked again after hotfix deployment",
                "Priya",
                ActorType.HUMAN
        );

        // Assert — reload directly from H2 in a fresh persistence context
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals(IncidentStatus.INVESTIGATING, reloaded.getStatus());

        Page<IncidentHistory> historyPage = workflowService.getIncidentHistory(incidentId, 0, 10);
        assertEquals(1, historyPage.getTotalElements());

        IncidentHistory reopenEvent = historyPage.getContent().get(0);
        assertEquals(incidentId, reopenEvent.getIncident().getId());
        assertEquals(defaultOrganization.getId(), reopenEvent.getOrganizationId());
        assertEquals(IncidentEventType.REOPENED, reopenEvent.getEventType());
        assertEquals(IncidentStatus.RESOLVED, reopenEvent.getPreviousStatus());
        assertEquals(IncidentStatus.INVESTIGATING, reopenEvent.getNewStatus());
        assertEquals("Error rate spiked again after hotfix deployment", reopenEvent.getReason());
        assertEquals("Priya", reopenEvent.getActorName());
        assertEquals(ActorType.HUMAN, reopenEvent.getActorType());
        assertNotNull(reopenEvent.getChangedAt());
    }

    // -------------------------------------------------------------------------
    // 3. Reassignment
    // -------------------------------------------------------------------------

    @Test
    void shouldPersistReassignmentAndReassignedHistory() {

        // Arrange
        Incident incident = incidentRepository.saveAndFlush(new Incident(
                "Cache Cluster Degradation",
                "Redis eviction rate elevated",
                Severity.P2,
                IncidentStatus.INVESTIGATING,
                "Aslam",
                "Backend Engineer",
                defaultOrganization
        ));
        Long incidentId = incident.getId();

        // Act
        workflowService.reassignIncident(
                incidentId,
                0L,
                "  Priya  ",
                "  Senior SRE  ",
                "Shift handoff to on-call SRE",
                "Aslam",
                ActorType.HUMAN
        );

        // Assert — reload directly from H2
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals("Priya", reloaded.getAssigneeName());
        assertEquals("Senior SRE", reloaded.getAssigneeRole());

        Page<IncidentHistory> historyPage = workflowService.getIncidentHistory(incidentId, 0, 10);
        assertEquals(1, historyPage.getTotalElements());

        IncidentHistory reassignEvent = historyPage.getContent().get(0);
        assertEquals(incidentId, reassignEvent.getIncident().getId());
        assertEquals(defaultOrganization.getId(), reassignEvent.getOrganizationId());
        assertEquals(IncidentEventType.REASSIGNED, reassignEvent.getEventType());
        assertEquals("Aslam", reassignEvent.getPreviousAssigneeName());
        assertEquals("Backend Engineer", reassignEvent.getPreviousAssigneeRole());
        assertEquals("Priya", reassignEvent.getNewAssigneeName());
        assertEquals("Senior SRE", reassignEvent.getNewAssigneeRole());
        assertEquals("Shift handoff to on-call SRE", reassignEvent.getReason());
        assertEquals("Aslam", reassignEvent.getActorName());
        assertEquals(ActorType.HUMAN, reassignEvent.getActorType());
        assertNotNull(reassignEvent.getChangedAt());
    }

    // -------------------------------------------------------------------------
    // 4. No-op reassignment
    // -------------------------------------------------------------------------

    @Test
    void shouldNotCreateAdditionalHistoryRowForNormalizedIdenticalReassignment() {

        // Arrange
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "API Latency Alert",
                "p99 latency above threshold",
                Severity.P2,
                "Aslam",
                "Backend Engineer"
        ));
        Long incidentId = created.getId();

        // Act
        workflowService.reassignIncident(
                incidentId,
                0L,
                "   Aslam   ",
                "   Backend Engineer   ",
                "No-op reassignment with whitespace",
                "Aslam",
                ActorType.HUMAN
        );

        // Assert — assignee unchanged and only the initial CREATED history row exists
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals("Aslam", reloaded.getAssigneeName());
        assertEquals("Backend Engineer", reloaded.getAssigneeRole());

        Page<IncidentHistory> historyPage = workflowService.getIncidentHistory(incidentId, 0, 10);
        assertEquals(1, historyPage.getTotalElements());
        assertEquals(IncidentEventType.CREATED, historyPage.getContent().get(0).getEventType());
    }

    // -------------------------------------------------------------------------
    // 5. Archived incident protection
    // -------------------------------------------------------------------------

    @Test
    void shouldRejectTransitionReopenAndReassignmentForArchivedIncidentWithoutCreatingHistory() {

        // Arrange — persist a RESOLVED incident and archive it via IncidentService
        Incident resolved = incidentRepository.saveAndFlush(new Incident(
                "Resolved Archived Outage",
                "Already resolved before archival",
                Severity.P1,
                IncidentStatus.RESOLVED,
                "Aslam",
                "Backend Engineer",
                defaultOrganization
        ));
        Long incidentId = resolved.getId();
        incidentService.deleteIncident(incidentId);

        long historyCountBefore = workflowService.getIncidentHistory(incidentId, 0, 10).getTotalElements();
        assertEquals(1, historyCountBefore);

        // Act & Assert — all three workflow mutations must reject the archived incident
        assertThrows(
                IncidentNotFoundException.class,
                () -> workflowService.transitionStatus(
                        incidentId, 1L, IncidentStatus.CLOSED, "Should fail", "Aslam", ActorType.HUMAN
                )
        );
        assertThrows(
                IncidentNotFoundException.class,
                () -> workflowService.reopenIncident(
                        incidentId, 1L, "Should fail", "Priya", ActorType.HUMAN
                )
        );
        assertThrows(
                IncidentNotFoundException.class,
                () -> workflowService.reassignIncident(
                        incidentId, 1L, "Priya", "Senior SRE", "Should fail", "Aslam", ActorType.HUMAN
                )
        );

        // Verify persisted incident state and history count remain completely unchanged
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertNotNull(reloaded.getArchivedAt());
        assertEquals(IncidentStatus.RESOLVED, reloaded.getStatus());
        assertEquals("Aslam", reloaded.getAssigneeName());
        assertEquals("Backend Engineer", reloaded.getAssigneeRole());

        long historyCountAfter = workflowService.getIncidentHistory(incidentId, 0, 10).getTotalElements();
        assertEquals(historyCountBefore, historyCountAfter);
    }

    // -------------------------------------------------------------------------
    // 6. Archived history accessibility
    // -------------------------------------------------------------------------

    @Test
    void shouldAllowRetrievingHistoryForArchivedIncident() {

        // Arrange
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Audit Trail Incident",
                "Full lifecycle before archival",
                Severity.P2,
                "Aslam",
                "Backend Engineer"
        ));
        Long incidentId = created.getId();

        workflowService.transitionStatus(
                incidentId,
                0L,
                IncidentStatus.INVESTIGATING,
                "Started investigation",
                "Aslam",
                ActorType.HUMAN
        );
        incidentService.deleteIncident(incidentId);

        // Act
        Page<IncidentHistory> historyPage = workflowService.getIncidentHistory(incidentId, 0, 10);

        // Assert
        assertEquals(3, historyPage.getTotalElements());
        List<IncidentEventType> eventTypes = historyPage.getContent().stream()
                .map(IncidentHistory::getEventType)
                .toList();
        assertTrue(eventTypes.containsAll(List.of(
                IncidentEventType.CREATED,
                IncidentEventType.STATUS_CHANGED,
                IncidentEventType.ARCHIVED
        )));
    }

    // -------------------------------------------------------------------------
    // 7. Transaction rollback (verified against actual H2 database state)
    // -------------------------------------------------------------------------

    @Test
    void shouldRollBackStatusTransitionWhenHistoryPersistenceFails() {

        // Arrange
        Incident incident = incidentRepository.saveAndFlush(new Incident(
                "Status Rollback Check",
                "Status must remain REPORTED if history save fails",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam",
                "Backend Engineer",
                defaultOrganization
        ));
        Long incidentId = incident.getId();

        doThrow(new RuntimeException("Simulated status history failure"))
                .when(incidentHistoryRepository)
                .save(any(IncidentHistory.class));

        // Act
        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> workflowService.transitionStatus(
                        incidentId,
                        0L,
                        IncidentStatus.INVESTIGATING,
                        "Attempting transition",
                        "Aslam",
                        ActorType.HUMAN
                )
        );

        // Assert — reload directly from H2 after resetting spy
        assertEquals("Simulated status history failure", exception.getMessage());

        reset(incidentHistoryRepository);
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals(IncidentStatus.REPORTED, reloaded.getStatus());

        Page<IncidentHistory> historyPage = incidentHistoryRepository
                .findByIncidentIdOrderByChangedAtDescIdDesc(incidentId, PageRequest.of(0, 10));
        assertEquals(0, historyPage.getTotalElements());
    }

    @Test
    void shouldRollBackReopenWhenHistoryPersistenceFails() {

        // Arrange
        Incident resolved = incidentRepository.saveAndFlush(new Incident(
                "Reopen Rollback Check",
                "Status must remain RESOLVED if reopen history save fails",
                Severity.P1,
                IncidentStatus.RESOLVED,
                "Aslam",
                "Backend Engineer",
                defaultOrganization
        ));
        Long incidentId = resolved.getId();

        doThrow(new RuntimeException("Simulated reopen history failure"))
                .when(incidentHistoryRepository)
                .save(any(IncidentHistory.class));

        // Act
        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> workflowService.reopenIncident(
                        incidentId,
                        0L,
                        "Regression detected",
                        "Priya",
                        ActorType.HUMAN
                )
        );

        // Assert — verify database state was rolled back to RESOLVED with zero history rows
        assertEquals("Simulated reopen history failure", exception.getMessage());

        reset(incidentHistoryRepository);
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals(IncidentStatus.RESOLVED, reloaded.getStatus());

        Page<IncidentHistory> historyPage = incidentHistoryRepository
                .findByIncidentIdOrderByChangedAtDescIdDesc(incidentId, PageRequest.of(0, 10));
        assertEquals(0, historyPage.getTotalElements());
    }

    @Test
    void shouldRollBackReassignmentWhenHistoryPersistenceFails() {

        // Arrange
        Incident incident = incidentRepository.saveAndFlush(new Incident(
                "Reassignment Rollback Check",
                "Assignee must remain unchanged if reassignment history save fails",
                Severity.P2,
                IncidentStatus.INVESTIGATING,
                "Aslam",
                "Backend Engineer",
                defaultOrganization
        ));
        Long incidentId = incident.getId();

        doThrow(new RuntimeException("Simulated reassignment history failure"))
                .when(incidentHistoryRepository)
                .save(any(IncidentHistory.class));

        // Act
        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> workflowService.reassignIncident(
                        incidentId,
                        0L,
                        "Priya",
                        "Senior SRE",
                        "Shift handoff",
                        "Aslam",
                        ActorType.HUMAN
                )
        );

        // Assert — verify database state was rolled back to original owner with zero history rows
        assertEquals("Simulated reassignment history failure", exception.getMessage());

        reset(incidentHistoryRepository);
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals("Aslam", reloaded.getAssigneeName());
        assertEquals("Backend Engineer", reloaded.getAssigneeRole());

        Page<IncidentHistory> historyPage = incidentHistoryRepository
                .findByIncidentIdOrderByChangedAtDescIdDesc(incidentId, PageRequest.of(0, 10));
        assertEquals(0, historyPage.getTotalElements());
    }

    // -------------------------------------------------------------------------
    // 8. Stage B — Workflow optimistic locking & detached DTO mapping (H2 + OSIV off)
    // -------------------------------------------------------------------------

    @Test
    void shouldRejectStaleExpectedVersionOnStatusTransitionAndLeaveDatabaseUnchanged() {

        // Arrange — create incident (version 0), transition to ACKNOWLEDGED (version 1)
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Stale Transition Check",
                "DB pool saturation",
                Severity.P1,
                "Aslam",
                "Backend Engineer"
        ));
        Long incidentId = created.getId();

        workflowService.transitionStatus(
                incidentId, 0L, IncidentStatus.ACKNOWLEDGED, "First transition", "Aslam", ActorType.HUMAN
        );

        // Act — stale client submits expectedVersion=0 while DB is at version 1
        OptimisticLockingFailureException exception = assertThrows(
                OptimisticLockingFailureException.class,
                () -> workflowService.transitionStatus(
                        incidentId, 0L, IncidentStatus.INVESTIGATING, "Stale client", "Priya", ActorType.HUMAN
                )
        );

        // Assert — status remains ACKNOWLEDGED, version remains 1, no extra history added
        assertEquals(
                "This incident was modified by another user. Please refresh and try again.",
                exception.getMessage()
        );
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals(IncidentStatus.ACKNOWLEDGED, reloaded.getStatus());
        assertEquals(1L, reloaded.getVersion());
        assertEquals(2, workflowService.getIncidentHistory(incidentId, 0, 10).getTotalElements());
    }

    @Test
    void shouldRejectStaleExpectedVersionOnReopenAndLeaveDatabaseUnchanged() {

        // Arrange — create RESOLVED incident (version 0), reassign (version 1)
        Incident resolved = incidentRepository.saveAndFlush(new Incident(
                "Stale Reopen Check",
                "Resolved incident",
                Severity.P1,
                IncidentStatus.RESOLVED,
                "Aslam",
                "Backend Engineer",
                defaultOrganization
        ));
        Long incidentId = resolved.getId();

        workflowService.reassignIncident(
                incidentId, 0L, "Priya", "Senior SRE", "Ownership update", "Aslam", ActorType.HUMAN
        );

        // Act — stale client tries to reopen with expectedVersion=0 while DB is at version 1
        assertThrows(
                OptimisticLockingFailureException.class,
                () -> workflowService.reopenIncident(
                        incidentId, 0L, "Stale reopen", "Aslam", ActorType.HUMAN
                )
        );

        // Assert — still RESOLVED at version 1 with only 1 REASSIGNED history row
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals(IncidentStatus.RESOLVED, reloaded.getStatus());
        assertEquals(1L, reloaded.getVersion());
        assertEquals(1, workflowService.getIncidentHistory(incidentId, 0, 10).getTotalElements());
    }

    @Test
    void shouldRejectStaleExpectedVersionOnReassignAndLeaveDatabaseUnchanged() {

        // Arrange — create incident (version 0), reassign to Priya (version 1)
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Stale Reassign Check",
                "Cache degradation",
                Severity.P2,
                "Aslam",
                "Backend Engineer"
        ));
        Long incidentId = created.getId();

        workflowService.reassignIncident(
                incidentId, 0L, "Priya", "Senior SRE", "First handoff", "Aslam", ActorType.HUMAN
        );

        // Act — stale client attempts reassignment with expectedVersion=0
        assertThrows(
                OptimisticLockingFailureException.class,
                () -> workflowService.reassignIncident(
                        incidentId, 0L, "Rahul", "Platform Engineer", "Stale handoff", "Aslam", ActorType.HUMAN
                )
        );

        // Assert — assignee remains Priya at version 1 with 2 history rows (CREATED + first REASSIGNED)
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals("Priya", reloaded.getAssigneeName());
        assertEquals("Senior SRE", reloaded.getAssigneeRole());
        assertEquals(1L, reloaded.getVersion());
        assertEquals(2, workflowService.getIncidentHistory(incidentId, 0, 10).getTotalElements());
    }

    @Test
    void shouldMapDetachedHistoryAndArchivedIncidentResponsesSafelyWithOpenInViewDisabled() {

        // Arrange — create and archive incident (both active and archived responses checked)
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Detached DTO Check",
                "Verify incidentId and archivedAt with open-in-view=false",
                Severity.P2,
                "Aslam",
                "Backend Engineer"
        ));
        Long incidentId = created.getId();

        IncidentResponse activeResponse = new IncidentResponse(created);
        assertNull(activeResponse.getArchivedAt());
        assertEquals(0L, activeResponse.getVersion());

        incidentService.deleteIncident(incidentId);

        // Act — retrieve history page (detached once readOnly transaction returns with OSIV disabled)
        Page<IncidentHistory> detachedHistoryPage = workflowService.getIncidentHistory(incidentId, 0, 10);
        List<IncidentHistoryResponse> historyResponses = detachedHistoryPage
                .map(IncidentHistoryResponse::new)
                .getContent();

        Incident archived = incidentRepository.findById(incidentId).orElseThrow();
        IncidentResponse archivedResponse = new IncidentResponse(archived);

        // Assert — incidentId mapped cleanly with zero lazy-loading failure; archivedAt populated
        assertEquals(2, historyResponses.size());
        assertTrue(historyResponses.stream().allMatch(r -> incidentId.equals(r.getIncidentId())));
        assertNotNull(archivedResponse.getArchivedAt());
        assertEquals(archived.getArchivedAt(), archivedResponse.getArchivedAt());
        assertEquals(1L, archivedResponse.getVersion());
    }
}
