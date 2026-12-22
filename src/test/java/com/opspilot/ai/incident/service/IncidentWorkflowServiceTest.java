package com.opspilot.ai.incident.service;

import com.opspilot.ai.common.exception.IncidentNotFoundException;
import com.opspilot.ai.common.exception.InvalidIncidentStatusTransitionException;
import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentEventType;
import com.opspilot.ai.incident.model.IncidentHistory;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;
import com.opspilot.ai.incident.repository.IncidentHistoryRepository;
import com.opspilot.ai.incident.repository.IncidentRepository;
import com.opspilot.ai.support.TestFixtures;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IncidentWorkflowServiceTest {

    @Mock
    private IncidentRepository incidentRepository;

    @Mock
    private IncidentHistoryRepository incidentHistoryRepository;

    @InjectMocks
    private IncidentWorkflowService workflowService;

    // -------------------------------------------------------------------------
    // 1. transitionStatus()
    // -------------------------------------------------------------------------

    @Test
    void shouldTransitionStatusAndRecordStatusChangedHistory() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act
        Incident updated = workflowService.transitionStatus(
                1L,
                0L,
                IncidentStatus.INVESTIGATING,
                "  APM traces confirm DB pool saturation  ",
                "  Aslam  ",
                ActorType.HUMAN
        );

        // Assert
        assertSame(incident, updated);
        assertEquals(IncidentStatus.INVESTIGATING, updated.getStatus());

        ArgumentCaptor<IncidentHistory> historyCaptor =
                ArgumentCaptor.forClass(IncidentHistory.class);
        verify(incidentHistoryRepository).save(historyCaptor.capture());

        IncidentHistory savedHistory = historyCaptor.getValue();
        assertSame(incident, savedHistory.getIncident());
        assertEquals(IncidentEventType.STATUS_CHANGED, savedHistory.getEventType());
        assertEquals(IncidentStatus.REPORTED, savedHistory.getPreviousStatus());
        assertEquals(IncidentStatus.INVESTIGATING, savedHistory.getNewStatus());
        assertEquals("APM traces confirm DB pool saturation", savedHistory.getReason());
        assertEquals("Aslam", savedHistory.getActorName());
        assertEquals(ActorType.HUMAN, savedHistory.getActorType());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void shouldNormalizeOptionalBlankReasonToNullOnStatusTransition(String blankReason) {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act
        workflowService.transitionStatus(
                1L,
                0L,
                IncidentStatus.ACKNOWLEDGED,
                blankReason,
                "ops-triage-agent",
                ActorType.AI_AGENT
        );

        // Assert
        ArgumentCaptor<IncidentHistory> historyCaptor =
                ArgumentCaptor.forClass(IncidentHistory.class);
        verify(incidentHistoryRepository).save(historyCaptor.capture());

        IncidentHistory savedHistory = historyCaptor.getValue();
        assertEquals(IncidentEventType.STATUS_CHANGED, savedHistory.getEventType());
        assertEquals(IncidentStatus.REPORTED, savedHistory.getPreviousStatus());
        assertEquals(IncidentStatus.ACKNOWLEDGED, savedHistory.getNewStatus());
        assertNull(savedHistory.getReason());
        assertEquals(ActorType.AI_AGENT, savedHistory.getActorType());
    }

    @Test
    void shouldRejectInvalidStatusTransitionWithoutSavingHistory() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act & Assert
        InvalidIncidentStatusTransitionException exception = assertThrows(
                InvalidIncidentStatusTransitionException.class,
                () -> workflowService.transitionStatus(
                        1L,
                        0L,
                        IncidentStatus.CLOSED,
                        "Skipping workflow",
                        "Aslam",
                        ActorType.HUMAN
                )
        );

        assertEquals("Invalid incident status transition: REPORTED -> CLOSED", exception.getMessage());
        assertEquals(IncidentStatus.REPORTED, incident.getStatus());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @Test
    void shouldRejectNullTargetStatusWithoutSavingHistory() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act & Assert
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> workflowService.transitionStatus(
                        1L,
                        0L,
                        null,
                        "Missing target status",
                        "Aslam",
                        ActorType.HUMAN
                )
        );

        assertEquals("New incident status cannot be null", exception.getMessage());
        assertEquals(IncidentStatus.REPORTED, incident.getStatus());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @Test
    void shouldThrowIncidentNotFoundExceptionWhenTransitioningMissingOrArchivedIncident() {

        // Arrange
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.empty());

        // Act & Assert
        IncidentNotFoundException exception = assertThrows(
                IncidentNotFoundException.class,
                () -> workflowService.transitionStatus(
                        999L,
                        0L,
                        IncidentStatus.ACKNOWLEDGED,
                        "Attempting update",
                        "Aslam",
                        ActorType.HUMAN
                )
        );

        assertEquals("Incident not found with ID: 999", exception.getMessage());
        verifyNoInteractions(incidentHistoryRepository);
    }

    // -------------------------------------------------------------------------
    // 2. reopenIncident()
    // -------------------------------------------------------------------------

    @Test
    void shouldReopenResolvedIncidentToInvestigatingAndRecordReopenedHistory() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.RESOLVED);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act
        Incident reopened = workflowService.reopenIncident(
                1L,
                0L,
                "  Error rate spiked again after hotfix  ",
                "  Priya  ",
                ActorType.HUMAN
        );

        // Assert
        assertSame(incident, reopened);
        assertEquals(IncidentStatus.INVESTIGATING, reopened.getStatus());

        ArgumentCaptor<IncidentHistory> historyCaptor =
                ArgumentCaptor.forClass(IncidentHistory.class);
        verify(incidentHistoryRepository).save(historyCaptor.capture());

        IncidentHistory savedHistory = historyCaptor.getValue();
        assertSame(incident, savedHistory.getIncident());
        assertEquals(IncidentEventType.REOPENED, savedHistory.getEventType());
        assertEquals(IncidentStatus.RESOLVED, savedHistory.getPreviousStatus());
        assertEquals(IncidentStatus.INVESTIGATING, savedHistory.getNewStatus());
        assertEquals("Error rate spiked again after hotfix", savedHistory.getReason());
        assertEquals("Priya", savedHistory.getActorName());
        assertEquals(ActorType.HUMAN, savedHistory.getActorType());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void shouldRejectBlankOrNullReasonWhenReopeningWithoutSavingHistory(String blankReason) {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.RESOLVED);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act & Assert
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> workflowService.reopenIncident(
                        1L,
                        0L,
                        blankReason,
                        "Priya",
                        ActorType.HUMAN
                )
        );

        assertEquals("Reopen reason cannot be blank", exception.getMessage());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @ParameterizedTest
    @EnumSource(
            value = IncidentStatus.class,
            names = "RESOLVED",
            mode = EnumSource.Mode.EXCLUDE
    )
    void shouldRejectReopeningFromNonResolvedStatusWithoutSavingHistory(
            IncidentStatus nonResolvedStatus) {

        // Arrange
        Incident incident = incidentWithStatus(nonResolvedStatus);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act & Assert
        InvalidIncidentStatusTransitionException exception = assertThrows(
                InvalidIncidentStatusTransitionException.class,
                () -> workflowService.reopenIncident(
                        1L,
                        0L,
                        "Regression observed",
                        "Priya",
                        ActorType.HUMAN
                )
        );

        assertEquals(
                "Only RESOLVED incidents can be reopened. Current status: " + nonResolvedStatus,
                exception.getMessage()
        );
        assertEquals(nonResolvedStatus, incident.getStatus());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @Test
    void shouldThrowIncidentNotFoundExceptionWhenReopeningMissingOrArchivedIncident() {

        // Arrange
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.empty());

        // Act & Assert
        IncidentNotFoundException exception = assertThrows(
                IncidentNotFoundException.class,
                () -> workflowService.reopenIncident(
                        999L,
                        0L,
                        "Regression observed",
                        "Priya",
                        ActorType.HUMAN
                )
        );

        assertEquals("Incident not found with ID: 999", exception.getMessage());
        verifyNoInteractions(incidentHistoryRepository);
    }

    // -------------------------------------------------------------------------
    // 3. reassignIncident()
    // -------------------------------------------------------------------------

    @Test
    void shouldReassignIncidentAndRecordPreviousAndNewAssigneeDetails() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.INVESTIGATING);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act
        Incident reassigned = workflowService.reassignIncident(
                1L,
                0L,
                "  Priya  ",
                "  Senior SRE  ",
                "  Shift handoff to on-call SRE  ",
                "  Aslam  ",
                ActorType.HUMAN
        );

        // Assert
        assertSame(incident, reassigned);
        assertEquals("Priya", reassigned.getAssigneeName());
        assertEquals("Senior SRE", reassigned.getAssigneeRole());

        ArgumentCaptor<IncidentHistory> historyCaptor =
                ArgumentCaptor.forClass(IncidentHistory.class);
        verify(incidentHistoryRepository).save(historyCaptor.capture());

        IncidentHistory savedHistory = historyCaptor.getValue();
        assertSame(incident, savedHistory.getIncident());
        assertEquals(IncidentEventType.REASSIGNED, savedHistory.getEventType());
        assertEquals("Aslam", savedHistory.getPreviousAssigneeName());
        assertEquals("Backend Engineer", savedHistory.getPreviousAssigneeRole());
        assertEquals("Priya", savedHistory.getNewAssigneeName());
        assertEquals("Senior SRE", savedHistory.getNewAssigneeRole());
        assertEquals("Shift handoff to on-call SRE", savedHistory.getReason());
        assertEquals("Aslam", savedHistory.getActorName());
        assertEquals(ActorType.HUMAN, savedHistory.getActorType());
    }

    @Test
    void shouldNotSaveHistoryWhenReassigningToSameAssignee() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.INVESTIGATING);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act
        Incident result = workflowService.reassignIncident(
                1L,
                0L,
                "Aslam",
                "Backend Engineer",
                "Unchanged assignment",
                "Aslam",
                ActorType.HUMAN
        );

        // Assert
        assertSame(incident, result);
        assertEquals("Aslam", result.getAssigneeName());
        assertEquals("Backend Engineer", result.getAssigneeRole());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @Test
    void shouldNotSaveHistoryWhenReassigningToWhitespaceNormalizedIdenticalAssignee() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.INVESTIGATING);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act
        Incident result = workflowService.reassignIncident(
                1L,
                0L,
                "   Aslam   ",
                "   Backend Engineer   ",
                "Whitespace-only difference",
                "Aslam",
                ActorType.HUMAN
        );

        // Assert
        assertSame(incident, result);
        assertEquals("Aslam", result.getAssigneeName());
        assertEquals("Backend Engineer", result.getAssigneeRole());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void shouldRejectBlankOrNullAssigneeNameWithoutSavingHistory(String invalidName) {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act & Assert
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> workflowService.reassignIncident(
                        1L,
                        0L,
                        invalidName,
                        "Senior SRE",
                        "Reassignment attempt",
                        "Aslam",
                        ActorType.HUMAN
                )
        );

        assertEquals("Assignee name cannot be blank", exception.getMessage());
        assertEquals("Aslam", incident.getAssigneeName());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void shouldRejectBlankOrNullAssigneeRoleWithoutSavingHistory(String invalidRole) {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act & Assert
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> workflowService.reassignIncident(
                        1L,
                        0L,
                        "Priya",
                        invalidRole,
                        "Reassignment attempt",
                        "Aslam",
                        ActorType.HUMAN
                )
        );

        assertEquals("Assignee role cannot be blank", exception.getMessage());
        assertEquals("Backend Engineer", incident.getAssigneeRole());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @Test
    void shouldRejectReassigningClosedIncidentWithoutSavingHistory() {

        // Arrange
        Incident closedIncident = incidentWithStatus(IncidentStatus.CLOSED);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(closedIncident));

        // Act & Assert
        InvalidIncidentStatusTransitionException exception = assertThrows(
                InvalidIncidentStatusTransitionException.class,
                () -> workflowService.reassignIncident(
                        1L,
                        0L,
                        "Priya",
                        "Senior SRE",
                        "Post-closure reassignment attempt",
                        "Aslam",
                        ActorType.HUMAN
                )
        );

        assertEquals("Cannot reassign a CLOSED incident", exception.getMessage());
        assertEquals("Aslam", closedIncident.getAssigneeName());
        assertEquals("Backend Engineer", closedIncident.getAssigneeRole());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @Test
    void shouldThrowIncidentNotFoundExceptionWhenReassigningMissingOrArchivedIncident() {

        // Arrange
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.empty());

        // Act & Assert
        IncidentNotFoundException exception = assertThrows(
                IncidentNotFoundException.class,
                () -> workflowService.reassignIncident(
                        999L,
                        0L,
                        "Priya",
                        "Senior SRE",
                        "Shift handoff",
                        "Aslam",
                        ActorType.HUMAN
                )
        );

        assertEquals("Incident not found with ID: 999", exception.getMessage());
        verifyNoInteractions(incidentHistoryRepository);
    }

    // -------------------------------------------------------------------------
    // 4. getIncidentHistory()
    // -------------------------------------------------------------------------

    @Test
    void shouldReturnPaginatedIncidentHistory() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);
        IncidentHistory entry = IncidentHistory.forCreation(incident, "SYSTEM", ActorType.SYSTEM);
        Pageable expectedPageable = PageRequest.of(1, 20);
        Page<IncidentHistory> expectedPage = new PageImpl<>(List.of(entry), expectedPageable, 21);

        when(incidentRepository.existsById(1L)).thenReturn(true);
        when(incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(
                eq(1L),
                any(Pageable.class)))
                .thenReturn(expectedPage);

        // Act
        Page<IncidentHistory> result = workflowService.getIncidentHistory(1L, 1, 20);

        // Assert
        assertSame(expectedPage, result);
        assertEquals(1, result.getContent().size());
        assertEquals(21, result.getTotalElements());

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(incidentHistoryRepository)
                .findByIncidentIdOrderByChangedAtDescIdDesc(eq(1L), pageableCaptor.capture());

        Pageable captured = pageableCaptor.getValue();
        assertEquals(1, captured.getPageNumber());
        assertEquals(20, captured.getPageSize());
        assertEquals(true, captured.getSort().isUnsorted());
    }

    @Test
    void shouldKeepArchivedIncidentHistoryAccessibleUsingExistsById() {

        // Arrange
        Incident archivedIncident = incidentWithStatus(IncidentStatus.RESOLVED);
        archivedIncident.archive();
        IncidentHistory archivalEntry =
                IncidentHistory.forArchival(archivedIncident, "SYSTEM", ActorType.SYSTEM);
        Page<IncidentHistory> expectedPage =
                new PageImpl<>(List.of(archivalEntry), PageRequest.of(0, 10), 1);

        when(incidentRepository.existsById(5L)).thenReturn(true);
        when(incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(
                eq(5L),
                eq(PageRequest.of(0, 10))))
                .thenReturn(expectedPage);

        // Act
        Page<IncidentHistory> result = workflowService.getIncidentHistory(5L, 0, 10);

        // Assert
        assertEquals(1, result.getTotalElements());
        assertEquals(IncidentEventType.ARCHIVED, result.getContent().get(0).getEventType());
        verify(incidentRepository).existsById(5L);
        verify(incidentRepository, never()).findOne(ArgumentMatchers.<Specification<Incident>>any());
    }

    @Test
    void shouldThrowIncidentNotFoundExceptionWhenGettingHistoryForMissingIncident() {

        // Arrange
        when(incidentRepository.existsById(999L)).thenReturn(false);

        // Act & Assert
        IncidentNotFoundException exception = assertThrows(
                IncidentNotFoundException.class,
                () -> workflowService.getIncidentHistory(999L, 0, 10)
        );

        assertEquals("Incident not found with ID: 999", exception.getMessage());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0L, -1L, -100L})
    void shouldRejectNullOrNonPositiveIncidentIdWhenGettingHistory(Long invalidId) {

        // Act & Assert
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> workflowService.getIncidentHistory(invalidId, 0, 10)
        );

        assertEquals("Invalid incident ID", exception.getMessage());
        verifyNoInteractions(incidentRepository, incidentHistoryRepository);
    }

    @Test
    void shouldRejectNegativePageWhenGettingHistory() {

        // Arrange
        when(incidentRepository.existsById(1L)).thenReturn(true);

        // Act & Assert
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> workflowService.getIncidentHistory(1L, -1, 10)
        );

        assertEquals("Page number cannot be negative", exception.getMessage());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, -50})
    void shouldRejectPageSizeBelowOneWhenGettingHistory(int invalidSize) {

        // Arrange
        when(incidentRepository.existsById(1L)).thenReturn(true);

        // Act & Assert
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> workflowService.getIncidentHistory(1L, 0, invalidSize)
        );

        assertEquals("Page size must be between 1 and 100", exception.getMessage());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @ParameterizedTest
    @ValueSource(ints = {101, 250})
    void shouldRejectPageSizeAboveHundredWhenGettingHistory(int invalidSize) {

        // Arrange
        when(incidentRepository.existsById(1L)).thenReturn(true);

        // Act & Assert
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> workflowService.getIncidentHistory(1L, 0, invalidSize)
        );

        assertEquals("Page size must be between 1 and 100", exception.getMessage());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 100})
    void shouldAcceptBoundaryPageSizesOneAndHundredWhenGettingHistory(int validSize) {

        // Arrange
        Pageable expectedPageable = PageRequest.of(0, validSize);
        Page<IncidentHistory> emptyPage = new PageImpl<>(List.of(), expectedPageable, 0);

        when(incidentRepository.existsById(1L)).thenReturn(true);
        when(incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(1L, expectedPageable))
                .thenReturn(emptyPage);

        // Act
        Page<IncidentHistory> result = workflowService.getIncidentHistory(1L, 0, validSize);

        // Assert
        assertSame(emptyPage, result);
        verify(incidentHistoryRepository)
                .findByIncidentIdOrderByChangedAtDescIdDesc(1L, expectedPageable);
    }

    // -------------------------------------------------------------------------
    // 5. Active incident lookup specification verification
    // -------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void shouldEnforceActiveOnlyAndIdPredicatesWhenLookingUpIncidentForMutation() {

        // Arrange
        Incident activeIncident = incidentWithStatus(IncidentStatus.REPORTED);
        ArgumentCaptor<Specification<Incident>> specCaptor =
                ArgumentCaptor.forClass(Specification.class);

        when(incidentRepository.findOne(specCaptor.capture()))
                .thenReturn(Optional.of(activeIncident));

        // Act
        workflowService.transitionStatus(
                42L,
                0L,
                IncidentStatus.ACKNOWLEDGED,
                null,
                "Aslam",
                ActorType.HUMAN
        );

        // Assert — evaluate captured Specification against mocked JPA Criteria API
        Specification<Incident> capturedSpec = specCaptor.getValue();
        Root<Incident> root = mock(Root.class);
        CriteriaQuery<?> query = mock(CriteriaQuery.class);
        CriteriaBuilder criteriaBuilder = mock(CriteriaBuilder.class);
        Path<Object> archivedAtPath = mock(Path.class);
        Path<Object> idPath = mock(Path.class);
        Predicate isActivePredicate = mock(Predicate.class);
        Predicate idMatchesPredicate = mock(Predicate.class);
        Predicate combinedPredicate = mock(Predicate.class);

        when(root.get("archivedAt")).thenReturn(archivedAtPath);
        when(root.get("id")).thenReturn(idPath);
        when(criteriaBuilder.isNull(archivedAtPath)).thenReturn(isActivePredicate);
        when(criteriaBuilder.equal(idPath, 42L)).thenReturn(idMatchesPredicate);
        when(criteriaBuilder.and(isActivePredicate, idMatchesPredicate)).thenReturn(combinedPredicate);

        Predicate evaluated = capturedSpec.toPredicate(root, query, criteriaBuilder);

        assertSame(combinedPredicate, evaluated);
        verify(criteriaBuilder).isNull(archivedAtPath);
        verify(criteriaBuilder).equal(idPath, 42L);
        verify(criteriaBuilder).and(isActivePredicate, idMatchesPredicate);
    }

    // -------------------------------------------------------------------------
    // 6. Stage B — Optimistic locking (expectedVersion) protection
    // -------------------------------------------------------------------------

    @Test
    void shouldRejectTransitionStatusWhenExpectedVersionIsStaleWithoutModifyingOrSavingHistory() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);
        ReflectionTestUtils.setField(incident, "version", 2L);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act & Assert
        OptimisticLockingFailureException exception = assertThrows(
                OptimisticLockingFailureException.class,
                () -> workflowService.transitionStatus(
                        1L, 1L, IncidentStatus.INVESTIGATING, "Stale client", "Aslam", ActorType.HUMAN
                )
        );

        assertEquals(
                "This incident was modified by another user. Please refresh and try again.",
                exception.getMessage()
        );
        assertEquals(IncidentStatus.REPORTED, incident.getStatus());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @Test
    void shouldRejectReopenWhenExpectedVersionIsStaleWithoutModifyingOrSavingHistory() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.RESOLVED);
        ReflectionTestUtils.setField(incident, "version", 3L);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act & Assert
        OptimisticLockingFailureException exception = assertThrows(
                OptimisticLockingFailureException.class,
                () -> workflowService.reopenIncident(
                        1L, 2L, "Stale reopen", "Priya", ActorType.HUMAN
                )
        );

        assertEquals(
                "This incident was modified by another user. Please refresh and try again.",
                exception.getMessage()
        );
        assertEquals(IncidentStatus.RESOLVED, incident.getStatus());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @Test
    void shouldRejectReassignWhenExpectedVersionIsStaleWithoutModifyingOrSavingHistory() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.INVESTIGATING);
        ReflectionTestUtils.setField(incident, "version", 4L);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act & Assert
        OptimisticLockingFailureException exception = assertThrows(
                OptimisticLockingFailureException.class,
                () -> workflowService.reassignIncident(
                        1L, 3L, "Priya", "Senior SRE", "Stale reassign", "Aslam", ActorType.HUMAN
                )
        );

        assertEquals(
                "This incident was modified by another user. Please refresh and try again.",
                exception.getMessage()
        );
        assertEquals("Aslam", incident.getAssigneeName());
        assertEquals("Backend Engineer", incident.getAssigneeRole());
        verifyNoInteractions(incidentHistoryRepository);
    }

    @Test
    void shouldRejectWorkflowMutationsWhenExpectedVersionIsNull() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.RESOLVED);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        // Act & Assert
        assertThrows(
                OptimisticLockingFailureException.class,
                () -> workflowService.transitionStatus(
                        1L, null, IncidentStatus.CLOSED, "Null version", "Aslam", ActorType.HUMAN
                )
        );
        assertThrows(
                OptimisticLockingFailureException.class,
                () -> workflowService.reopenIncident(
                        1L, null, "Null version", "Priya", ActorType.HUMAN
                )
        );
        assertThrows(
                OptimisticLockingFailureException.class,
                () -> workflowService.reassignIncident(
                        1L, null, "Priya", "Senior SRE", "Null version", "Aslam", ActorType.HUMAN
                )
        );

        assertEquals(IncidentStatus.RESOLVED, incident.getStatus());
        assertEquals("Aslam", incident.getAssigneeName());
        verifyNoInteractions(incidentHistoryRepository);
    }

    // -------------------------------------------------------------------------
    // 6. Resolution metadata update
    // -------------------------------------------------------------------------

    @Test
    void shouldUpdateResolutionMetadataWhenVersionMatches() {
        Incident incident = incidentWithStatus(IncidentStatus.RESOLVED);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        Incident updated = workflowService.updateResolution(
                1L,
                0L,
                "  Primary replica failover lag  ",
                "  Promoted healthy standby and drained stale connections  "
        );

        assertEquals("Primary replica failover lag", updated.getRootCauseSummary());
        assertEquals(
                "Promoted healthy standby and drained stale connections",
                updated.getResolutionSummary()
        );
        verifyNoInteractions(incidentHistoryRepository);
    }

    @Test
    void shouldRejectResolutionUpdateWhenExpectedVersionIsStale() {
        Incident incident = incidentWithStatus(IncidentStatus.RESOLVED);
        ReflectionTestUtils.setField(incident, "version", 2L);
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));

        assertThrows(
                OptimisticLockingFailureException.class,
                () -> workflowService.updateResolution(1L, 1L, "Root cause", "Fix")
        );

        assertNull(incident.getRootCauseSummary());
        assertNull(incident.getResolutionSummary());
    }

    @Test
    void shouldThrowIncidentNotFoundWhenUpdatingResolutionForMissingOrArchivedIncident() {
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.empty());

        assertThrows(
                IncidentNotFoundException.class,
                () -> workflowService.updateResolution(99L, 0L, "Root cause", "Fix")
        );
    }

    @Test
    void shouldRejectBlankResolutionSummariesBeforeQueryingRepository() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> workflowService.updateResolution(1L, 0L, "   ", null)
        );

        assertEquals(
                "At least one of rootCauseSummary or resolutionSummary must be provided",
                exception.getMessage()
        );
        verifyNoInteractions(incidentRepository, incidentHistoryRepository);
    }

    @Test
    void shouldRejectInvalidIncidentIdOnUpdateResolutionBeforeQueryingRepository() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> workflowService.updateResolution(0L, 0L, "Root cause", null)
        );

        assertEquals("Invalid incident ID", exception.getMessage());
        verifyNoInteractions(incidentRepository, incidentHistoryRepository);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private Incident incidentWithStatus(IncidentStatus status) {
        Incident incident = new Incident(
                "Database Connection Failure",
                "Primary database connections exhausted",
                Severity.P1,
                status,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(incident, "version", 0L);
        return incident;
    }
}
