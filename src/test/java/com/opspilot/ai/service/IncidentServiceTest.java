package com.opspilot.ai.service;

import com.opspilot.ai.common.exception.IncidentNotFoundException;
import com.opspilot.ai.common.exception.InvalidIncidentStatusTransitionException;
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
import com.opspilot.ai.incident.service.IncidentService;
import com.opspilot.ai.organization.model.Organization;
import com.opspilot.ai.organization.repository.OrganizationRepository;
import com.opspilot.ai.support.TestFixtures;
import com.opspilot.ai.tenant.TenantContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

class IncidentServiceTest {

    private IncidentRepository repository;
    private IncidentHistoryRepository historyRepository;
    private OrganizationRepository organizationRepository;
    private IncidentService incidentService;

    // Runs before every test
    @BeforeEach
    void setUp() {
        repository = mock(IncidentRepository.class);
        historyRepository = mock(IncidentHistoryRepository.class);
        organizationRepository = mock(OrganizationRepository.class);
        incidentService = new IncidentService(repository, historyRepository, organizationRepository);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    // Test 1: Valid incident status transition
    @Test
    void shouldChangeIncidentStatusSuccessfully() {

        Incident incident = new Incident(
                "Payment API Failure",
                "Customers cannot complete payments",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Rahul",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );

        incidentService.changeIncidentStatus(
                incident,
                IncidentStatus.ACKNOWLEDGED
        );

        assertEquals(
                IncidentStatus.ACKNOWLEDGED,
                incident.getStatus()
        );
    }

    // Test 2: Reject invalid incident status transition
    @Test
    void shouldRejectInvalidStatusTransition() {

        Incident incident = new Incident(
                "Payment API Failure",
                "Customers cannot complete payments",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Rahul",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );

        assertThrows(
                IllegalStateException.class,
                () -> incidentService.changeIncidentStatus(
                        incident,
                        IncidentStatus.CLOSED
                )
        );

        assertEquals(
                IncidentStatus.REPORTED,
                incident.getStatus()
        );
    }

    // Test 3: Retrieve an existing incident by ID
    @Test
    void shouldReturnIncidentByIdSuccessfully() {

        Incident incident = new Incident(
                "Database Connection Failure",
                "Database connections are exhausted",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );

        when(repository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        Incident result = incidentService.getIncidentById(1L);

        assertEquals(
                "Database Connection Failure",
                result.getTitle()
        );
    }

    // Test 4: Throw exception when incident does not exist
    @Test
    void shouldThrowExceptionWhenIncidentDoesNotExist() {

        when(repository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.empty());

        assertThrows(
                IncidentNotFoundException.class,
                () -> incidentService.getIncidentById(999L)
        );
    }


    @Test
    void shouldUpdateIncidentSuccessfully() {

        Incident incident = new Incident(
                "Database Connection Failure",
                "Database connections are exhausted",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(incident, "version", 0L);

        UpdateIncidentRequest request = new UpdateIncidentRequest();
        request.setExpectedVersion(0L);
        request.setTitle("Database Connection Failure");
        request.setDescription("Connection pool exhaustion affects payments");
        request.setSeverity(Severity.P1);
        request.setAssigneeName("Rahul");
        request.setAssigneeRole("Senior Backend Engineer");
        request.setReason("Escalated to senior backend engineer");
        request.setActorName("Aslam");
        request.setActorType(ActorType.HUMAN);

        when(repository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        Incident result = incidentService.updateIncident(1L, request);

        assertEquals("Connection pool exhaustion affects payments",
                result.getDescription());

        assertEquals("Rahul", result.getAssigneeName());

        assertEquals("Senior Backend Engineer",
                result.getAssigneeRole());
    }


    @Test
    void shouldThrowExceptionWhenUpdatingNonExistingIncident() {

        UpdateIncidentRequest request = new UpdateIncidentRequest();
        request.setExpectedVersion(0L);
        request.setTitle("Updated Incident");
        request.setDescription("Updated description");
        request.setSeverity(Severity.P1);
        request.setAssigneeName("Rahul");
        request.setAssigneeRole("Backend Engineer");
        request.setActorName("Aslam");
        request.setActorType(ActorType.HUMAN);

        when(repository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.empty());

        assertThrows(
                IncidentNotFoundException.class,
                () -> incidentService.updateIncident(999L, request)
        );
    }


    @Test
    void shouldPreserveIncidentStatusWhenUpdatingDetails() {

        Incident incident = new Incident(
                "Database Connection Failure",
                "Database connections are exhausted",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(incident, "version", 1L);

        UpdateIncidentRequest request = new UpdateIncidentRequest();
        request.setExpectedVersion(1L);
        request.setTitle("Updated Database Incident");
        request.setDescription("Database pool exhaustion");
        request.setSeverity(Severity.P1);
        request.setAssigneeName("Rahul");
        request.setAssigneeRole("Backend Engineer");
        request.setActorName("Aslam");
        request.setActorType(ActorType.HUMAN);

        when(repository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        Incident result = incidentService.updateIncident(1L, request);

        assertEquals(IncidentStatus.INVESTIGATING, result.getStatus());
    }

    @Test
    void shouldThrowOptimisticLockingFailureAndNotModifyFieldsWhenExpectedVersionIsStale() {

        // Arrange
        Incident incident = new Incident(
                "Original Title",
                "Original description",
                Severity.P2,
                IncidentStatus.INVESTIGATING,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(incident, "version", 2L);

        UpdateIncidentRequest staleRequest = new UpdateIncidentRequest();
        staleRequest.setExpectedVersion(1L);
        staleRequest.setTitle("Stale Title");
        staleRequest.setDescription("Stale description");
        staleRequest.setSeverity(Severity.P1);
        staleRequest.setAssigneeName("Rahul");
        staleRequest.setAssigneeRole("Staff SRE");
        staleRequest.setActorName("Aslam");
        staleRequest.setActorType(ActorType.HUMAN);

        when(repository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act
        OptimisticLockingFailureException exception = assertThrows(
                OptimisticLockingFailureException.class,
                () -> incidentService.updateIncident(1L, staleRequest)
        );

        // Assert — exception message matches and zero fields were mutated
        assertEquals(
                "This incident was modified by another user. Please refresh and try again.",
                exception.getMessage()
        );
        assertEquals("Original Title", incident.getTitle());
        assertEquals("Original description", incident.getDescription());
        assertEquals(Severity.P2, incident.getSeverity());
        assertEquals(IncidentStatus.INVESTIGATING, incident.getStatus());
        assertEquals("Aslam", incident.getAssigneeName());
        assertEquals("Backend Engineer", incident.getAssigneeRole());
        assertEquals(2L, incident.getVersion());
        verify(historyRepository, never()).save(any(IncidentHistory.class));
    }

    @Test
    void shouldUpdateDetailsWithoutReassignmentAndCreateNoHistoryForSameAssignee() {

        // Arrange
        Incident incident = new Incident(
                "Original Title",
                "Original description",
                Severity.P3,
                IncidentStatus.INVESTIGATING,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(incident, "version", 0L);

        UpdateIncidentRequest request = new UpdateIncidentRequest();
        request.setExpectedVersion(0L);
        request.setTitle("Updated Title Only");
        request.setDescription("Updated description only");
        request.setSeverity(Severity.P1);
        request.setAssigneeName("  Aslam  ");
        request.setAssigneeRole("  Backend Engineer  ");
        request.setReason("Clarified severity");
        request.setActorName("Aslam");
        request.setActorType(ActorType.HUMAN);

        when(repository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act
        Incident result = incidentService.updateIncident(1L, request);

        // Assert
        assertEquals("Updated Title Only", result.getTitle());
        assertEquals("Updated description only", result.getDescription());
        assertEquals(Severity.P1, result.getSeverity());
        assertEquals("Aslam", result.getAssigneeName());
        assertEquals("Backend Engineer", result.getAssigneeRole());
        verify(historyRepository, never()).save(any(IncidentHistory.class));
    }

    @Test
    void shouldRecordExactlyOneReassignedHistoryEventWhenAssigneeChangesDuringUpdate() {

        // Arrange
        Incident incident = new Incident(
                "Cache Cluster Degradation",
                "Redis evictions elevated",
                Severity.P2,
                IncidentStatus.INVESTIGATING,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(incident, "version", 1L);

        UpdateIncidentRequest request = new UpdateIncidentRequest();
        request.setExpectedVersion(1L);
        request.setTitle("Cache Cluster Degradation — Escalated");
        request.setDescription("Redis evictions impacting checkout");
        request.setSeverity(Severity.P1);
        request.setAssigneeName("Priya");
        request.setAssigneeRole("Senior SRE");
        request.setReason("Shift handoff to on-call SRE");
        request.setActorName("Aslam");
        request.setActorType(ActorType.HUMAN);

        when(repository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act
        Incident result = incidentService.updateIncident(1L, request);

        // Assert
        assertEquals("Cache Cluster Degradation — Escalated", result.getTitle());
        assertEquals("Priya", result.getAssigneeName());
        assertEquals("Senior SRE", result.getAssigneeRole());

        ArgumentCaptor<IncidentHistory> historyCaptor =
                ArgumentCaptor.forClass(IncidentHistory.class);
        verify(historyRepository, times(1)).save(historyCaptor.capture());

        IncidentHistory savedHistory = historyCaptor.getValue();
        assertSame(result, savedHistory.getIncident());
        assertEquals(TestFixtures.DEFAULT_ORGANIZATION_ID, savedHistory.getOrganizationId());
        assertEquals(IncidentEventType.REASSIGNED, savedHistory.getEventType());
        assertEquals("Aslam", savedHistory.getPreviousAssigneeName());
        assertEquals("Backend Engineer", savedHistory.getPreviousAssigneeRole());
        assertEquals("Priya", savedHistory.getNewAssigneeName());
        assertEquals("Senior SRE", savedHistory.getNewAssigneeRole());
        assertEquals("Shift handoff to on-call SRE", savedHistory.getReason());
        assertEquals("Aslam", savedHistory.getActorName());
        assertEquals(ActorType.HUMAN, savedHistory.getActorType());
        assertNull(savedHistory.getPreviousStatus());
        assertNull(savedHistory.getNewStatus());
    }

    @Test
    void shouldRejectReassignmentOfClosedIncidentDuringUpdate() {

        // Arrange
        Incident closedIncident = new Incident(
                "Resolved Outage",
                "Closed post-incident",
                Severity.P2,
                IncidentStatus.CLOSED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(closedIncident, "version", 3L);

        UpdateIncidentRequest request = new UpdateIncidentRequest();
        request.setExpectedVersion(3L);
        request.setTitle("Updated Closed Outage");
        request.setDescription("Added postmortem link");
        request.setSeverity(Severity.P2);
        request.setAssigneeName("Priya");
        request.setAssigneeRole("Senior SRE");
        request.setReason("Attempted reassignment on closed incident");
        request.setActorName("Aslam");
        request.setActorType(ActorType.HUMAN);

        when(repository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(closedIncident));

        // Act & Assert
        InvalidIncidentStatusTransitionException exception = assertThrows(
                InvalidIncidentStatusTransitionException.class,
                () -> incidentService.updateIncident(1L, request)
        );
        assertEquals("Cannot reassign a CLOSED incident", exception.getMessage());
        verify(historyRepository, never()).save(any(IncidentHistory.class));
    }

    @Test
    void shouldAllowUpdatingDetailsOfClosedIncidentWithoutReassignment() {

        // Arrange
        Incident closedIncident = new Incident(
                "Closed Outage",
                "Initial summary",
                Severity.P2,
                IncidentStatus.CLOSED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(closedIncident, "version", 3L);

        UpdateIncidentRequest request = new UpdateIncidentRequest();
        request.setExpectedVersion(3L);
        request.setTitle("Closed Outage — Postmortem Attached");
        request.setDescription("Added final RCA summary");
        request.setSeverity(Severity.P3);
        request.setAssigneeName("Aslam");
        request.setAssigneeRole("Backend Engineer");
        request.setActorName("Aslam");
        request.setActorType(ActorType.HUMAN);

        when(repository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(closedIncident));

        // Act
        Incident result = incidentService.updateIncident(1L, request);

        // Assert
        assertEquals("Closed Outage — Postmortem Attached", result.getTitle());
        assertEquals("Added final RCA summary", result.getDescription());
        assertEquals(Severity.P3, result.getSeverity());
        assertEquals(IncidentStatus.CLOSED, result.getStatus());
        assertEquals("Aslam", result.getAssigneeName());
        assertEquals("Backend Engineer", result.getAssigneeRole());
        verify(historyRepository, never()).save(any(IncidentHistory.class));
    }


    @Test
    void shouldDeleteIncidentSuccessfully() {

        Long incidentId = 1L;
        Incident incident = new Incident(
                "Database Connection Failure",
                "Database connections are exhausted",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );

        when(repository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        incidentService.deleteIncident(incidentId);

        assertNotNull(incident.getArchivedAt());
        verify(repository).findOne(ArgumentMatchers.<Specification<Incident>>any());
        verify(repository, never()).deleteById(any());

        ArgumentCaptor<IncidentHistory> historyCaptor =
                ArgumentCaptor.forClass(IncidentHistory.class);
        verify(historyRepository).save(historyCaptor.capture());

        IncidentHistory savedHistory = historyCaptor.getValue();
        assertSame(incident, savedHistory.getIncident());
        assertEquals(TestFixtures.DEFAULT_ORGANIZATION_ID, savedHistory.getOrganizationId());
        assertEquals(IncidentEventType.ARCHIVED, savedHistory.getEventType());
        assertEquals("SYSTEM", savedHistory.getActorName());
        assertEquals(ActorType.SYSTEM, savedHistory.getActorType());
        assertEquals("Incident archived", savedHistory.getReason());
    }


    @Test
    void shouldThrowExceptionWhenDeletingNonExistingIncident() {

        Long incidentId = 999L;

        when(repository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.empty());

        assertThrows(
                IncidentNotFoundException.class,
                () -> incidentService.deleteIncident(incidentId)
        );

        verify(repository).findOne(ArgumentMatchers.<Specification<Incident>>any());
        verify(repository, never()).deleteById(any());
        verifyNoInteractions(historyRepository);
    }


    @Test
    void shouldCheckExistenceBeforeDeletingIncident() {

        Long incidentId = 1L;
        Incident incident = new Incident(
                "Database Connection Failure",
                "Database connections are exhausted",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );

        when(repository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        incidentService.deleteIncident(incidentId);

        org.mockito.InOrder inOrder =
                org.mockito.Mockito.inOrder(repository, historyRepository);

        inOrder.verify(repository).findOne(ArgumentMatchers.<Specification<Incident>>any());
        inOrder.verify(historyRepository).save(any(IncidentHistory.class));
        verify(repository, never()).deleteById(any());
    }


    @Test
    void shouldReturnPaginatedIncidentsSuccessfully() {

        Pageable pageable = PageRequest.of(0, 2, Sort.by(Sort.Order.desc("id")));

        List<Incident> incidents = List.of(
                new Incident(
                        "Database Connection Failure",
                        "Database connections exhausted",
                        Severity.P1,
                        IncidentStatus.REPORTED,
                        "Aslam",
                        "Backend Engineer",
                        TestFixtures.defaultOrganization()
                ),
                new Incident(
                        "Payment Gateway Failure",
                        "Payment gateway unavailable",
                        Severity.P2,
                        IncidentStatus.INVESTIGATING,
                        "Rahul",
                        "Backend Engineer",
                        TestFixtures.defaultOrganization()
                )
        );

        Page<Incident> expectedPage =
                new PageImpl<>(incidents, pageable, 5);

        when(repository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                eq(pageable)))
                .thenReturn(expectedPage);

        Page<Incident> result =
                incidentService.getIncidentsPaginated(0, 2);

        assertEquals(2, result.getContent().size());
        assertEquals(5, result.getTotalElements());
        assertEquals(3, result.getTotalPages());
        assertEquals(0, result.getNumber());
    }

    @Test
    void shouldCreateIncidentWithReportedStatusAndCopyRequestFields() {

        CreateIncidentRequest request = new CreateIncidentRequest(
                "Database Connection Failure",
                "Connection pool exhausted",
                Severity.P1,
                "Aslam",
                "Backend Engineer"
        );

        Organization organization = TestFixtures.defaultOrganization();
        TenantContext.setCurrentOrganizationId(organization.getId());
        when(organizationRepository.findById(organization.getId()))
                .thenReturn(Optional.of(organization));

        Incident persistedIncident = new Incident(
                "Database Connection Failure",
                "Connection pool exhausted",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam",
                "Backend Engineer",
                organization
        );

        when(repository.save(any(Incident.class)))
                .thenReturn(persistedIncident);

        Incident created = incidentService.createIncident(request);

        ArgumentCaptor<Incident> incidentCaptor =
                ArgumentCaptor.forClass(Incident.class);
        verify(repository).save(incidentCaptor.capture());

        Incident passedToSave = incidentCaptor.getValue();
        assertEquals("Database Connection Failure", passedToSave.getTitle());
        assertEquals("Connection pool exhausted", passedToSave.getDescription());
        assertEquals(Severity.P1, passedToSave.getSeverity());
        assertEquals(IncidentStatus.REPORTED, passedToSave.getStatus());
        assertEquals("Aslam", passedToSave.getAssigneeName());
        assertEquals("Backend Engineer", passedToSave.getAssigneeRole());
        assertSame(organization, passedToSave.getOrganization());
        assertSame(persistedIncident, created);

        ArgumentCaptor<IncidentHistory> historyCaptor =
                ArgumentCaptor.forClass(IncidentHistory.class);
        verify(historyRepository).save(historyCaptor.capture());

        IncidentHistory savedHistory = historyCaptor.getValue();
        assertSame(persistedIncident, savedHistory.getIncident());
        assertEquals(organization.getId(), savedHistory.getOrganizationId());
        assertEquals(IncidentEventType.CREATED, savedHistory.getEventType());
        assertNull(savedHistory.getPreviousStatus());
        assertEquals(IncidentStatus.REPORTED, savedHistory.getNewStatus());
        assertEquals("Aslam", savedHistory.getNewAssigneeName());
        assertEquals("Backend Engineer", savedHistory.getNewAssigneeRole());
        assertEquals("SYSTEM", savedHistory.getActorName());
        assertEquals(ActorType.SYSTEM, savedHistory.getActorType());
    }

    @Test
    void shouldFilterIncidentsWithoutPaginationUsingSpecification() {

        Incident incident = new Incident(
                "Database Connection Failure",
                "Connection pool exhausted",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );

        when(repository.findAll(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(List.of(incident));

        List<Incident> result = incidentService.filterIncidents(
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam"
        );

        assertEquals(1, result.size());
        assertEquals("Database Connection Failure", result.get(0).getTitle());
        verify(repository).findAll(ArgumentMatchers.<Specification<Incident>>any());
    }

    @Test
    void shouldFilterPaginatedIncidentsWithDefaultPageSizeAndDescendingSort() {

        Incident incident = new Incident(
                "Database Connection Failure",
                "Connection pool exhausted",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );

        Page<Incident> expectedPage = new PageImpl<>(
                List.of(incident),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "id")),
                1
        );

        when(repository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenReturn(expectedPage);

        Page<Incident> result = incidentService.filterIncidents(
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam",
                0,
                10,
                "id",
                "desc",
                "Database"
        );

        ArgumentCaptor<Pageable> pageableCaptor =
                ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                pageableCaptor.capture()
        );

        Pageable captured = pageableCaptor.getValue();
        assertEquals(0, captured.getPageNumber());
        assertEquals(10, captured.getPageSize());

        Sort.Order order = captured.getSort().getOrderFor("id");
        assertNotNull(order);
        assertEquals(Sort.Direction.DESC, order.getDirection());
        assertEquals(1, result.getTotalElements());
    }

    @Test
    void shouldFilterPaginatedIncidentsWithNonZeroPageMinimumSizeAndAscendingSort() {

        Page<Incident> emptyPage = Page.empty();
        when(repository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenReturn(emptyPage);

        incidentService.filterIncidents(
                null,
                null,
                null,
                2,
                1,
                "title",
                "asc",
                null
        );

        ArgumentCaptor<Pageable> pageableCaptor =
                ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                pageableCaptor.capture()
        );

        Pageable captured = pageableCaptor.getValue();
        assertEquals(2, captured.getPageNumber());
        assertEquals(1, captured.getPageSize());

        Sort.Order order = captured.getSort().getOrderFor("title");
        assertNotNull(order);
        assertEquals(Sort.Direction.ASC, order.getDirection());
    }

    @Test
    void shouldAllowMaximumPageSizeOf100() {

        when(repository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenReturn(Page.empty());

        incidentService.filterIncidents(
                null,
                null,
                null,
                0,
                100,
                "id",
                "DESC",
                null
        );

        ArgumentCaptor<Pageable> pageableCaptor =
                ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                pageableCaptor.capture()
        );

        assertEquals(100, pageableCaptor.getValue().getPageSize());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "id",
            "title",
            "severity",
            "status",
            "assigneeName",
            "createdAt",
            "updatedAt"
    })
    void shouldAllowEverySupportedSortField(String sortField) {

        when(repository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenReturn(Page.empty());

        incidentService.filterIncidents(
                null,
                null,
                null,
                0,
                10,
                sortField,
                "asc",
                null
        );

        ArgumentCaptor<Pageable> pageableCaptor =
                ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                pageableCaptor.capture()
        );

        Sort.Order order = pageableCaptor.getValue().getSort().getOrderFor(sortField);
        assertNotNull(order);
        assertEquals(Sort.Direction.ASC, order.getDirection());
    }

    @Test
    void shouldRejectNegativePageNumberWithoutCallingRepository() {

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> incidentService.filterIncidents(
                        null, null, null, -1, 10, "id", "desc", null
                )
        );

        assertEquals("Page number cannot be negative", exception.getMessage());
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 101})
    void shouldRejectInvalidPageSizeWithoutCallingRepository(int invalidSize) {

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> incidentService.filterIncidents(
                        null, null, null, 0, invalidSize, "id", "desc", null
                )
        );

        assertEquals(
                "Page size must be between 1 and 100",
                exception.getMessage()
        );
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"description", "password", "unknown"})
    void shouldRejectNullOrUnsupportedSortFieldWithoutCallingRepository(
            String invalidSortField) {

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> incidentService.filterIncidents(
                        null, null, null, 0, 10, invalidSortField, "desc", null
                )
        );

        assertEquals(
                "Invalid sort field: " + invalidSortField,
                exception.getMessage()
        );
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"UP", "ascending", "sideways"})
    void shouldRejectNullOrInvalidSortDirectionWithoutCallingRepository(
            String invalidDirection) {

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> incidentService.filterIncidents(
                        null, null, null, 0, 10, "id", invalidDirection, null
                )
        );

        assertEquals(
                "Invalid sort direction: " + invalidDirection,
                exception.getMessage()
        );
        verifyNoInteractions(repository);
    }

    // -------------------------------------------------------------------------
    // Archived retrieval & pagination validation
    // -------------------------------------------------------------------------

    @Test
    void shouldReturnArchivedIncidents() {

        Incident archived = new Incident(
                "Archived Outage",
                "Old outage",
                Severity.P2,
                IncidentStatus.RESOLVED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        archived.archive();

        when(repository.findAll(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(List.of(archived));

        List<Incident> result = incidentService.getArchivedIncidents();

        assertEquals(1, result.size());
        assertEquals("Archived Outage", result.get(0).getTitle());
        verify(repository).findAll(ArgumentMatchers.<Specification<Incident>>any());
    }

    @Test
    void shouldReturnPaginatedArchivedIncidents() {

        Incident archived = new Incident(
                "Archived Outage",
                "Old outage",
                Severity.P2,
                IncidentStatus.RESOLVED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        archived.archive();

        Pageable expectedPageable = PageRequest.of(
                0,
                5,
                Sort.by(Sort.Order.desc("archivedAt"), Sort.Order.desc("id"))
        );
        Page<Incident> expectedPage = new PageImpl<>(List.of(archived), expectedPageable, 1);

        when(repository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                eq(expectedPageable)))
                .thenReturn(expectedPage);

        Page<Incident> result = incidentService.getArchivedIncidents(0, 5);

        assertEquals(1, result.getContent().size());
        assertEquals(1, result.getTotalElements());
        assertEquals(0, result.getNumber());
        verify(repository).findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                eq(expectedPageable)
        );
    }

    @Test
    void shouldRejectNegativePageForActivePaginatedIncidentsWithoutCallingRepository() {

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> incidentService.getIncidentsPaginated(-1, 10)
        );

        assertEquals("Page number cannot be negative", exception.getMessage());
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -5, 101})
    void shouldRejectInvalidPageSizeForActivePaginatedIncidentsWithoutCallingRepository(
            int invalidSize) {

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> incidentService.getIncidentsPaginated(0, invalidSize)
        );

        assertEquals("Page size must be between 1 and 100", exception.getMessage());
        verifyNoInteractions(repository);
    }

    @Test
    void shouldApplyStableSecondaryIdSortWhenFilteringByNonIdField() {

        when(repository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenReturn(Page.empty());

        incidentService.filterIncidents(
                null, null, null, 0, 10, "severity", "ASC", null
        );

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                pageableCaptor.capture()
        );

        List<Sort.Order> orders = pageableCaptor.getValue().getSort().toList();
        assertEquals(2, orders.size());
        assertEquals(Sort.Order.asc("severity"), orders.get(0));
        assertEquals(Sort.Order.asc("id"), orders.get(1));
    }

    @Test
    void shouldRejectNegativePageForArchivedIncidentsWithoutCallingRepository() {

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> incidentService.getArchivedIncidents(-1, 10)
        );

        assertEquals("Page number cannot be negative", exception.getMessage());
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, 101})
    void shouldRejectInvalidPageSizeForArchivedIncidentsWithoutCallingRepository(
            int invalidSize) {

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> incidentService.getArchivedIncidents(0, invalidSize)
        );

        assertEquals("Page size must be between 1 and 100", exception.getMessage());
        verifyNoInteractions(repository);
    }


}