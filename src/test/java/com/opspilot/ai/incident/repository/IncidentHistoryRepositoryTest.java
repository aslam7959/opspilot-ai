package com.opspilot.ai.incident.repository;

import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentEventType;
import com.opspilot.ai.incident.model.IncidentHistory;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;
import com.opspilot.ai.organization.model.Organization;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class IncidentHistoryRepositoryTest {

    @Autowired
    private IncidentHistoryRepository incidentHistoryRepository;

    @Autowired
    private TestEntityManager entityManager;

    private Organization defaultOrganization;

    @BeforeEach
    void setUpOrganization() {
        defaultOrganization = entityManager.persistAndFlush(
                new Organization("OpsPilot Test Org")
        );
    }

    @Test
    void shouldPersistAndRetrieveIncidentHistoryRecord() {

        // Arrange
        Incident incident = persistIncident("Database Connection Failure", IncidentStatus.REPORTED);
        IncidentHistory history = IncidentHistory.forCreation(incident, "  Aslam  ", ActorType.HUMAN);

        // Act
        IncidentHistory saved = incidentHistoryRepository.saveAndFlush(history);
        Long savedId = saved.getId();
        entityManager.clear();

        // Assert
        assertNotNull(savedId);

        IncidentHistory reloaded = incidentHistoryRepository.findById(savedId).orElseThrow();
        assertEquals(savedId, reloaded.getId());
        assertEquals(incident.getId(), reloaded.getIncident().getId());
        assertEquals(defaultOrganization.getId(), reloaded.getOrganizationId());
        assertEquals(IncidentEventType.CREATED, reloaded.getEventType());
        assertNull(reloaded.getPreviousStatus());
        assertEquals(IncidentStatus.REPORTED, reloaded.getNewStatus());
        assertNull(reloaded.getPreviousAssigneeName());
        assertNull(reloaded.getPreviousAssigneeRole());
        assertEquals("Aslam", reloaded.getNewAssigneeName());
        assertEquals("Backend Engineer", reloaded.getNewAssigneeRole());
        assertNull(reloaded.getReason());
        assertEquals("Aslam", reloaded.getActorName());
        assertEquals(ActorType.HUMAN, reloaded.getActorType());
        assertNotNull(reloaded.getChangedAt());
    }

    @Test
    void shouldPersistAndRetrieveAllEventTypesStatusesAndActorTypes() {

        // Arrange
        Incident incident = persistIncident("Payment Gateway Outage", IncidentStatus.RESOLVED);
        incident.reopen();
        entityManager.flush();

        IncidentHistory created = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forCreation(incident, "Aslam", ActorType.HUMAN)
        );
        IncidentHistory statusChanged = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forStatusChange(
                        incident,
                        IncidentStatus.REPORTED,
                        IncidentStatus.ACKNOWLEDGED,
                        "ops-triage-agent",
                        ActorType.AI_AGENT
                )
        );
        IncidentHistory reopened = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forReopen(
                        incident,
                        "Error rate spiked again after hotfix",
                        "Priya",
                        ActorType.HUMAN
                )
        );
        IncidentHistory assigned = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forAssignment(
                        incident,
                        "Rahul",
                        "Senior SRE",
                        "auto-router",
                        ActorType.SYSTEM
                )
        );
        IncidentHistory reassigned = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forReassignment(
                        incident,
                        "Rahul",
                        "Senior SRE",
                        "Priya",
                        "Incident Commander",
                        "Aslam",
                        ActorType.HUMAN
                )
        );
        entityManager.clear();

        // Act & Assert
        IncidentHistory loadedCreated = incidentHistoryRepository.findById(created.getId()).orElseThrow();
        assertEquals(IncidentEventType.CREATED, loadedCreated.getEventType());
        assertEquals(IncidentStatus.REPORTED, loadedCreated.getNewStatus());
        assertEquals(ActorType.HUMAN, loadedCreated.getActorType());

        IncidentHistory loadedStatusChanged = incidentHistoryRepository.findById(statusChanged.getId()).orElseThrow();
        assertEquals(IncidentEventType.STATUS_CHANGED, loadedStatusChanged.getEventType());
        assertEquals(IncidentStatus.REPORTED, loadedStatusChanged.getPreviousStatus());
        assertEquals(IncidentStatus.ACKNOWLEDGED, loadedStatusChanged.getNewStatus());
        assertEquals(ActorType.AI_AGENT, loadedStatusChanged.getActorType());
        assertEquals("ops-triage-agent", loadedStatusChanged.getActorName());

        IncidentHistory loadedReopened = incidentHistoryRepository.findById(reopened.getId()).orElseThrow();
        assertEquals(IncidentEventType.REOPENED, loadedReopened.getEventType());
        assertEquals(IncidentStatus.RESOLVED, loadedReopened.getPreviousStatus());
        assertEquals(IncidentStatus.INVESTIGATING, loadedReopened.getNewStatus());
        assertEquals("Error rate spiked again after hotfix", loadedReopened.getReason());
        assertEquals(ActorType.HUMAN, loadedReopened.getActorType());

        IncidentHistory loadedAssigned = incidentHistoryRepository.findById(assigned.getId()).orElseThrow();
        assertEquals(IncidentEventType.ASSIGNED, loadedAssigned.getEventType());
        assertNull(loadedAssigned.getPreviousAssigneeName());
        assertEquals("Rahul", loadedAssigned.getNewAssigneeName());
        assertEquals("Senior SRE", loadedAssigned.getNewAssigneeRole());
        assertEquals(ActorType.SYSTEM, loadedAssigned.getActorType());

        IncidentHistory loadedReassigned = incidentHistoryRepository.findById(reassigned.getId()).orElseThrow();
        assertEquals(IncidentEventType.REASSIGNED, loadedReassigned.getEventType());
        assertEquals("Rahul", loadedReassigned.getPreviousAssigneeName());
        assertEquals("Senior SRE", loadedReassigned.getPreviousAssigneeRole());
        assertEquals("Priya", loadedReassigned.getNewAssigneeName());
        assertEquals("Incident Commander", loadedReassigned.getNewAssigneeRole());
        assertEquals(ActorType.HUMAN, loadedReassigned.getActorType());
    }

    @Test
    void shouldGenerateChangedAtAutomaticallyOnPersist() {

        // Arrange
        Incident incident = persistIncident("Cache Latency Spike", IncidentStatus.REPORTED);
        IncidentHistory history = IncidentHistory.forCreation(incident, "Aslam", ActorType.HUMAN);
        assertNull(history.getChangedAt());

        LocalDateTime lowerBound = LocalDateTime.now().minusSeconds(2);

        // Act
        IncidentHistory saved = incidentHistoryRepository.saveAndFlush(history);
        Long savedId = saved.getId();
        entityManager.clear();

        LocalDateTime upperBound = LocalDateTime.now().plusSeconds(2);

        // Assert
        IncidentHistory reloaded = incidentHistoryRepository.findById(savedId).orElseThrow();
        assertNotNull(reloaded.getChangedAt());
        assertFalse(reloaded.getChangedAt().isBefore(lowerBound));
        assertFalse(reloaded.getChangedAt().isAfter(upperBound));
    }

    @Test
    void shouldRestrictHistoryRetrievalToRequestedIncident() {

        // Arrange
        Incident incidentA = persistIncident("Incident A", IncidentStatus.REPORTED);
        Incident incidentB = persistIncident("Incident B", IncidentStatus.REPORTED);

        IncidentHistory historyA1 = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forCreation(incidentA, "Aslam", ActorType.HUMAN)
        );
        IncidentHistory historyA2 = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forStatusChange(
                        incidentA,
                        IncidentStatus.REPORTED,
                        IncidentStatus.INVESTIGATING,
                        "Aslam",
                        ActorType.HUMAN
                )
        );
        incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forCreation(incidentB, "Rahul", ActorType.HUMAN)
        );
        incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forAssignment(incidentB, "Priya", "SRE", "Rahul", ActorType.HUMAN)
        );
        entityManager.clear();

        // Act
        Page<IncidentHistory> page = incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(
                incidentA.getId(),
                PageRequest.of(0, 10)
        );

        // Assert
        assertEquals(2, page.getTotalElements());
        assertEquals(2, page.getContent().size());
        assertTrue(page.getContent().stream()
                .allMatch(h -> incidentA.getId().equals(h.getIncident().getId())));
        List<Long> returnedIds = page.getContent().stream().map(IncidentHistory::getId).toList();
        assertTrue(returnedIds.containsAll(List.of(historyA1.getId(), historyA2.getId())));
    }

    @Test
    void shouldOrderHistoryByChangedAtDescendingBeforeId() {

        // Arrange
        Incident incident = persistIncident("Ordering Check Incident", IncidentStatus.REPORTED);

        Long firstId = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forCreation(incident, "Aslam", ActorType.HUMAN)
        ).getId();
        Long secondId = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forStatusChange(
                        incident,
                        IncidentStatus.REPORTED,
                        IncidentStatus.ACKNOWLEDGED,
                        "Aslam",
                        ActorType.HUMAN
                )
        ).getId();
        Long thirdId = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forStatusChange(
                        incident,
                        IncidentStatus.ACKNOWLEDGED,
                        IncidentStatus.INVESTIGATING,
                        "Aslam",
                        ActorType.HUMAN
                )
        ).getId();

        // Assign distinct timestamps where the lowest ID has the latest timestamp
        // to prove primary ordering is changed_at DESC rather than id DESC.
        updateChangedAt(firstId, LocalDateTime.of(2026, 1, 1, 12, 0, 0));
        updateChangedAt(thirdId, LocalDateTime.of(2026, 1, 1, 11, 0, 0));
        updateChangedAt(secondId, LocalDateTime.of(2026, 1, 1, 10, 0, 0));
        entityManager.clear();

        // Act
        Page<IncidentHistory> page = incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(
                incident.getId(),
                PageRequest.of(0, 10)
        );

        // Assert
        List<Long> orderedIds = page.getContent().stream().map(IncidentHistory::getId).toList();
        assertEquals(List.of(firstId, thirdId, secondId), orderedIds);
    }

    @Test
    void shouldBreakChangedAtTiesUsingIdDescending() {

        // Arrange
        Incident incident = persistIncident("Tiebreaker Check Incident", IncidentStatus.REPORTED);

        Long firstId = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forCreation(incident, "Aslam", ActorType.HUMAN)
        ).getId();
        Long secondId = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forStatusChange(
                        incident,
                        IncidentStatus.REPORTED,
                        IncidentStatus.ACKNOWLEDGED,
                        "Aslam",
                        ActorType.HUMAN
                )
        ).getId();
        Long thirdId = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forStatusChange(
                        incident,
                        IncidentStatus.ACKNOWLEDGED,
                        IncidentStatus.INVESTIGATING,
                        "Aslam",
                        ActorType.HUMAN
                )
        ).getId();

        // Force identical timestamps via native SQL inside the rolled-back test transaction
        // so secondary id DESC ordering is verified deterministically without clock assumptions.
        LocalDateTime identicalTimestamp = LocalDateTime.of(2026, 1, 1, 12, 0, 0);
        updateChangedAt(firstId, identicalTimestamp);
        updateChangedAt(secondId, identicalTimestamp);
        updateChangedAt(thirdId, identicalTimestamp);
        entityManager.clear();

        // Act
        Page<IncidentHistory> page = incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(
                incident.getId(),
                PageRequest.of(0, 10)
        );

        // Assert
        List<Long> orderedIds = page.getContent().stream().map(IncidentHistory::getId).toList();
        assertEquals(List.of(thirdId, secondId, firstId), orderedIds);
    }

    @Test
    void shouldPaginateIncidentHistoryAccurately() {

        // Arrange
        Incident incident = persistIncident("Paginated History Incident", IncidentStatus.REPORTED);

        Long id1 = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forCreation(incident, "Aslam", ActorType.HUMAN)
        ).getId();
        Long id2 = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forStatusChange(
                        incident, IncidentStatus.REPORTED, IncidentStatus.ACKNOWLEDGED, "Aslam", ActorType.HUMAN
                )
        ).getId();
        Long id3 = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forStatusChange(
                        incident, IncidentStatus.ACKNOWLEDGED, IncidentStatus.INVESTIGATING, "Aslam", ActorType.HUMAN
                )
        ).getId();
        Long id4 = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forStatusChange(
                        incident, IncidentStatus.INVESTIGATING, IncidentStatus.IN_PROGRESS, "Aslam", ActorType.HUMAN
                )
        ).getId();
        Long id5 = incidentHistoryRepository.saveAndFlush(
                IncidentHistory.forStatusChange(
                        incident, IncidentStatus.IN_PROGRESS, IncidentStatus.RESOLVED, "Aslam", ActorType.HUMAN
                )
        ).getId();

        updateChangedAt(id1, LocalDateTime.of(2026, 1, 1, 10, 0, 0));
        updateChangedAt(id2, LocalDateTime.of(2026, 1, 1, 11, 0, 0));
        updateChangedAt(id3, LocalDateTime.of(2026, 1, 1, 12, 0, 0));
        updateChangedAt(id4, LocalDateTime.of(2026, 1, 1, 13, 0, 0));
        updateChangedAt(id5, LocalDateTime.of(2026, 1, 1, 14, 0, 0));
        entityManager.clear();

        // Act
        Page<IncidentHistory> page0 = incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(
                incident.getId(), PageRequest.of(0, 2)
        );
        Page<IncidentHistory> page1 = incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(
                incident.getId(), PageRequest.of(1, 2)
        );
        Page<IncidentHistory> page2 = incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(
                incident.getId(), PageRequest.of(2, 2)
        );
        Page<IncidentHistory> outOfRangePage = incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(
                incident.getId(), PageRequest.of(3, 2)
        );

        // Assert
        assertEquals(5, page0.getTotalElements());
        assertEquals(3, page0.getTotalPages());
        assertEquals(0, page0.getNumber());
        assertEquals(List.of(id5, id4), page0.getContent().stream().map(IncidentHistory::getId).toList());

        assertEquals(1, page1.getNumber());
        assertEquals(List.of(id3, id2), page1.getContent().stream().map(IncidentHistory::getId).toList());

        assertEquals(2, page2.getNumber());
        assertEquals(List.of(id1), page2.getContent().stream().map(IncidentHistory::getId).toList());

        assertEquals(3, outOfRangePage.getNumber());
        assertTrue(outOfRangePage.getContent().isEmpty());
        assertEquals(5, outOfRangePage.getTotalElements());
    }

    @Test
    void shouldReturnEmptyPageForIncidentWithNoHistory() {

        // Arrange
        Incident incidentWithoutHistory = persistIncident("Fresh Incident", IncidentStatus.REPORTED);
        entityManager.clear();

        // Act
        Page<IncidentHistory> existingIncidentPage =
                incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(
                        incidentWithoutHistory.getId(),
                        PageRequest.of(0, 10)
                );
        Page<IncidentHistory> unknownIncidentPage =
                incidentHistoryRepository.findByIncidentIdOrderByChangedAtDescIdDesc(
                        999_999L,
                        PageRequest.of(0, 10)
                );

        // Assert
        assertTrue(existingIncidentPage.getContent().isEmpty());
        assertEquals(0, existingIncidentPage.getTotalElements());
        assertEquals(0, existingIncidentPage.getTotalPages());

        assertTrue(unknownIncidentPage.getContent().isEmpty());
        assertEquals(0, unknownIncidentPage.getTotalElements());
        assertEquals(0, unknownIncidentPage.getTotalPages());
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private Incident persistIncident(String title, IncidentStatus status) {
        return entityManager.persistAndFlush(new Incident(
                title,
                "Description for " + title,
                Severity.P1,
                status,
                "Aslam",
                "Backend Engineer",
                defaultOrganization
        ));
    }

    private void updateChangedAt(Long historyId, LocalDateTime timestamp) {
        entityManager.getEntityManager()
                .createNativeQuery("UPDATE incident_history SET changed_at = :timestamp WHERE id = :id")
                .setParameter("timestamp", timestamp)
                .setParameter("id", historyId)
                .executeUpdate();
    }
}
