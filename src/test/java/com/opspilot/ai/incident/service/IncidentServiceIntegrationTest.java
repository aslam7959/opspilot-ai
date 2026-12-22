package com.opspilot.ai.incident.service;

import com.opspilot.ai.common.exception.IncidentNotFoundException;
import com.opspilot.ai.incident.dto.CreateIncidentRequest;
import com.opspilot.ai.incident.dto.UpdateIncidentRequest;
import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentEventType;
import com.opspilot.ai.incident.model.IncidentHistory;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;
import com.opspilot.ai.incident.repository.IncidentHistoryRepository;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(IncidentService.class)
class IncidentServiceIntegrationTest {

    @Autowired
    private IncidentService incidentService;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private IncidentHistoryRepository incidentHistoryRepository;

    @Autowired
    private TestEntityManager entityManager;

    private Organization defaultOrganization;

    @BeforeEach
    void setUpTenantContext() {
        defaultOrganization = entityManager.persistAndFlush(
                new Organization("OpsPilot Test Org")
        );
        TenantContext.setCurrentOrganizationId(defaultOrganization.getId());
    }

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    // -------------------------------------------------------------------------
    // Group A — Create Incident
    // -------------------------------------------------------------------------

    @Test
    void shouldCreateIncidentWithDefaultReportedStatusAndPersistAllFields() {

        // Arrange
        CreateIncidentRequest request = new CreateIncidentRequest(
                "Database Connection Failure",
                "Primary database pool exhausted",
                Severity.P1,
                "Aslam",
                "Backend Engineer"
        );

        // Act
        Incident created = incidentService.createIncident(request);
        entityManager.flush();
        Long generatedId = created.getId();
        entityManager.clear();

        // Assert
        assertNotNull(generatedId);

        Incident persisted = incidentRepository.findById(generatedId).orElseThrow();
        assertEquals(generatedId, persisted.getId());
        assertEquals("Database Connection Failure", persisted.getTitle());
        assertEquals("Primary database pool exhausted", persisted.getDescription());
        assertEquals(Severity.P1, persisted.getSeverity());
        assertEquals(IncidentStatus.REPORTED, persisted.getStatus());
        assertEquals("Aslam", persisted.getAssigneeName());
        assertEquals("Backend Engineer", persisted.getAssigneeRole());
        assertNotNull(persisted.getCreatedAt());
        assertNotNull(persisted.getUpdatedAt());

        Page<IncidentHistory> historyPage =
                incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(
                        generatedId,
                        PageRequest.of(0, 10)
                );
        assertEquals(1, historyPage.getTotalElements());

        IncidentHistory createdHistory = historyPage.getContent().get(0);
        assertNotNull(createdHistory.getId());
        assertEquals(generatedId, createdHistory.getIncident().getId());
        assertEquals(defaultOrganization.getId(), createdHistory.getOrganizationId());
        assertEquals(IncidentEventType.CREATED, createdHistory.getEventType());
        assertNull(createdHistory.getPreviousStatus());
        assertEquals(IncidentStatus.REPORTED, createdHistory.getNewStatus());
        assertNull(createdHistory.getPreviousAssigneeName());
        assertNull(createdHistory.getPreviousAssigneeRole());
        assertEquals("Aslam", createdHistory.getNewAssigneeName());
        assertEquals("Backend Engineer", createdHistory.getNewAssigneeRole());
        assertNull(createdHistory.getReason());
        assertEquals("SYSTEM", createdHistory.getActorName());
        assertEquals(ActorType.SYSTEM, createdHistory.getActorType());
        assertNotNull(createdHistory.getChangedAt());
    }

    // -------------------------------------------------------------------------
    // Group B — Update Incident (Hibernate dirty checking)
    // -------------------------------------------------------------------------

    @Test
    void shouldUpdateExistingIncidentViaDirtyCheckingAndPreserveIdAndCreatedAt() {

        // Arrange
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Initial Alert",
                "Initial description",
                Severity.P3,
                "Aslam",
                "Backend Engineer"
        ));
        entityManager.flush();
        Long originalId = created.getId();
        LocalDateTime originalCreatedAt = created.getCreatedAt();
        entityManager.clear();

        UpdateIncidentRequest updateRequest = buildUpdateRequest(
                "Escalated Production Outage",
                "Customer checkout impacted",
                Severity.P1,
                "Rahul",
                "Staff SRE"
        );

        // Act — IncidentService.updateIncident mutates the managed entity without calling save()
        incidentService.updateIncident(originalId, updateRequest);
        entityManager.flush();
        entityManager.clear();

        // Assert — reload directly from H2 to prove dirty checking persisted the UPDATE
        Incident reloaded = incidentRepository.findById(originalId).orElseThrow();
        assertEquals(originalId, reloaded.getId());
        assertEquals(1L, reloaded.getVersion());
        assertEquals("Escalated Production Outage", reloaded.getTitle());
        assertEquals("Customer checkout impacted", reloaded.getDescription());
        assertEquals(Severity.P1, reloaded.getSeverity());
        assertEquals(IncidentStatus.REPORTED, reloaded.getStatus());
        assertEquals("Rahul", reloaded.getAssigneeName());
        assertEquals("Staff SRE", reloaded.getAssigneeRole());
        assertEquals(originalCreatedAt, reloaded.getCreatedAt());
        assertNotNull(reloaded.getUpdatedAt());
        assertFalse(reloaded.getUpdatedAt().isBefore(originalCreatedAt));
    }

    @Test
    void shouldRejectStaleExpectedVersionUpdateAndPreservePersistedFieldsInDatabase() {

        // Arrange — create incident (version 0) and perform a valid first update (version 0 -> 1)
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Initial Alert",
                "Initial description",
                Severity.P3,
                "Aslam",
                "Backend Engineer"
        ));
        entityManager.flush();
        Long incidentId = created.getId();
        Long initialVersion = created.getVersion();
        assertEquals(0L, initialVersion);
        entityManager.clear();

        UpdateIncidentRequest firstUpdate = buildUpdateRequest(
                "First Valid Update",
                "Updated by engineer A",
                Severity.P2,
                "Priya",
                "Senior SRE"
        );
        firstUpdate.setExpectedVersion(initialVersion);
        incidentService.updateIncident(incidentId, firstUpdate);
        entityManager.flush();
        entityManager.clear();

        // Act — client B submits a stale expectedVersion (0) while DB is already at version 1
        UpdateIncidentRequest staleUpdate = buildUpdateRequest(
                "Stale Overwrite Attempt",
                "Should not be persisted",
                Severity.P1,
                "Rahul",
                "Staff SRE"
        );
        staleUpdate.setExpectedVersion(initialVersion);

        OptimisticLockingFailureException exception = assertThrows(
                OptimisticLockingFailureException.class,
                () -> incidentService.updateIncident(incidentId, staleUpdate)
        );
        entityManager.flush();
        entityManager.clear();

        // Assert — conflict thrown and database record remains completely unchanged at version 1
        assertEquals(
                "This incident was modified by another user. Please refresh and try again.",
                exception.getMessage()
        );
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals(1L, reloaded.getVersion());
        assertEquals("First Valid Update", reloaded.getTitle());
        assertEquals("Updated by engineer A", reloaded.getDescription());
        assertEquals(Severity.P2, reloaded.getSeverity());
        assertEquals("Priya", reloaded.getAssigneeName());
        assertEquals("Senior SRE", reloaded.getAssigneeRole());
    }

    @Test
    void shouldPersistExactlyOneReassignedHistoryEventWhenAssigneeChangesDuringUpdate() {

        // Arrange
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Payment Latency Spike",
                "Checkout API p99 elevated",
                Severity.P2,
                "Aslam",
                "Backend Engineer"
        ));
        entityManager.flush();
        Long incidentId = created.getId();
        entityManager.clear();

        UpdateIncidentRequest request = buildUpdateRequest(
                "Payment Latency Spike — Escalated",
                "Checkout API p99 critical",
                Severity.P1,
                "Priya",
                "Senior SRE"
        );
        request.setExpectedVersion(0L);
        request.setReason("Handoff to on-call SRE");
        request.setActorName("Aslam");
        request.setActorType(ActorType.HUMAN);

        // Act
        incidentService.updateIncident(incidentId, request);
        entityManager.flush();
        entityManager.clear();

        // Assert
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals("Payment Latency Spike — Escalated", reloaded.getTitle());
        assertEquals("Priya", reloaded.getAssigneeName());
        assertEquals("Senior SRE", reloaded.getAssigneeRole());
        assertEquals(1L, reloaded.getVersion());

        Page<IncidentHistory> historyPage = incidentHistoryRepository
                .findByIncidentIdOrderByChangedAtDescIdDesc(incidentId, PageRequest.of(0, 10));
        assertEquals(2, historyPage.getTotalElements());

        List<IncidentHistory> reassignedEvents = historyPage.getContent().stream()
                .filter(h -> h.getEventType() == IncidentEventType.REASSIGNED)
                .toList();
        assertEquals(1, reassignedEvents.size());

        IncidentHistory reassigned = reassignedEvents.get(0);
        assertEquals("Aslam", reassigned.getPreviousAssigneeName());
        assertEquals("Backend Engineer", reassigned.getPreviousAssigneeRole());
        assertEquals("Priya", reassigned.getNewAssigneeName());
        assertEquals("Senior SRE", reassigned.getNewAssigneeRole());
        assertEquals("Handoff to on-call SRE", reassigned.getReason());
        assertEquals("Aslam", reassigned.getActorName());
        assertEquals(ActorType.HUMAN, reassigned.getActorType());
        assertNotNull(reassigned.getChangedAt());
    }

    @Test
    void shouldNotCreateAdditionalHistoryWhenUpdatingDetailsWithoutChangingAssignee() {

        // Arrange
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Initial Alert",
                "Initial description",
                Severity.P3,
                "Aslam",
                "Backend Engineer"
        ));
        entityManager.flush();
        Long incidentId = created.getId();
        entityManager.clear();

        UpdateIncidentRequest request = buildUpdateRequest(
                "Updated Alert Details",
                "Refined impact description",
                Severity.P2,
                "  Aslam  ",
                "  Backend Engineer  "
        );
        request.setExpectedVersion(0L);

        // Act
        incidentService.updateIncident(incidentId, request);
        entityManager.flush();
        entityManager.clear();

        // Assert — details persisted, version incremented, only original CREATED history exists
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals("Updated Alert Details", reloaded.getTitle());
        assertEquals("Refined impact description", reloaded.getDescription());
        assertEquals(Severity.P2, reloaded.getSeverity());
        assertEquals(1L, reloaded.getVersion());

        Page<IncidentHistory> historyPage = incidentHistoryRepository
                .findByIncidentIdOrderByChangedAtDescIdDesc(incidentId, PageRequest.of(0, 10));
        assertEquals(1, historyPage.getTotalElements());
        assertEquals(IncidentEventType.CREATED, historyPage.getContent().get(0).getEventType());
    }

    @Test
    void shouldPersistDetailUpdateForClosedIncidentWithoutReassignment() {

        // Arrange
        Incident closed = incidentRepository.saveAndFlush(new Incident(
                "Closed Outage",
                "Initial summary",
                Severity.P2,
                IncidentStatus.CLOSED,
                "Aslam",
                "Backend Engineer",
                defaultOrganization
        ));
        Long incidentId = closed.getId();
        entityManager.clear();

        UpdateIncidentRequest request = buildUpdateRequest(
                "Closed Outage — RCA Complete",
                "Final root-cause analysis attached",
                Severity.P3,
                "Aslam",
                "Backend Engineer"
        );
        request.setExpectedVersion(0L);

        // Act
        incidentService.updateIncident(incidentId, request);
        entityManager.flush();
        entityManager.clear();

        // Assert
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals("Closed Outage — RCA Complete", reloaded.getTitle());
        assertEquals("Final root-cause analysis attached", reloaded.getDescription());
        assertEquals(Severity.P3, reloaded.getSeverity());
        assertEquals(IncidentStatus.CLOSED, reloaded.getStatus());
        assertEquals(1L, reloaded.getVersion());
        assertEquals(0, incidentHistoryRepository.count());
    }

    @Test
    void shouldThrowIncidentNotFoundExceptionWhenUpdatingNonExistentIncident() {

        // Arrange
        UpdateIncidentRequest updateRequest = buildUpdateRequest(
                "Updated Title",
                "Updated description",
                Severity.P2,
                "Rahul",
                "Backend Engineer"
        );

        // Act & Assert
        IncidentNotFoundException exception = assertThrows(
                IncidentNotFoundException.class,
                () -> incidentService.updateIncident(999_999L, updateRequest)
        );
        assertEquals("Incident not found with ID: 999999", exception.getMessage());
    }

    // -------------------------------------------------------------------------
    // Group C — Delete Incident
    // -------------------------------------------------------------------------

    @Test
    void shouldDeleteExistingIncidentFromDatabase() {

        // Arrange
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Transient Alert",
                "Resolved automatically",
                Severity.P4,
                "Aslam",
                "Backend Engineer"
        ));
        entityManager.flush();
        Long id = created.getId();
        entityManager.clear();

        assertTrue(incidentRepository.existsById(id));

        // Act — deleteIncident archives instead of physically deleting
        incidentService.deleteIncident(id);
        entityManager.flush();
        entityManager.clear();

        // Assert — row remains persisted with archivedAt set, excluded from active lookup
        Incident archived = incidentRepository.findById(id).orElseThrow();
        assertNotNull(archived.getArchivedAt());

        assertThrows(
                IncidentNotFoundException.class,
                () -> incidentService.getIncidentById(id)
        );

        // Verify both CREATED and ARCHIVED history records remain persisted
        Page<IncidentHistory> historyPage =
                incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(
                        id,
                        PageRequest.of(0, 10)
                );
        assertEquals(2, historyPage.getTotalElements());

        List<IncidentHistory> archivedEvents = historyPage.getContent().stream()
                .filter(h -> h.getEventType() == IncidentEventType.ARCHIVED)
                .toList();
        assertEquals(1, archivedEvents.size());

        IncidentHistory archivedEvent = archivedEvents.get(0);
        assertEquals(id, archivedEvent.getIncident().getId());
        assertEquals("SYSTEM", archivedEvent.getActorName());
        assertEquals(ActorType.SYSTEM, archivedEvent.getActorType());
        assertEquals("Incident archived", archivedEvent.getReason());
        assertNotNull(archivedEvent.getChangedAt());

        assertTrue(historyPage.getContent().stream()
                .anyMatch(h -> h.getEventType() == IncidentEventType.CREATED));
    }

    @Test
    void shouldThrowIncidentNotFoundExceptionWhenDeletingNonExistentIncident() {

        // Act & Assert
        IncidentNotFoundException exception = assertThrows(
                IncidentNotFoundException.class,
                () -> incidentService.deleteIncident(999_999L)
        );
        assertEquals("Incident not found with ID: 999999", exception.getMessage());
    }

    // -------------------------------------------------------------------------
    // Group D — Retrieve Incidents
    // -------------------------------------------------------------------------

    @Test
    void shouldRetrieveAllPersistedIncidents() {

        // Arrange
        persistIncident("API Latency Spike", Severity.P2, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Auth Service Down", Severity.P1, IncidentStatus.INVESTIGATING, "Rahul");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentService.getAllIncidents();

        // Assert
        assertEquals(2, results.size());
        List<String> titles = results.stream().map(Incident::getTitle).toList();
        assertTrue(titles.containsAll(List.of("API Latency Spike", "Auth Service Down")));
    }

    @Test
    void shouldRetrievePersistedIncidentById() {

        // Arrange
        Incident persisted = persistIncident(
                "Payment Webhook Failure",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                "Priya"
        );
        entityManager.flush();
        Long id = persisted.getId();
        entityManager.clear();

        // Act
        Incident found = incidentService.getIncidentById(id);

        // Assert
        assertEquals(id, found.getId());
        assertEquals("Payment Webhook Failure", found.getTitle());
        assertEquals(Severity.P1, found.getSeverity());
        assertEquals(IncidentStatus.INVESTIGATING, found.getStatus());
        assertEquals("Priya", found.getAssigneeName());
    }

    @Test
    void shouldThrowIncidentNotFoundExceptionWhenGettingUnknownId() {

        // Act & Assert
        IncidentNotFoundException exception = assertThrows(
                IncidentNotFoundException.class,
                () -> incidentService.getIncidentById(999_999L)
        );
        assertEquals("Incident not found with ID: 999999", exception.getMessage());
    }

    // -------------------------------------------------------------------------
    // Group E — Filtering
    // -------------------------------------------------------------------------

    @Test
    void shouldFilterIncidentsBySeverity() {

        // Arrange
        persistIncident("Critical DB Outage", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Critical API Outage", Severity.P1, IncidentStatus.INVESTIGATING, "Rahul");
        persistIncident("Minor Dashboard Glitch", Severity.P3, IncidentStatus.REPORTED, "Priya");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentService.getIncidentsBySeverity(Severity.P1);

        // Assert
        assertEquals(2, results.size());
        assertTrue(results.stream().allMatch(i -> i.getSeverity() == Severity.P1));
        assertFalse(results.stream().anyMatch(i -> "Minor Dashboard Glitch".equals(i.getTitle())));
    }

    @Test
    void shouldFilterIncidentsByStatus() {

        // Arrange
        persistIncident("Active Investigation", Severity.P1, IncidentStatus.INVESTIGATING, "Aslam");
        persistIncident("New Report", Severity.P1, IncidentStatus.REPORTED, "Rahul");
        persistIncident("Closed Alert", Severity.P4, IncidentStatus.CLOSED, "Priya");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentService.getIncidentsByStatus(IncidentStatus.INVESTIGATING);

        // Assert
        assertEquals(1, results.size());
        assertEquals("Active Investigation", results.get(0).getTitle());
    }

    @Test
    void shouldFilterIncidentsBySeverityAndStatus() {

        // Arrange
        persistIncident("Exact Match", Severity.P1, IncidentStatus.INVESTIGATING, "Aslam");
        persistIncident("Wrong Status", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Wrong Severity", Severity.P2, IncidentStatus.INVESTIGATING, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentService.getIncidentsBySeverityAndStatus(
                Severity.P1,
                IncidentStatus.INVESTIGATING
        );

        // Assert
        assertEquals(1, results.size());
        assertEquals("Exact Match", results.get(0).getTitle());
    }

    @Test
    void shouldFilterIncidentsByAssigneeName() {

        // Arrange
        persistIncident("Aslam Alert 1", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Aslam Alert 2", Severity.P2, IncidentStatus.IN_PROGRESS, "Aslam");
        persistIncident("Rahul Alert", Severity.P1, IncidentStatus.REPORTED, "Rahul");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentService.getIncidentsByAssigneeName("Aslam");

        // Assert
        assertEquals(2, results.size());
        assertTrue(results.stream().allMatch(i -> "Aslam".equals(i.getAssigneeName())));
        assertFalse(results.stream().anyMatch(i -> "Rahul Alert".equals(i.getTitle())));
    }

    @Test
    void shouldFilterByMultipleCriteriaUsingDynamicSpecifications() {

        // Arrange
        persistIncident("Target Incident", Severity.P1, IncidentStatus.INVESTIGATING, "Aslam");
        persistIncident("Wrong Severity", Severity.P2, IncidentStatus.INVESTIGATING, "Aslam");
        persistIncident("Wrong Status", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Wrong Assignee", Severity.P1, IncidentStatus.INVESTIGATING, "Rahul");
        entityManager.flush();
        entityManager.clear();

        // Act — verifies dynamic Specification composition and assignee trimming
        List<Incident> results = incidentService.filterIncidents(
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                "  Aslam  "
        );

        // Assert
        assertEquals(1, results.size());
        assertEquals("Target Incident", results.get(0).getTitle());
    }

    @Test
    void shouldSearchIncidentsByPartialTitleCaseInsensitively() {

        // Arrange
        persistIncident("Database Replication Lag", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Payment Gateway Timeout", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> page = incidentService.filterIncidents(
                null,
                null,
                null,
                0,
                10,
                "id",
                "desc",
                "  DATABASE  "
        );

        // Assert
        assertEquals(1, page.getTotalElements());
        assertEquals("Database Replication Lag", page.getContent().get(0).getTitle());
    }

    @Test
    void shouldReturnAllIncidentsWhenSearchingWithoutFilters() {

        // Arrange
        persistIncident("Incident One", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Incident Two", Severity.P2, IncidentStatus.INVESTIGATING, "Rahul");
        persistIncident("Incident Three", Severity.P3, IncidentStatus.RESOLVED, "Priya");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> listResults = incidentService.filterIncidents(null, null, null);
        Page<Incident> pageResults = incidentService.filterIncidents(
                null,
                null,
                null,
                0,
                10,
                "id",
                "desc",
                null
        );

        // Assert
        assertEquals(3, listResults.size());
        assertEquals(3, pageResults.getTotalElements());
        assertEquals(3, pageResults.getContent().size());
    }

    // -------------------------------------------------------------------------
    // Group F — Pagination and Sorting
    // -------------------------------------------------------------------------

    @Test
    void shouldRetrieveIncidentsPaginated() {

        // Arrange
        for (int i = 1; i <= 5; i++) {
            persistIncident("Incident " + i, Severity.P2, IncidentStatus.REPORTED, "Aslam");
        }
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> firstPage = incidentService.getIncidentsPaginated(0, 2);
        Page<Incident> lastPage = incidentService.getIncidentsPaginated(2, 2);

        // Assert
        assertEquals(2, firstPage.getContent().size());
        assertEquals(5, firstPage.getTotalElements());
        assertEquals(3, firstPage.getTotalPages());
        assertEquals(0, firstPage.getNumber());

        assertEquals(1, lastPage.getContent().size());
        assertEquals(5, lastPage.getTotalElements());
        assertEquals(2, lastPage.getNumber());
    }

    @Test
    void shouldFilterIncidentsWithPagination() {

        // Arrange
        persistIncident("P1 Outage 1", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("P1 Outage 2", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("P1 Outage 3", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("P2 Noise 1", Severity.P2, IncidentStatus.REPORTED, "Rahul");
        persistIncident("P3 Noise 2", Severity.P3, IncidentStatus.REPORTED, "Priya");
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> page = incidentService.filterIncidents(
                Severity.P1,
                null,
                null,
                0,
                2,
                "id",
                "asc",
                null
        );

        // Assert
        assertEquals(2, page.getContent().size());
        assertEquals(3, page.getTotalElements());
        assertEquals(2, page.getTotalPages());
        assertTrue(page.getContent().stream().allMatch(i -> i.getSeverity() == Severity.P1));
    }

    @Test
    void shouldSortFilteredIncidentsAscendingByTitle() {

        // Arrange
        persistIncident("Charlie Service Alert", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Alpha Auth Outage", Severity.P2, IncidentStatus.REPORTED, "Rahul");
        persistIncident("Bravo Billing Failure", Severity.P3, IncidentStatus.REPORTED, "Priya");
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> page = incidentService.filterIncidents(
                null,
                null,
                null,
                0,
                10,
                "title",
                "asc",
                null
        );

        // Assert
        List<String> titles = page.getContent().stream().map(Incident::getTitle).toList();
        assertEquals(
                List.of("Alpha Auth Outage", "Bravo Billing Failure", "Charlie Service Alert"),
                titles
        );
    }

    @Test
    void shouldSortFilteredIncidentsDescendingById() {

        // Arrange
        Long firstId = persistIncident("First", Severity.P1, IncidentStatus.REPORTED, "Aslam").getId();
        Long secondId = persistIncident("Second", Severity.P2, IncidentStatus.REPORTED, "Rahul").getId();
        Long thirdId = persistIncident("Third", Severity.P3, IncidentStatus.REPORTED, "Priya").getId();
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> page = incidentService.filterIncidents(
                null,
                null,
                null,
                0,
                10,
                "id",
                "desc",
                null
        );

        // Assert
        List<Long> ids = page.getContent().stream().map(Incident::getId).toList();
        assertEquals(List.of(thirdId, secondId, firstId), ids);
    }

    @Test
    void shouldCombineFilteringPaginationAndSorting() {

        // Arrange
        persistIncident("DB Zeta Failure", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("DB Alpha Failure", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("DB Middle Failure", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("DB Ignored P2", Severity.P2, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Cache Timeout", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> firstPage = incidentService.filterIncidents(
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam",
                0,
                2,
                "title",
                "asc",
                "db"
        );
        Page<Incident> secondPage = incidentService.filterIncidents(
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam",
                1,
                2,
                "title",
                "asc",
                "db"
        );

        // Assert
        assertEquals(3, firstPage.getTotalElements());
        assertEquals(2, firstPage.getTotalPages());
        assertEquals(
                List.of("DB Alpha Failure", "DB Middle Failure"),
                firstPage.getContent().stream().map(Incident::getTitle).toList()
        );
        assertEquals(
                List.of("DB Zeta Failure"),
                secondPage.getContent().stream().map(Incident::getTitle).toList()
        );
    }

    @Test
    void shouldReturnEmptyPageWhenFiltersMatchNoIncidents() {

        // Arrange
        persistIncident("Database Connection Failure", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> page = incidentService.filterIncidents(
                Severity.P4,
                IncidentStatus.CLOSED,
                "UnknownAssignee",
                0,
                10,
                "id",
                "desc",
                "NoMatch"
        );

        // Assert
        assertTrue(page.getContent().isEmpty());
        assertEquals(0, page.getTotalElements());
        assertEquals(0, page.getTotalPages());
    }

    @Test
    void shouldReturnEmptyContentForOutOfRangePage() {

        // Arrange
        persistIncident("Incident A", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Incident B", Severity.P2, IncidentStatus.REPORTED, "Rahul");
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> page = incidentService.filterIncidents(
                null,
                null,
                null,
                5,
                2,
                "id",
                "desc",
                null
        );

        // Assert
        assertTrue(page.getContent().isEmpty());
        assertEquals(2, page.getTotalElements());
        assertEquals(1, page.getTotalPages());
        assertEquals(5, page.getNumber());
    }

    // -------------------------------------------------------------------------
    // Group G — Archival, Active Exclusion & Archived Retrieval
    // -------------------------------------------------------------------------

    @Test
    void shouldThrowIncidentNotFoundExceptionWhenArchivingAlreadyArchivedIncident() {

        // Arrange
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Already Archived Alert",
                "Will be archived twice",
                Severity.P2,
                "Aslam",
                "Backend Engineer"
        ));
        entityManager.flush();
        Long id = created.getId();
        entityManager.clear();

        incidentService.deleteIncident(id);
        entityManager.flush();
        entityManager.clear();

        // Act & Assert
        IncidentNotFoundException exception = assertThrows(
                IncidentNotFoundException.class,
                () -> incidentService.deleteIncident(id)
        );
        assertEquals("Incident not found with ID: " + id, exception.getMessage());

        Page<IncidentHistory> historyPage =
                incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(
                        id,
                        PageRequest.of(0, 10)
                );
        assertEquals(2, historyPage.getTotalElements());
    }

    @Test
    void shouldExcludeArchivedIncidentsFromGetAllIncidents() {

        // Arrange
        persistIncident("Active Incident", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistArchivedIncident("Archived Incident", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentService.getAllIncidents();

        // Assert
        assertEquals(1, results.size());
        assertEquals("Active Incident", results.get(0).getTitle());
    }

    @Test
    void shouldExcludeArchivedIncidentFromGetIncidentById() {

        // Arrange
        Incident archived = persistArchivedIncident(
                "Archived Outage",
                Severity.P1,
                IncidentStatus.RESOLVED,
                "Aslam"
        );
        entityManager.flush();
        Long archivedId = archived.getId();
        entityManager.clear();

        // Act & Assert
        IncidentNotFoundException exception = assertThrows(
                IncidentNotFoundException.class,
                () -> incidentService.getIncidentById(archivedId)
        );
        assertEquals("Incident not found with ID: " + archivedId, exception.getMessage());
    }

    @Test
    void shouldRejectUpdatingArchivedIncident() {

        // Arrange
        Incident archived = persistArchivedIncident(
                "Archived Outage",
                Severity.P2,
                IncidentStatus.RESOLVED,
                "Aslam"
        );
        entityManager.flush();
        Long archivedId = archived.getId();
        entityManager.clear();

        UpdateIncidentRequest updateRequest = buildUpdateRequest(
                "Attempted Mutation",
                "Should not be applied",
                Severity.P1,
                "Rahul",
                "Staff SRE"
        );

        // Act & Assert
        IncidentNotFoundException exception = assertThrows(
                IncidentNotFoundException.class,
                () -> incidentService.updateIncident(archivedId, updateRequest)
        );
        assertEquals("Incident not found with ID: " + archivedId, exception.getMessage());

        Incident persisted = incidentRepository.findById(archivedId).orElseThrow();
        assertEquals("Archived Outage", persisted.getTitle());
        assertEquals("Aslam", persisted.getAssigneeName());
    }

    @Test
    void shouldExcludeArchivedIncidentsFromPagination() {

        // Arrange
        persistIncident("Active 1", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Active 2", Severity.P2, IncidentStatus.REPORTED, "Rahul");
        persistArchivedIncident("Archived 1", Severity.P1, IncidentStatus.RESOLVED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> page = incidentService.getIncidentsPaginated(0, 10);

        // Assert
        assertEquals(2, page.getTotalElements());
        assertEquals(2, page.getContent().size());
        assertTrue(page.getContent().stream().allMatch(i -> i.getArchivedAt() == null));
    }

    @Test
    void shouldExcludeArchivedIncidentsFromSeverityStatusAssigneeAndCombinedFilters() {

        // Arrange
        persistIncident("Active Match", Severity.P1, IncidentStatus.INVESTIGATING, "Aslam");
        persistArchivedIncident("Archived Match", Severity.P1, IncidentStatus.INVESTIGATING, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act & Assert
        List<Incident> bySeverity = incidentService.getIncidentsBySeverity(Severity.P1);
        assertEquals(1, bySeverity.size());
        assertEquals("Active Match", bySeverity.get(0).getTitle());

        List<Incident> byStatus = incidentService.getIncidentsByStatus(IncidentStatus.INVESTIGATING);
        assertEquals(1, byStatus.size());
        assertEquals("Active Match", byStatus.get(0).getTitle());

        List<Incident> bySeverityAndStatus = incidentService.getIncidentsBySeverityAndStatus(
                Severity.P1, IncidentStatus.INVESTIGATING
        );
        assertEquals(1, bySeverityAndStatus.size());
        assertEquals("Active Match", bySeverityAndStatus.get(0).getTitle());

        List<Incident> byAssignee = incidentService.getIncidentsByAssigneeName("Aslam");
        assertEquals(1, byAssignee.size());
        assertEquals("Active Match", byAssignee.get(0).getTitle());

        List<Incident> byCombined = incidentService.filterIncidents(
                Severity.P1, IncidentStatus.INVESTIGATING, "Aslam"
        );
        assertEquals(1, byCombined.size());
        assertEquals("Active Match", byCombined.get(0).getTitle());
    }

    @Test
    void shouldExcludeArchivedIncidentsFromFilteredAndSortedPagination() {

        // Arrange
        persistIncident("DB Beta Active", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("DB Alpha Active", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistArchivedIncident("DB AAA Archived", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> page = incidentService.filterIncidents(
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam",
                0,
                10,
                "title",
                "asc",
                "db"
        );

        // Assert
        assertEquals(2, page.getTotalElements());
        assertEquals(
                List.of("DB Alpha Active", "DB Beta Active"),
                page.getContent().stream().map(Incident::getTitle).toList()
        );
    }

    @Test
    void shouldReturnOnlyArchivedIncidents() {

        // Arrange
        persistIncident("Active Outage", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistArchivedIncident("Archived Outage 1", Severity.P2, IncidentStatus.RESOLVED, "Rahul");
        persistArchivedIncident("Archived Outage 2", Severity.P3, IncidentStatus.CLOSED, "Priya");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> archived = incidentService.getArchivedIncidents();

        // Assert
        assertEquals(2, archived.size());
        assertTrue(archived.stream().allMatch(i -> i.getArchivedAt() != null));
        List<String> titles = archived.stream().map(Incident::getTitle).toList();
        assertTrue(titles.containsAll(List.of("Archived Outage 1", "Archived Outage 2")));
        assertFalse(titles.contains("Active Outage"));
    }

    @Test
    void shouldReturnOnlyArchivedIncidentsWhenPaginated() {

        // Arrange
        persistIncident("Active Incident", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistArchivedIncident("Archived 1", Severity.P1, IncidentStatus.RESOLVED, "Aslam");
        persistArchivedIncident("Archived 2", Severity.P2, IncidentStatus.RESOLVED, "Rahul");
        persistArchivedIncident("Archived 3", Severity.P3, IncidentStatus.CLOSED, "Priya");
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> firstPage = incidentService.getArchivedIncidents(0, 2);
        Page<Incident> secondPage = incidentService.getArchivedIncidents(1, 2);

        // Assert
        assertEquals(3, firstPage.getTotalElements());
        assertEquals(2, firstPage.getTotalPages());
        assertEquals(2, firstPage.getContent().size());
        assertTrue(firstPage.getContent().stream().allMatch(i -> i.getArchivedAt() != null));

        assertEquals(1, secondPage.getContent().size());
        assertTrue(secondPage.getContent().stream().allMatch(i -> i.getArchivedAt() != null));
    }

    @Test
    void shouldReturnPaginatedActiveIncidentsOrderedByIdDescending() {

        // Arrange
        Incident first = persistIncident("Active 1", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        Incident second = persistIncident("Active 2", Severity.P2, IncidentStatus.REPORTED, "Rahul");
        Incident third = persistIncident("Active 3", Severity.P3, IncidentStatus.REPORTED, "Priya");
        entityManager.flush();
        Long id1 = first.getId();
        Long id2 = second.getId();
        Long id3 = third.getId();
        entityManager.clear();

        // Act
        Page<Incident> page0 = incidentService.getIncidentsPaginated(0, 2);
        Page<Incident> page1 = incidentService.getIncidentsPaginated(1, 2);

        // Assert — deterministic ID DESC ordering across pages
        assertEquals(List.of(id3, id2), page0.getContent().stream().map(Incident::getId).toList());
        assertEquals(List.of(id1), page1.getContent().stream().map(Incident::getId).toList());
    }

    @Test
    void shouldReturnPaginatedArchivedIncidentsOrderedByArchivedAtDescThenIdDesc() {

        // Arrange — two incidents share an identical archivedAt to verify secondary ID DESC tie-breaker
        LocalDateTime olderArchive = LocalDateTime.of(2026, 4, 1, 10, 0, 0);
        LocalDateTime newerArchive = LocalDateTime.of(2026, 4, 2, 10, 0, 0);

        Incident oldest = persistArchivedIncident("Oldest Archived", Severity.P3, IncidentStatus.CLOSED, "Aslam");
        ReflectionTestUtils.setField(oldest, "archivedAt", olderArchive);

        Incident tieLowerId = persistArchivedIncident("Tie Lower ID", Severity.P2, IncidentStatus.CLOSED, "Rahul");
        ReflectionTestUtils.setField(tieLowerId, "archivedAt", newerArchive);

        Incident tieHigherId = persistArchivedIncident("Tie Higher ID", Severity.P1, IncidentStatus.CLOSED, "Priya");
        ReflectionTestUtils.setField(tieHigherId, "archivedAt", newerArchive);

        entityManager.flush();
        Long oldestId = oldest.getId();
        Long tieLower = tieLowerId.getId();
        Long tieHigher = tieHigherId.getId();
        entityManager.clear();

        // Act
        Page<Incident> result = incidentService.getArchivedIncidents(0, 10);

        // Assert — archivedAt DESC, then id DESC
        assertEquals(
                List.of(tieHigher, tieLower, oldestId),
                result.getContent().stream().map(Incident::getId).toList()
        );
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private Incident persistIncident(
            String title,
            Severity severity,
            IncidentStatus status,
            String assigneeName) {

        return entityManager.persist(new Incident(
                title,
                "Description for " + title,
                severity,
                status,
                assigneeName,
                "Backend Engineer",
                defaultOrganization
        ));
    }

    private Incident persistArchivedIncident(
            String title,
            Severity severity,
            IncidentStatus status,
            String assigneeName) {

        Incident incident = new Incident(
                title,
                "Description for " + title,
                severity,
                status,
                assigneeName,
                "Backend Engineer",
                defaultOrganization
        );
        incident.archive();
        return entityManager.persist(incident);
    }

    private UpdateIncidentRequest buildUpdateRequest(
            String title,
            String description,
            Severity severity,
            String assigneeName,
            String assigneeRole) {

        UpdateIncidentRequest request = new UpdateIncidentRequest();
        request.setExpectedVersion(0L);
        request.setTitle(title);
        request.setDescription(description);
        request.setSeverity(severity);
        request.setAssigneeName(assigneeName);
        request.setAssigneeRole(assigneeRole);
        request.setActorName("Aslam");
        request.setActorType(ActorType.HUMAN);
        return request;
    }
}
