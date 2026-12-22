package com.opspilot.ai.incident.repository;

import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.CommentType;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentComment;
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
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class IncidentCommentRepositoryTest {

    @Autowired
    private IncidentCommentRepository commentRepository;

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
    void shouldPersistCommentWithOrganizationIdVersionAndTimestamps() {
        Incident incident = persistIncident("Database Pool Exhaustion");

        IncidentComment saved = commentRepository.saveAndFlush(new IncidentComment(
                incident,
                CommentType.INVESTIGATION,
                "Checked Hikari active connections: 100/100",
                "Aslam",
                ActorType.HUMAN
        ));
        Long savedId = saved.getId();
        entityManager.clear();

        IncidentComment reloaded = commentRepository.findById(savedId).orElseThrow();
        assertEquals(savedId, reloaded.getId());
        assertEquals(0L, reloaded.getVersion());
        assertEquals(incident.getId(), reloaded.getIncidentId());
        assertEquals(defaultOrganization.getId(), reloaded.getOrganizationId());
        assertEquals(CommentType.INVESTIGATION, reloaded.getCommentType());
        assertEquals("Checked Hikari active connections: 100/100", reloaded.getBody());
        assertEquals("Aslam", reloaded.getAuthorName());
        assertEquals(ActorType.HUMAN, reloaded.getAuthorType());
        assertNotNull(reloaded.getCreatedAt());
        assertNotNull(reloaded.getUpdatedAt());
    }

    @Test
    void shouldIncrementVersionWhenCommentIsUpdated() {
        Incident incident = persistIncident("Redis Timeout");
        IncidentComment comment = commentRepository.saveAndFlush(new IncidentComment(
                incident,
                CommentType.INVESTIGATION,
                "Initial observation",
                "Aslam",
                ActorType.HUMAN
        ));
        assertEquals(0L, comment.getVersion());

        comment.updateContent("Updated observation after failover", CommentType.STATUS_UPDATE);
        commentRepository.saveAndFlush(comment);
        entityManager.clear();

        IncidentComment reloaded = commentRepository.findById(comment.getId()).orElseThrow();
        assertEquals(1L, reloaded.getVersion());
        assertEquals("Updated observation after failover", reloaded.getBody());
        assertEquals(CommentType.STATUS_UPDATE, reloaded.getCommentType());
    }

    @Test
    void shouldReturnCommentsOrderedChronologicallyAndScopedToIncident() {
        Incident incidentA = persistIncident("Incident A");
        Incident incidentB = persistIncident("Incident B");

        IncidentComment third = commentRepository.saveAndFlush(new IncidentComment(
                incidentA, CommentType.RESOLUTION, "Third chronologically", "Aslam", ActorType.HUMAN));
        IncidentComment first = commentRepository.saveAndFlush(new IncidentComment(
                incidentA, CommentType.INVESTIGATION, "First chronologically", "Aslam", ActorType.HUMAN));
        IncidentComment second = commentRepository.saveAndFlush(new IncidentComment(
                incidentA, CommentType.AI_NOTE, "Second chronologically", "ops-triage-agent", ActorType.AI_AGENT));
        commentRepository.saveAndFlush(new IncidentComment(
                incidentB, CommentType.INVESTIGATION, "Other incident comment", "Priya", ActorType.HUMAN));

        updateCreatedAt(first.getId(), LocalDateTime.of(2026, 5, 1, 10, 0, 0));
        updateCreatedAt(second.getId(), LocalDateTime.of(2026, 5, 1, 10, 5, 0));
        updateCreatedAt(third.getId(), LocalDateTime.of(2026, 5, 1, 10, 10, 0));
        entityManager.clear();

        Page<IncidentComment> firstPage = commentRepository.findByIncidentIdOrderByCreatedAtAscIdAsc(
                incidentA.getId(), PageRequest.of(0, 2));
        assertEquals(3, firstPage.getTotalElements());
        assertEquals(2, firstPage.getTotalPages());
        assertEquals(
                List.of("First chronologically", "Second chronologically"),
                firstPage.getContent().stream().map(IncidentComment::getBody).toList()
        );

        Page<IncidentComment> secondPage = commentRepository.findByIncidentIdOrderByCreatedAtAscIdAsc(
                incidentA.getId(), PageRequest.of(1, 2));
        assertEquals(List.of("Third chronologically"),
                secondPage.getContent().stream().map(IncidentComment::getBody).toList());
    }

    @Test
    void shouldFindCommentOnlyWhenIncidentIdMatches() {
        Incident incidentA = persistIncident("Incident A");
        Incident incidentB = persistIncident("Incident B");

        IncidentComment comment = commentRepository.saveAndFlush(new IncidentComment(
                incidentA, CommentType.INVESTIGATION, "Comment on A", "Aslam", ActorType.HUMAN));
        entityManager.clear();

        Optional<IncidentComment> matching = commentRepository.findByIdAndIncidentId(
                comment.getId(), incidentA.getId());
        Optional<IncidentComment> wrongIncident = commentRepository.findByIdAndIncidentId(
                comment.getId(), incidentB.getId());

        assertTrue(matching.isPresent());
        assertFalse(wrongIncident.isPresent());
    }

    private Incident persistIncident(String title) {
        return entityManager.persistAndFlush(new Incident(
                title,
                "Description for " + title,
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                "Aslam",
                "Backend Engineer",
                defaultOrganization
        ));
    }

    private void updateCreatedAt(Long commentId, LocalDateTime timestamp) {
        entityManager.getEntityManager()
                .createNativeQuery("UPDATE incident_comments SET created_at = :timestamp WHERE id = :id")
                .setParameter("timestamp", timestamp)
                .setParameter("id", commentId)
                .executeUpdate();
        entityManager.flush();
    }
}

