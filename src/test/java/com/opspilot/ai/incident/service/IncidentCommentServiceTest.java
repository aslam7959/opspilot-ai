package com.opspilot.ai.incident.service;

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
import com.opspilot.ai.incident.repository.IncidentCommentRepository;
import com.opspilot.ai.incident.repository.IncidentRepository;
import com.opspilot.ai.organization.model.Organization;
import com.opspilot.ai.organization.model.OrganizationStatus;
import com.opspilot.ai.organization.repository.OrganizationRepository;
import com.opspilot.ai.support.TestFixtures;
import com.opspilot.ai.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IncidentCommentServiceTest {

    @Mock
    private IncidentCommentRepository incidentCommentRepository;

    @Mock
    private IncidentRepository incidentRepository;

    @Mock
    private OrganizationRepository organizationRepository;

    @InjectMocks
    private IncidentCommentService commentService;

    private Organization defaultOrg;

    @BeforeEach
    void setUp() {
        defaultOrg = TestFixtures.defaultOrganization();
        TenantContext.setCurrentOrganizationId(defaultOrg.getId());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void shouldAddCommentWithDefaultInvestigationTypeAndDerivedOrganizationId() {
        Incident incident = TestFixtures.incident(
                "DB Pool Exhaustion", Severity.P1, IncidentStatus.INVESTIGATING, defaultOrg);
        ReflectionTestUtils.setField(incident, "id", 10L);

        CreateIncidentCommentRequest request = new CreateIncidentCommentRequest();
        request.setBody("Inspecting slow queries");
        request.setAuthorName("Aslam");
        request.setAuthorType(ActorType.HUMAN);

        when(organizationRepository.findById(defaultOrg.getId())).thenReturn(Optional.of(defaultOrg));
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));
        when(incidentCommentRepository.save(any(IncidentComment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        IncidentComment result = commentService.addComment(10L, request);

        ArgumentCaptor<IncidentComment> captor = ArgumentCaptor.forClass(IncidentComment.class);
        verify(incidentCommentRepository).save(captor.capture());

        IncidentComment saved = captor.getValue();
        assertSame(result, saved);
        assertEquals(defaultOrg.getId(), saved.getOrganizationId());
        assertEquals(CommentType.INVESTIGATION, saved.getCommentType());
        assertEquals("Inspecting slow queries", saved.getBody());
        assertEquals("Aslam", saved.getAuthorName());
        assertEquals(ActorType.HUMAN, saved.getAuthorType());
    }

    @Test
    void shouldRejectAddCommentWhenTenantContextIsMissing() {
        TenantContext.clear();
        CreateIncidentCommentRequest request = new CreateIncidentCommentRequest();
        request.setBody("Note");
        request.setAuthorName("Aslam");
        request.setAuthorType(ActorType.HUMAN);

        assertThrows(IllegalStateException.class, () -> commentService.addComment(10L, request));
        verifyNoInteractions(incidentRepository, incidentCommentRepository);
    }

    @Test
    void shouldRejectAddCommentWhenOrganizationIsSuspended() {
        Organization suspendedOrg = TestFixtures.organizationWithStatus(
                1L, "Suspended Org", OrganizationStatus.SUSPENDED);
        when(organizationRepository.findById(1L)).thenReturn(Optional.of(suspendedOrg));

        CreateIncidentCommentRequest request = new CreateIncidentCommentRequest();
        request.setBody("Note");
        request.setAuthorName("Aslam");
        request.setAuthorType(ActorType.HUMAN);

        assertThrows(IllegalStateException.class, () -> commentService.addComment(10L, request));
        verifyNoInteractions(incidentRepository, incidentCommentRepository);
    }

    @Test
    void shouldRejectAddCommentWhenIncidentBelongsToDifferentOrganization() {
        Organization otherOrg = TestFixtures.organizationWithId(2L, "Other Org");
        Incident otherOrgIncident = TestFixtures.incident(
                "Other Org Incident", Severity.P1, IncidentStatus.INVESTIGATING, otherOrg);

        when(organizationRepository.findById(defaultOrg.getId())).thenReturn(Optional.of(defaultOrg));
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(otherOrgIncident));

        CreateIncidentCommentRequest request = new CreateIncidentCommentRequest();
        request.setBody("Cross-org comment");
        request.setAuthorName("Aslam");
        request.setAuthorType(ActorType.HUMAN);

        assertThrows(IllegalStateException.class, () -> commentService.addComment(10L, request));
        verifyNoInteractions(incidentCommentRepository);
    }

    @Test
    void shouldThrowIncidentNotFoundWhenAddingCommentToMissingOrArchivedIncident() {
        when(organizationRepository.findById(defaultOrg.getId())).thenReturn(Optional.of(defaultOrg));
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.empty());

        CreateIncidentCommentRequest request = new CreateIncidentCommentRequest();
        request.setBody("Note");
        request.setAuthorName("Aslam");
        request.setAuthorType(ActorType.HUMAN);

        assertThrows(IncidentNotFoundException.class, () -> commentService.addComment(99L, request));
        verifyNoInteractions(incidentCommentRepository);
    }

    @Test
    void shouldReturnPaginatedCommentsForExistingOrArchivedIncident() {
        Incident incident = TestFixtures.incident(
                "Archived Incident", Severity.P2, IncidentStatus.CLOSED, defaultOrg);
        IncidentComment entry = new IncidentComment(
                incident, CommentType.RESOLUTION, "Resolved", "Aslam", ActorType.HUMAN);
        Page<IncidentComment> expected = new PageImpl<>(List.of(entry), PageRequest.of(0, 20), 1);

        when(incidentRepository.existsById(5L)).thenReturn(true);
        when(incidentCommentRepository.findByIncidentIdOrderByCreatedAtAscIdAsc(
                eq(5L), any(Pageable.class)))
                .thenReturn(expected);

        Page<IncidentComment> result = commentService.getComments(5L, 0, 20);

        assertSame(expected, result);
        verify(incidentRepository).existsById(5L);
    }

    @Test
    void shouldValidateIncidentAndPaginationParametersOnGetComments() {
        assertThrows(IllegalArgumentException.class, () -> commentService.getComments(0L, 0, 20));

        when(incidentRepository.existsById(99L)).thenReturn(false);
        assertThrows(IncidentNotFoundException.class, () -> commentService.getComments(99L, 0, 20));

        when(incidentRepository.existsById(1L)).thenReturn(true);
        assertThrows(IllegalArgumentException.class, () -> commentService.getComments(1L, -1, 20));
        assertThrows(IllegalArgumentException.class, () -> commentService.getComments(1L, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> commentService.getComments(1L, 0, 101));
    }

    @Test
    void shouldUpdateCommentWhenExpectedVersionMatches() {
        Incident incident = TestFixtures.incident(
                "DB Pool Exhaustion", Severity.P1, IncidentStatus.INVESTIGATING, defaultOrg);
        IncidentComment existing = new IncidentComment(
                incident, CommentType.INVESTIGATION, "Old body", "Aslam", ActorType.HUMAN);
        ReflectionTestUtils.setField(existing, "id", 3L);
        ReflectionTestUtils.setField(existing, "version", 1L);

        UpdateIncidentCommentRequest request = new UpdateIncidentCommentRequest();
        request.setExpectedVersion(1L);
        request.setBody("Updated body");
        request.setCommentType(CommentType.RESOLUTION);

        when(organizationRepository.findById(defaultOrg.getId())).thenReturn(Optional.of(defaultOrg));
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));
        when(incidentCommentRepository.findByIdAndIncidentId(3L, 10L))
                .thenReturn(Optional.of(existing));

        IncidentComment updated = commentService.updateComment(10L, 3L, request);

        assertEquals("Updated body", updated.getBody());
        assertEquals(CommentType.RESOLUTION, updated.getCommentType());
    }

    @Test
    void shouldRejectUpdateCommentWhenExpectedVersionIsStale() {
        Incident incident = TestFixtures.incident(
                "DB Pool Exhaustion", Severity.P1, IncidentStatus.INVESTIGATING, defaultOrg);
        IncidentComment existing = new IncidentComment(
                incident, CommentType.INVESTIGATION, "Original body", "Aslam", ActorType.HUMAN);
        ReflectionTestUtils.setField(existing, "version", 2L);

        UpdateIncidentCommentRequest request = new UpdateIncidentCommentRequest();
        request.setExpectedVersion(1L);
        request.setBody("Stale update");

        when(organizationRepository.findById(defaultOrg.getId())).thenReturn(Optional.of(defaultOrg));
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));
        when(incidentCommentRepository.findByIdAndIncidentId(3L, 10L))
                .thenReturn(Optional.of(existing));

        assertThrows(OptimisticLockingFailureException.class,
                () -> commentService.updateComment(10L, 3L, request));
        assertEquals("Original body", existing.getBody());
    }

    @Test
    void shouldThrowIncidentCommentNotFoundWhenCommentDoesNotExistForIncident() {
        Incident incident = TestFixtures.incident(
                "DB Pool Exhaustion", Severity.P1, IncidentStatus.INVESTIGATING, defaultOrg);

        UpdateIncidentCommentRequest request = new UpdateIncidentCommentRequest();
        request.setExpectedVersion(0L);
        request.setBody("Updated body");

        when(organizationRepository.findById(defaultOrg.getId())).thenReturn(Optional.of(defaultOrg));
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(incident));
        when(incidentCommentRepository.findByIdAndIncidentId(999L, 10L))
                .thenReturn(Optional.empty());

        assertThrows(IncidentCommentNotFoundException.class,
                () -> commentService.updateComment(10L, 999L, request));
    }

    @Test
    void shouldAllowAddingAndUpdatingCommentsOnClosedNonArchivedIncident() {
        Incident closedIncident = TestFixtures.incident(
                "Closed Outage", Severity.P2, IncidentStatus.CLOSED, defaultOrg);
        ReflectionTestUtils.setField(closedIncident, "id", 12L);

        CreateIncidentCommentRequest createRequest = new CreateIncidentCommentRequest();
        createRequest.setCommentType(CommentType.RESOLUTION);
        createRequest.setBody("Post-closure follow-up verification complete");
        createRequest.setAuthorName("Aslam");
        createRequest.setAuthorType(ActorType.HUMAN);

        when(organizationRepository.findById(defaultOrg.getId())).thenReturn(Optional.of(defaultOrg));
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(Optional.of(closedIncident));
        when(incidentCommentRepository.save(any(IncidentComment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        IncidentComment created = commentService.addComment(12L, createRequest);
        ReflectionTestUtils.setField(created, "id", 50L);
        ReflectionTestUtils.setField(created, "version", 0L);

        assertEquals("Post-closure follow-up verification complete", created.getBody());
        assertEquals(CommentType.RESOLUTION, created.getCommentType());

        UpdateIncidentCommentRequest updateRequest = new UpdateIncidentCommentRequest();
        updateRequest.setExpectedVersion(0L);
        updateRequest.setBody("Updated post-closure verification note");
        when(incidentCommentRepository.findByIdAndIncidentId(50L, 12L))
                .thenReturn(Optional.of(created));

        IncidentComment updated = commentService.updateComment(12L, 50L, updateRequest);
        assertEquals("Updated post-closure verification note", updated.getBody());
        assertEquals(CommentType.RESOLUTION, updated.getCommentType());
    }
}

