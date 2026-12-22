package com.opspilot.ai.incident.repository;

import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;
import com.opspilot.ai.incident.specification.IncidentSpecification;
import com.opspilot.ai.organization.model.Organization;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class IncidentRepositoryTest {

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private TestEntityManager entityManager;

    private Organization defaultOrganization;

    @BeforeEach
    void setUpOrganization() {
        defaultOrganization = entityManager.persistAndFlush(
                new Organization("OpsPilot Test Org")
        );
    }

    // -------------------------------------------------------------------------
    // Group A — CRUD and persistence lifecycle
    // -------------------------------------------------------------------------

    @Test
    void shouldSaveIncidentWithGeneratedIdAndTimestamps() {

        // Arrange
        Incident incident = createIncident(
                "Database Connection Failure",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam"
        );

        // Act
        Incident saved = incidentRepository.saveAndFlush(incident);
        Long generatedId = saved.getId();
        entityManager.clear();

        // Assert
        assertNotNull(generatedId);

        Incident reloaded = incidentRepository.findById(generatedId).orElseThrow();
        assertEquals(generatedId, reloaded.getId());
        assertEquals("Database Connection Failure", reloaded.getTitle());
        assertEquals("Description for Database Connection Failure", reloaded.getDescription());
        assertEquals(Severity.P1, reloaded.getSeverity());
        assertEquals(IncidentStatus.REPORTED, reloaded.getStatus());
        assertEquals("Aslam", reloaded.getAssigneeName());
        assertEquals("Backend Engineer", reloaded.getAssigneeRole());
        assertNotNull(reloaded.getCreatedAt());
        assertNotNull(reloaded.getUpdatedAt());
    }

    @Test
    void shouldRetrieveAllPersistedIncidents() {

        // Arrange
        persistIncident("Database Failure", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Payment Timeout", Severity.P2, IncidentStatus.INVESTIGATING, "Rahul");
        persistIncident("Cache Eviction Spike", Severity.P3, IncidentStatus.RESOLVED, "Priya");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> incidents = incidentRepository.findAll();

        // Assert
        assertEquals(3, incidents.size());
        List<String> titles = incidents.stream().map(Incident::getTitle).toList();
        assertTrue(titles.containsAll(List.of(
                "Database Failure",
                "Payment Timeout",
                "Cache Eviction Spike"
        )));
    }

    @Test
    void shouldFindExistingIncidentById() {

        // Arrange
        Incident persisted = persistIncident(
                "Auth Token Expiry",
                Severity.P2,
                IncidentStatus.INVESTIGATING,
                "Rahul"
        );
        Long id = persisted.getId();
        entityManager.flush();
        entityManager.clear();

        // Act
        Optional<Incident> found = incidentRepository.findById(id);

        // Assert
        assertTrue(found.isPresent());
        assertEquals("Auth Token Expiry", found.get().getTitle());
        assertEquals(Severity.P2, found.get().getSeverity());
        assertEquals(IncidentStatus.INVESTIGATING, found.get().getStatus());
        assertEquals("Rahul", found.get().getAssigneeName());
    }

    @Test
    void shouldReturnEmptyOptionalWhenIncidentIdDoesNotExist() {

        // Act
        Optional<Incident> found = incidentRepository.findById(999_999L);

        // Assert
        assertTrue(found.isEmpty());
    }

    @Test
    void shouldUpdatePersistedIncidentAndPreserveCreatedAt() {

        // Arrange
        Incident persisted = persistIncident(
                "Initial Title",
                Severity.P3,
                IncidentStatus.REPORTED,
                "Aslam"
        );
        entityManager.flush();
        Long id = persisted.getId();
        LocalDateTime originalCreatedAt = persisted.getCreatedAt();
        entityManager.clear();

        // Act
        Incident managed = incidentRepository.findById(id).orElseThrow();
        managed.setTitle("Updated Critical Outage");
        managed.setDescription("Escalated to production outage");
        managed.setSeverity(Severity.P1);
        managed.setAssigneeName("Rahul");
        managed.setAssigneeRole("Staff SRE");

        incidentRepository.saveAndFlush(managed);
        entityManager.clear();

        // Assert
        Incident reloaded = incidentRepository.findById(id).orElseThrow();
        assertEquals("Updated Critical Outage", reloaded.getTitle());
        assertEquals("Escalated to production outage", reloaded.getDescription());
        assertEquals(Severity.P1, reloaded.getSeverity());
        assertEquals("Rahul", reloaded.getAssigneeName());
        assertEquals("Staff SRE", reloaded.getAssigneeRole());
        assertEquals(originalCreatedAt, reloaded.getCreatedAt());
        assertNotNull(reloaded.getUpdatedAt());
        assertFalse(reloaded.getUpdatedAt().isBefore(originalCreatedAt));
    }

    @Test
    void shouldDeleteIncidentById() {

        // Arrange
        Incident persisted = persistIncident(
                "Temporary Alert",
                Severity.P4,
                IncidentStatus.REPORTED,
                "Aslam"
        );
        entityManager.flush();
        Long id = persisted.getId();
        entityManager.clear();

        assertTrue(incidentRepository.existsById(id));

        // Act
        incidentRepository.deleteById(id);
        entityManager.flush();
        entityManager.clear();

        // Assert
        assertFalse(incidentRepository.existsById(id));
        assertTrue(incidentRepository.findById(id).isEmpty());
    }

    // -------------------------------------------------------------------------
    // Group B — Derived repository queries
    // -------------------------------------------------------------------------

    @Test
    void shouldFindIncidentsBySeverityAndExcludeUnrelatedRecords() {

        // Arrange
        persistIncident("Primary DB Outage", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Payment Outage", Severity.P1, IncidentStatus.INVESTIGATING, "Rahul");
        persistIncident("Slow Dashboard", Severity.P2, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Minor UI Glitch", Severity.P4, IncidentStatus.RESOLVED, "Priya");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentRepository.findBySeverity(Severity.P1);

        // Assert
        assertEquals(2, results.size());
        assertTrue(results.stream().allMatch(i -> i.getSeverity() == Severity.P1));
        List<String> titles = results.stream().map(Incident::getTitle).toList();
        assertTrue(titles.containsAll(List.of("Primary DB Outage", "Payment Outage")));
        assertFalse(titles.contains("Slow Dashboard"));
        assertFalse(titles.contains("Minor UI Glitch"));
    }

    @Test
    void shouldFindIncidentsByStatusAndExcludeUnrelatedRecords() {

        // Arrange
        persistIncident("Incident One", Severity.P1, IncidentStatus.INVESTIGATING, "Aslam");
        persistIncident("Incident Two", Severity.P2, IncidentStatus.INVESTIGATING, "Rahul");
        persistIncident("Incident Three", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Incident Four", Severity.P3, IncidentStatus.CLOSED, "Priya");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentRepository.findByStatus(IncidentStatus.INVESTIGATING);

        // Assert
        assertEquals(2, results.size());
        assertTrue(results.stream().allMatch(i -> i.getStatus() == IncidentStatus.INVESTIGATING));
        List<String> titles = results.stream().map(Incident::getTitle).toList();
        assertTrue(titles.containsAll(List.of("Incident One", "Incident Two")));
        assertFalse(titles.contains("Incident Three"));
    }

    @Test
    void shouldFindIncidentsBySeverityAndStatusAndExcludeUnrelatedRecords() {

        // Arrange
        persistIncident("Exact Match", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Wrong Status", Severity.P1, IncidentStatus.INVESTIGATING, "Aslam");
        persistIncident("Wrong Severity", Severity.P2, IncidentStatus.REPORTED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentRepository.findBySeverityAndStatus(
                Severity.P1,
                IncidentStatus.REPORTED
        );

        // Assert
        assertEquals(1, results.size());
        assertEquals("Exact Match", results.get(0).getTitle());
    }

    @Test
    void shouldFindIncidentsByAssigneeNameAndExcludeUnrelatedRecords() {

        // Arrange
        persistIncident("Aslam Task 1", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Aslam Task 2", Severity.P2, IncidentStatus.IN_PROGRESS, "Aslam");
        persistIncident("Rahul Task", Severity.P1, IncidentStatus.REPORTED, "Rahul");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentRepository.findByAssigneeName("Aslam");

        // Assert
        assertEquals(2, results.size());
        assertTrue(results.stream().allMatch(i -> "Aslam".equals(i.getAssigneeName())));
        assertFalse(results.stream().anyMatch(i -> "Rahul Task".equals(i.getTitle())));
    }

    // -------------------------------------------------------------------------
    // Group C — Dynamic Specifications
    // -------------------------------------------------------------------------

    @Test
    void shouldFilterUsingSeveritySpecification() {

        // Arrange
        persistIncident("Critical API Down", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Warning Latency", Severity.P3, IncidentStatus.REPORTED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentRepository.findAll(
                IncidentSpecification.hasSeverity(Severity.P1)
        );

        // Assert
        assertEquals(1, results.size());
        assertEquals("Critical API Down", results.get(0).getTitle());
    }

    @Test
    void shouldFilterUsingStatusSpecification() {

        // Arrange
        persistIncident("Resolved Outage", Severity.P1, IncidentStatus.RESOLVED, "Aslam");
        persistIncident("Active Outage", Severity.P1, IncidentStatus.IN_PROGRESS, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentRepository.findAll(
                IncidentSpecification.hasStatus(IncidentStatus.RESOLVED)
        );

        // Assert
        assertEquals(1, results.size());
        assertEquals("Resolved Outage", results.get(0).getTitle());
    }

    @Test
    void shouldFilterUsingAssigneeSpecification() {

        // Arrange
        persistIncident("Queue Backlog", Severity.P2, IncidentStatus.REPORTED, "Priya");
        persistIncident("Disk Full", Severity.P2, IncidentStatus.REPORTED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentRepository.findAll(
                IncidentSpecification.hasAssigneeName("Priya")
        );

        // Assert
        assertEquals(1, results.size());
        assertEquals("Queue Backlog", results.get(0).getTitle());
    }

    @Test
    void shouldFilterUsingCombinedSpecifications() {

        // Arrange
        persistIncident("Database Pool Exhausted", Severity.P1, IncidentStatus.INVESTIGATING, "Aslam");
        persistIncident("Database Pool Exhausted", Severity.P2, IncidentStatus.INVESTIGATING, "Aslam");
        persistIncident("Database Pool Exhausted", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Database Pool Exhausted", Severity.P1, IncidentStatus.INVESTIGATING, "Rahul");
        persistIncident("Payment Gateway Error", Severity.P1, IncidentStatus.INVESTIGATING, "Aslam");
        entityManager.flush();
        entityManager.clear();

        Specification<Incident> combined = IncidentSpecification.hasSeverity(Severity.P1)
                .and(IncidentSpecification.hasStatus(IncidentStatus.INVESTIGATING))
                .and(IncidentSpecification.hasAssigneeName("Aslam"))
                .and(IncidentSpecification.hasTitle("database"));

        // Act
        List<Incident> results = incidentRepository.findAll(combined);

        // Assert
        assertEquals(1, results.size());
        Incident match = results.get(0);
        assertEquals("Database Pool Exhausted", match.getTitle());
        assertEquals(Severity.P1, match.getSeverity());
        assertEquals(IncidentStatus.INVESTIGATING, match.getStatus());
        assertEquals("Aslam", match.getAssigneeName());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void shouldReturnAllIncidentsWhenTitleSpecificationIsNullEmptyOrWhitespace(String blankTitle) {

        // Arrange
        persistIncident("Database Failure", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Network Timeout", Severity.P2, IncidentStatus.INVESTIGATING, "Rahul");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentRepository.findAll(
                IncidentSpecification.hasTitle(blankTitle)
        );

        // Assert
        assertEquals(2, results.size());
    }

    // -------------------------------------------------------------------------
    // Group D — Title search & SQL LIKE wildcard escaping
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"database", "DATABASE", "DaTaBaSe", "Connection", "FAILURE"})
    void shouldPerformCaseInsensitivePartialTitleSearch(String searchTerm) {

        // Arrange
        persistIncident("Database Connection Failure", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Payment Gateway Timeout", Severity.P2, IncidentStatus.REPORTED, "Rahul");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentRepository.findAll(
                IncidentSpecification.hasTitle(searchTerm)
        );

        // Assert
        assertEquals(1, results.size());
        assertEquals("Database Connection Failure", results.get(0).getTitle());
    }

    @Test
    void shouldTrimLeadingAndTrailingWhitespaceInTitleSearch() {

        // Arrange
        persistIncident("Database Connection Failure", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Payment Gateway Timeout", Severity.P2, IncidentStatus.REPORTED, "Rahul");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentRepository.findAll(
                IncidentSpecification.hasTitle("   database   ")
        );

        // Assert
        assertEquals(1, results.size());
        assertEquals("Database Connection Failure", results.get(0).getTitle());
    }

    @Test
    void shouldMatchLiteralPercentCharacterWithoutWildcardExpansion() {

        // Arrange
        persistIncident("CPU spike at 100% load", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("CPU spike at 1000 load", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("CPU spike at 100 percent load", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentRepository.findAll(
                IncidentSpecification.hasTitle("100%")
        );

        // Assert
        assertEquals(1, results.size());
        assertEquals("CPU spike at 100% load", results.get(0).getTitle());
    }

    @Test
    void shouldMatchLiteralUnderscoreCharacterWithoutWildcardExpansion() {

        // Arrange
        persistIncident("db_pool_error on primary", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("dbXpoolXerror on primary", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("db-pool-error on primary", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentRepository.findAll(
                IncidentSpecification.hasTitle("db_pool_error")
        );

        // Assert
        assertEquals(1, results.size());
        assertEquals("db_pool_error on primary", results.get(0).getTitle());
    }

    @Test
    void shouldMatchLiteralBackslashCharacterWithoutEscapeMisinterpretation() {

        // Arrange
        persistIncident("Disk failure in C:\\logs\\app", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Disk failure in C:logsapp", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Disk failure in C:/logs/app", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        List<Incident> results = incidentRepository.findAll(
                IncidentSpecification.hasTitle("C:\\logs\\app")
        );

        // Assert
        assertEquals(1, results.size());
        assertEquals("Disk failure in C:\\logs\\app", results.get(0).getTitle());
    }

    // -------------------------------------------------------------------------
    // Group E — Pagination and sorting
    // -------------------------------------------------------------------------

    @Test
    void shouldRetrieveMultiplePagesWithAccurateTotals() {

        // Arrange
        for (int i = 1; i <= 5; i++) {
            persistIncident("Incident " + i, Severity.P2, IncidentStatus.REPORTED, "Aslam");
        }
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> firstPage = incidentRepository.findAll(PageRequest.of(0, 2));
        Page<Incident> secondPage = incidentRepository.findAll(PageRequest.of(1, 2));
        Page<Incident> lastPage = incidentRepository.findAll(PageRequest.of(2, 2));

        // Assert
        assertEquals(2, firstPage.getContent().size());
        assertEquals(5, firstPage.getTotalElements());
        assertEquals(3, firstPage.getTotalPages());
        assertEquals(0, firstPage.getNumber());

        assertEquals(2, secondPage.getContent().size());
        assertEquals(5, secondPage.getTotalElements());
        assertEquals(1, secondPage.getNumber());

        assertEquals(1, lastPage.getContent().size());
        assertEquals(5, lastPage.getTotalElements());
        assertEquals(2, lastPage.getNumber());
    }

    @Test
    void shouldReturnEmptyContentForOutOfRangePage() {

        // Arrange
        persistIncident("Incident A", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Incident B", Severity.P2, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Incident C", Severity.P3, IncidentStatus.REPORTED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> outOfRangePage = incidentRepository.findAll(PageRequest.of(5, 2));

        // Assert
        assertTrue(outOfRangePage.getContent().isEmpty());
        assertEquals(3, outOfRangePage.getTotalElements());
        assertEquals(2, outOfRangePage.getTotalPages());
        assertEquals(5, outOfRangePage.getNumber());
    }

    @Test
    void shouldSortIncidentsByTitleAscending() {

        // Arrange
        persistIncident("Charlie Service Failure", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Alpha Auth Outage", Severity.P2, IncidentStatus.REPORTED, "Rahul");
        persistIncident("Bravo Billing Delay", Severity.P3, IncidentStatus.REPORTED, "Priya");
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> sortedPage = incidentRepository.findAll(
                PageRequest.of(0, 10, Sort.by(Sort.Direction.ASC, "title"))
        );

        // Assert
        List<String> titles = sortedPage.getContent().stream()
                .map(Incident::getTitle)
                .toList();
        assertEquals(
                List.of("Alpha Auth Outage", "Bravo Billing Delay", "Charlie Service Failure"),
                titles
        );
    }

    @Test
    void shouldSortIncidentsByIdDescending() {

        // Arrange
        Long firstId = persistIncident("First", Severity.P1, IncidentStatus.REPORTED, "Aslam").getId();
        Long secondId = persistIncident("Second", Severity.P2, IncidentStatus.REPORTED, "Rahul").getId();
        Long thirdId = persistIncident("Third", Severity.P3, IncidentStatus.REPORTED, "Priya").getId();
        entityManager.flush();
        entityManager.clear();

        // Act
        Page<Incident> sortedPage = incidentRepository.findAll(
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "id"))
        );

        // Assert
        List<Long> ids = sortedPage.getContent().stream()
                .map(Incident::getId)
                .toList();
        assertEquals(List.of(thirdId, secondId, firstId), ids);
    }

    @Test
    void shouldCombineSpecificationFilteringWithPaginationAndSorting() {

        // Arrange
        persistIncident("DB Zeta Failure", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("DB Alpha Failure", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("DB Middle Failure", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        persistIncident("DB Ignored P2", Severity.P2, IncidentStatus.REPORTED, "Aslam");
        persistIncident("Cache Outage", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        Specification<Incident> spec = IncidentSpecification.hasSeverity(Severity.P1)
                .and(IncidentSpecification.hasTitle("db"));

        // Act
        Page<Incident> firstPage = incidentRepository.findAll(
                spec,
                PageRequest.of(0, 2, Sort.by(Sort.Direction.ASC, "title"))
        );
        Page<Incident> secondPage = incidentRepository.findAll(
                spec,
                PageRequest.of(1, 2, Sort.by(Sort.Direction.ASC, "title"))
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
    void shouldReturnEmptyResultsWhenFiltersMatchNoIncidents() {

        // Arrange
        persistIncident("Database Connection Failure", Severity.P1, IncidentStatus.REPORTED, "Aslam");
        entityManager.flush();
        entityManager.clear();

        Specification<Incident> unmatchedSpec = IncidentSpecification.hasTitle("NonExistentKeyword");

        // Act
        List<Incident> listResult = incidentRepository.findAll(unmatchedSpec);
        Page<Incident> pageResult = incidentRepository.findAll(unmatchedSpec, PageRequest.of(0, 10));

        // Assert
        assertTrue(listResult.isEmpty());
        assertTrue(pageResult.getContent().isEmpty());
        assertEquals(0, pageResult.getTotalElements());
        assertEquals(0, pageResult.getTotalPages());
    }

    // -------------------------------------------------------------------------
    // Group F — Persistence validation
    // -------------------------------------------------------------------------

    @Test
    void shouldRejectPersistingIncidentWithBlankTitle() {

        // Arrange
        Incident invalid = createIncident(
                "   ",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam"
        );

        // Act & Assert
        ConstraintViolationException exception = assertThrows(
                ConstraintViolationException.class,
                () -> incidentRepository.saveAndFlush(invalid)
        );

        assertTrue(exception.getConstraintViolations().stream()
                .anyMatch(v -> "title".equals(v.getPropertyPath().toString())
                        && "Incident title cannot be blank".equals(v.getMessage())));
    }

    @Test
    void shouldRejectPersistingIncidentWithNullSeverity() {

        // Arrange
        Incident invalid = createIncident(
                "Valid Incident Title",
                null,
                IncidentStatus.REPORTED,
                "Aslam"
        );

        // Act & Assert
        ConstraintViolationException exception = assertThrows(
                ConstraintViolationException.class,
                () -> incidentRepository.saveAndFlush(invalid)
        );

        assertTrue(exception.getConstraintViolations().stream()
                .anyMatch(v -> "severity".equals(v.getPropertyPath().toString())
                        && "Incident severity is required".equals(v.getMessage())));
    }

    @Test
    void shouldRejectPersistingIncidentWithNullStatus() {

        // Arrange
        Incident invalid = createIncident(
                "Valid Incident Title",
                Severity.P1,
                null,
                "Aslam"
        );

        // Act & Assert
        ConstraintViolationException exception = assertThrows(
                ConstraintViolationException.class,
                () -> incidentRepository.saveAndFlush(invalid)
        );

        assertTrue(exception.getConstraintViolations().stream()
                .anyMatch(v -> "status".equals(v.getPropertyPath().toString())
                        && "Incident status is required".equals(v.getMessage())));
    }

    // -------------------------------------------------------------------------
    // Group G — Optimistic locking (@Version)
    // -------------------------------------------------------------------------

    @Test
    void shouldInitializeVersionAfterPersistence() {

        // Arrange
        Incident incident = createIncident(
                "Optimistic Lock Init Check",
                Severity.P2,
                IncidentStatus.REPORTED,
                "Aslam"
        );

        // Act
        Incident saved = incidentRepository.saveAndFlush(incident);
        Long generatedId = saved.getId();
        entityManager.clear();

        // Assert
        Incident reloaded = incidentRepository.findById(generatedId).orElseThrow();
        assertNotNull(reloaded.getVersion());
        assertEquals(0L, reloaded.getVersion());
    }

    @Test
    void shouldIncrementVersionAfterEntityUpdate() {

        // Arrange
        Incident persisted = incidentRepository.saveAndFlush(createIncident(
                "Optimistic Lock Increment Check",
                Severity.P2,
                IncidentStatus.REPORTED,
                "Aslam"
        ));
        Long id = persisted.getId();
        Long initialVersion = persisted.getVersion();
        assertEquals(0L, initialVersion);
        entityManager.clear();

        // Act
        Incident managed = incidentRepository.findById(id).orElseThrow();
        managed.setTitle("Optimistic Lock Increment Check — Updated");
        managed.transitionTo(IncidentStatus.INVESTIGATING);
        incidentRepository.saveAndFlush(managed);
        entityManager.clear();

        // Assert
        Incident reloaded = incidentRepository.findById(id).orElseThrow();
        assertEquals(1L, reloaded.getVersion());
        assertEquals("Optimistic Lock Increment Check — Updated", reloaded.getTitle());
        assertEquals(IncidentStatus.INVESTIGATING, reloaded.getStatus());
    }

    @Test
    void shouldThrowOptimisticLockingFailureExceptionWhenUpdatingStaleEntity() {

        // Arrange — persist initial incident (version 0) and detach it
        Incident staleCopy = incidentRepository.saveAndFlush(createIncident(
                "Concurrent Incident",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam"
        ));
        Long id = staleCopy.getId();
        assertEquals(0L, staleCopy.getVersion());
        entityManager.clear();

        // Simulate another concurrent transaction updating the same row (version 0 -> 1)
        Incident latestCopy = incidentRepository.findById(id).orElseThrow();
        latestCopy.setTitle("Updated By Another User");
        incidentRepository.saveAndFlush(latestCopy);
        entityManager.clear();

        // Act & Assert — attempting to save the stale detached copy (version 0) must fail
        staleCopy.setTitle("Stale Conflicting Update");
        assertThrows(
                OptimisticLockingFailureException.class,
                () -> incidentRepository.saveAndFlush(staleCopy)
        );
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private Incident createIncident(
            String title,
            Severity severity,
            IncidentStatus status,
            String assigneeName) {

        return new Incident(
                title,
                "Description for " + title,
                severity,
                status,
                assigneeName,
                "Backend Engineer",
                defaultOrganization
        );
    }

    private Incident persistIncident(
            String title,
            Severity severity,
            IncidentStatus status,
            String assigneeName) {

        return entityManager.persist(
                createIncident(title, severity, status, assigneeName)
        );
    }
}
