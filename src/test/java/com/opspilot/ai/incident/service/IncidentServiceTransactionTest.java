package com.opspilot.ai.incident.service;

import com.opspilot.ai.common.exception.InvalidIncidentStatusTransitionException;
import com.opspilot.ai.incident.dto.CreateIncidentRequest;
import com.opspilot.ai.incident.dto.UpdateIncidentRequest;
import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.Incident;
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
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(IncidentService.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class IncidentServiceTransactionTest {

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

    @Test
    void shouldRollBackIncidentCreationWhenHistoryPersistenceFails() {

        // Arrange
        CreateIncidentRequest request = new CreateIncidentRequest(
                "Transactional Rollback Check",
                "Incident must not remain persisted if CREATED history save fails",
                Severity.P1,
                "Aslam",
                "Backend Engineer"
        );

        doThrow(new RuntimeException("Simulated history persistence failure"))
                .when(incidentHistoryRepository)
                .save(any(IncidentHistory.class));

        // Act
        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> incidentService.createIncident(request)
        );

        // Assert
        assertEquals("Simulated history persistence failure", exception.getMessage());
        assertEquals(0, incidentRepository.count());
        assertEquals(0, incidentHistoryRepository.count());
    }

    @Test
    void shouldRollBackIncidentArchivalWhenHistoryPersistenceFails() {

        // Arrange — create an active incident with its CREATED history persisted
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Archival Rollback Check",
                "Incident must stay active if ARCHIVED history save fails",
                Severity.P1,
                "Aslam",
                "Backend Engineer"
        ));
        Long incidentId = created.getId();

        doThrow(new RuntimeException("Simulated archival history failure"))
                .when(incidentHistoryRepository)
                .save(any(IncidentHistory.class));

        // Act
        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> incidentService.deleteIncident(incidentId)
        );

        // Assert — archival must have rolled back so archivedAt remains null
        assertEquals("Simulated archival history failure", exception.getMessage());

        reset(incidentHistoryRepository);
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertNull(reloaded.getArchivedAt());
        assertEquals(incidentId, incidentService.getIncidentById(incidentId).getId());
        assertEquals(1, incidentHistoryRepository.count());
    }

    @Test
    void shouldRollBackIncidentDetailChangesWhenReassignmentOfClosedIncidentFails() {

        // Arrange — persist a CLOSED incident directly in H2
        Incident closed = incidentRepository.saveAndFlush(new Incident(
                "Original Closed Title",
                "Original closed description",
                Severity.P3,
                IncidentStatus.CLOSED,
                "Aslam",
                "Backend Engineer",
                defaultOrganization
        ));
        Long incidentId = closed.getId();

        UpdateIncidentRequest request = new UpdateIncidentRequest();
        request.setExpectedVersion(0L);
        request.setTitle("Mutated Title Before Reassign Failure");
        request.setDescription("Mutated description before failure");
        request.setSeverity(Severity.P1);
        request.setAssigneeName("Priya");
        request.setAssigneeRole("Senior SRE");
        request.setReason("Should fail on closed incident");
        request.setActorName("Aslam");
        request.setActorType(ActorType.HUMAN);

        // Act
        InvalidIncidentStatusTransitionException exception = assertThrows(
                InvalidIncidentStatusTransitionException.class,
                () -> incidentService.updateIncident(incidentId, request)
        );

        // Assert — title, description, severity, assignee, and version must all roll back
        assertEquals("Cannot reassign a CLOSED incident", exception.getMessage());

        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals("Original Closed Title", reloaded.getTitle());
        assertEquals("Original closed description", reloaded.getDescription());
        assertEquals(Severity.P3, reloaded.getSeverity());
        assertEquals(IncidentStatus.CLOSED, reloaded.getStatus());
        assertEquals("Aslam", reloaded.getAssigneeName());
        assertEquals("Backend Engineer", reloaded.getAssigneeRole());
        assertEquals(0L, reloaded.getVersion());
        assertEquals(0, incidentHistoryRepository.count());
    }

    @Test
    void shouldRollBackIncidentUpdateAndReassignmentWhenHistoryPersistenceFails() {

        // Arrange — create active incident with its CREATED history persisted
        Incident created = incidentService.createIncident(new CreateIncidentRequest(
                "Original Active Title",
                "Original active description",
                Severity.P2,
                "Aslam",
                "Backend Engineer"
        ));
        Long incidentId = created.getId();

        UpdateIncidentRequest request = new UpdateIncidentRequest();
        request.setExpectedVersion(0L);
        request.setTitle("Updated Title Should Roll Back");
        request.setDescription("Updated description should roll back");
        request.setSeverity(Severity.P1);
        request.setAssigneeName("Priya");
        request.setAssigneeRole("Senior SRE");
        request.setReason("Shift handoff");
        request.setActorName("Aslam");
        request.setActorType(ActorType.HUMAN);

        doThrow(new RuntimeException("Simulated reassignment history failure"))
                .when(incidentHistoryRepository)
                .save(any(IncidentHistory.class));

        // Act
        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> incidentService.updateIncident(incidentId, request)
        );

        // Assert — every detail change and reassignment must roll back atomically
        assertEquals("Simulated reassignment history failure", exception.getMessage());

        reset(incidentHistoryRepository);
        Incident reloaded = incidentRepository.findById(incidentId).orElseThrow();
        assertEquals("Original Active Title", reloaded.getTitle());
        assertEquals("Original active description", reloaded.getDescription());
        assertEquals(Severity.P2, reloaded.getSeverity());
        assertEquals("Aslam", reloaded.getAssigneeName());
        assertEquals("Backend Engineer", reloaded.getAssigneeRole());
        assertEquals(0L, reloaded.getVersion());
        assertEquals(1, incidentHistoryRepository.count());
    }
}
