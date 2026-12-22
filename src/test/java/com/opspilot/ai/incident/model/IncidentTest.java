package com.opspilot.ai.incident.model;

import com.opspilot.ai.common.exception.InvalidIncidentStatusTransitionException;
import com.opspilot.ai.support.TestFixtures;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IncidentTest {

    @Test
    void shouldCreateIncidentSuccessfully() {

        // Arrange
        Incident incident = new Incident(
                "Payment API failure",
                "Customers cannot complete payments",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Rahul",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );

        // Act & Assert
        assertNull(incident.getId());
        assertEquals("Payment API failure", incident.getTitle());
        assertEquals("Customers cannot complete payments",
                incident.getDescription());
        assertEquals(Severity.P1, incident.getSeverity());
        assertEquals(IncidentStatus.REPORTED, incident.getStatus());
        assertEquals("Rahul", incident.getAssigneeName());
        assertEquals("Backend Engineer", incident.getAssigneeRole());
    }



    @Test
    void shouldAllowValidStatusTransition() {

        // Arrange
        Incident incident = new Incident(
                "Payment API failure",
                "Customers cannot complete payments",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Rahul",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );

        // Act
        incident.transitionTo(IncidentStatus.ACKNOWLEDGED);

        // Assert
        assertEquals(
                IncidentStatus.ACKNOWLEDGED,
                incident.getStatus()
        );
    }


    @Test
    void shouldRejectNullStatusTransition() {

        // Arrange
        Incident incident = new Incident(
                "Payment API failure",
                "Customers cannot complete payments",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Rahul",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );

        // Act & Assert
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> incident.transitionTo(null)
        );

        assertEquals("New incident status cannot be null", exception.getMessage());
        assertEquals(IncidentStatus.REPORTED, incident.getStatus());
    }


    @Test
    void shouldRejectIncidentWithBlankTitle() {

        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();

            Incident incident = new Incident(
                    "",
                    "Payment service is down",
                    Severity.P1,
                    IncidentStatus.REPORTED,
                    "Rahul",
                    "Backend Engineer",
                    TestFixtures.defaultOrganization()
            );

            Set<ConstraintViolation<Incident>> violations =
                    validator.validate(incident);

            assertEquals(1, violations.size());
        }
    }


    @Test
    void shouldReportAllInvalidFields() {

        ValidatorFactory factory = Validation.buildDefaultValidatorFactory();

        try {
            Validator validator = factory.getValidator();

            Incident incident = new Incident(
                    "",
                    "",
                    null,
                    null,
                    "",
                    "",
                    TestFixtures.defaultOrganization()
            );

            Set<ConstraintViolation<Incident>> violations =
                    validator.validate(incident);

            assertEquals(6, violations.size());

        } finally {
            factory.close();
        }
    }

    // -------------------------------------------------------------------------
    // Status transition rules
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({
            "REPORTED, ACKNOWLEDGED",
            "REPORTED, INVESTIGATING",
            "ACKNOWLEDGED, INVESTIGATING",
            "INVESTIGATING, IN_PROGRESS",
            "IN_PROGRESS, RESOLVED",
            "RESOLVED, CLOSED"
    })
    void shouldAllowEveryValidStatusTransition(
            IncidentStatus initialStatus,
            IncidentStatus targetStatus) {

        // Arrange
        Incident incident = incidentWithStatus(initialStatus);

        // Act
        incident.transitionTo(targetStatus);

        // Assert
        assertEquals(targetStatus, incident.getStatus());
    }

    @ParameterizedTest
    @MethodSource("allInvalidStatusTransitions")
    void shouldRejectEveryInvalidStatusTransition(
            IncidentStatus initialStatus,
            IncidentStatus targetStatus) {

        // Arrange
        Incident incident = incidentWithStatus(initialStatus);

        // Act & Assert
        InvalidIncidentStatusTransitionException exception = assertThrows(
                InvalidIncidentStatusTransitionException.class,
                () -> incident.transitionTo(targetStatus)
        );

        assertInstanceOf(IllegalStateException.class, exception);
        assertEquals(
                "Invalid incident status transition: " + initialStatus + " -> " + targetStatus,
                exception.getMessage()
        );
        assertEquals(initialStatus, incident.getStatus());
    }

    @ParameterizedTest
    @EnumSource(IncidentStatus.class)
    void shouldRejectSameStatusTransitions(IncidentStatus status) {

        // Arrange
        Incident incident = incidentWithStatus(status);

        // Act & Assert
        assertThrows(
                InvalidIncidentStatusTransitionException.class,
                () -> incident.transitionTo(status)
        );
        assertEquals(status, incident.getStatus());
    }

    @ParameterizedTest
    @EnumSource(IncidentStatus.class)
    void shouldRejectAllTransitionsFromClosedStatus(IncidentStatus targetStatus) {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.CLOSED);

        // Act & Assert
        assertThrows(
                InvalidIncidentStatusTransitionException.class,
                () -> incident.transitionTo(targetStatus)
        );
        assertEquals(IncidentStatus.CLOSED, incident.getStatus());
    }

    // -------------------------------------------------------------------------
    // Reopen rules
    // -------------------------------------------------------------------------

    @Test
    void shouldReopenResolvedIncidentToInvestigating() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.RESOLVED);

        // Act
        incident.reopen();

        // Assert
        assertEquals(IncidentStatus.INVESTIGATING, incident.getStatus());
    }

    @ParameterizedTest
    @EnumSource(
            value = IncidentStatus.class,
            names = "RESOLVED",
            mode = EnumSource.Mode.EXCLUDE
    )
    void shouldRejectReopeningFromEveryNonResolvedStatus(IncidentStatus nonResolvedStatus) {

        // Arrange
        Incident incident = incidentWithStatus(nonResolvedStatus);

        // Act & Assert
        InvalidIncidentStatusTransitionException exception = assertThrows(
                InvalidIncidentStatusTransitionException.class,
                incident::reopen
        );

        assertInstanceOf(IllegalStateException.class, exception);
        assertEquals(
                "Only RESOLVED incidents can be reopened. Current status: " + nonResolvedStatus,
                exception.getMessage()
        );
        assertEquals(nonResolvedStatus, incident.getStatus());
    }

    // -------------------------------------------------------------------------
    // Reassignment rules
    // -------------------------------------------------------------------------

    @Test
    void shouldReassignIncidentToNewOwnerAndTrimWhitespace() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.INVESTIGATING);

        // Act
        incident.reassign("  Priya  ", "  Senior SRE  ");

        // Assert
        assertEquals("Priya", incident.getAssigneeName());
        assertEquals("Senior SRE", incident.getAssigneeRole());
        assertEquals(IncidentStatus.INVESTIGATING, incident.getStatus());
    }

    @Test
    void shouldTreatReassignmentToIdenticalOwnerAsNoOp() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);

        // Act
        incident.reassign("  Rahul  ", "  Backend Engineer  ");

        // Assert
        assertEquals("Rahul", incident.getAssigneeName());
        assertEquals("Backend Engineer", incident.getAssigneeRole());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void shouldRejectBlankOrNullAssigneeNameOnReassign(String invalidName) {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);

        // Act & Assert
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> incident.reassign(invalidName, "Senior SRE")
        );

        assertEquals("Assignee name cannot be blank", exception.getMessage());
        assertEquals("Rahul", incident.getAssigneeName());
        assertEquals("Backend Engineer", incident.getAssigneeRole());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void shouldRejectBlankOrNullAssigneeRoleOnReassign(String invalidRole) {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);

        // Act & Assert
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> incident.reassign("Priya", invalidRole)
        );

        assertEquals("Assignee role cannot be blank", exception.getMessage());
        assertEquals("Rahul", incident.getAssigneeName());
        assertEquals("Backend Engineer", incident.getAssigneeRole());
    }

    @Test
    void shouldRejectReassigningClosedIncident() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.CLOSED);

        // Act & Assert
        InvalidIncidentStatusTransitionException exception = assertThrows(
                InvalidIncidentStatusTransitionException.class,
                () -> incident.reassign("Priya", "Senior SRE")
        );

        assertInstanceOf(IllegalStateException.class, exception);
        assertEquals("Cannot reassign a CLOSED incident", exception.getMessage());
        assertEquals("Rahul", incident.getAssigneeName());
        assertEquals("Backend Engineer", incident.getAssigneeRole());
    }

    // -------------------------------------------------------------------------
    // Archival rules
    // -------------------------------------------------------------------------

    @Test
    void shouldHaveNullArchivedAtForNewlyCreatedIncident() {

        // Arrange & Act
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);

        // Assert
        assertNull(incident.getArchivedAt());
    }

    @Test
    void shouldSetArchivedAtWhenArchiveIsCalled() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);

        // Act
        incident.archive();

        // Assert
        assertNotNull(incident.getArchivedAt());
    }

    @Test
    void shouldPreserveOriginalArchivedAtWhenArchiveIsCalledTwice() {

        // Arrange
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);
        incident.archive();
        LocalDateTime firstArchivedAt = incident.getArchivedAt();
        assertNotNull(firstArchivedAt);

        // Act
        incident.archive();

        // Assert
        assertSame(firstArchivedAt, incident.getArchivedAt());
    }

    // -------------------------------------------------------------------------
    // Lifecycle milestone timestamps & resolution metadata
    // -------------------------------------------------------------------------

    @Test
    void shouldInitializeMilestoneTimestampsAndResolutionMetadataAsNull() {
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);

        assertNull(incident.getAcknowledgedAt());
        assertNull(incident.getResolvedAt());
        assertNull(incident.getClosedAt());
        assertNull(incident.getRootCauseSummary());
        assertNull(incident.getResolutionSummary());
    }

    @Test
    void shouldSetAcknowledgedAtOnceAndPreserveWhenTransitioningToInvestigating() {
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);

        incident.transitionTo(IncidentStatus.ACKNOWLEDGED);
        LocalDateTime firstAcknowledgedAt = incident.getAcknowledgedAt();
        assertNotNull(firstAcknowledgedAt);
        assertNull(incident.getResolvedAt());
        assertNull(incident.getClosedAt());

        incident.transitionTo(IncidentStatus.INVESTIGATING);
        assertSame(firstAcknowledgedAt, incident.getAcknowledgedAt());
    }

    @Test
    void shouldSetAcknowledgedAtWhenTransitioningDirectlyFromReportedToInvestigating() {
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);

        incident.transitionTo(IncidentStatus.INVESTIGATING);

        assertNotNull(incident.getAcknowledgedAt());
        assertNull(incident.getResolvedAt());
        assertNull(incident.getClosedAt());
    }

    @Test
    void shouldSetResolvedAtClearOnReopenAndSetClosedAtOnClose() {
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);
        incident.transitionTo(IncidentStatus.ACKNOWLEDGED);
        LocalDateTime acknowledgedAt = incident.getAcknowledgedAt();
        incident.transitionTo(IncidentStatus.INVESTIGATING);
        incident.transitionTo(IncidentStatus.IN_PROGRESS);

        incident.transitionTo(IncidentStatus.RESOLVED);
        assertNotNull(incident.getResolvedAt());
        assertNull(incident.getClosedAt());

        incident.reopen();
        assertNull(incident.getResolvedAt());
        assertSame(acknowledgedAt, incident.getAcknowledgedAt());

        incident.transitionTo(IncidentStatus.IN_PROGRESS);
        incident.transitionTo(IncidentStatus.RESOLVED);
        assertNotNull(incident.getResolvedAt());

        incident.transitionTo(IncidentStatus.CLOSED);
        assertNotNull(incident.getClosedAt());
    }

    @Test
    void shouldPreserveAcknowledgedAtAndUpdateResolvedAtAcrossRepeatedReopenAndResolveCycles() {
        Incident incident = incidentWithStatus(IncidentStatus.REPORTED);
        incident.transitionTo(IncidentStatus.ACKNOWLEDGED);
        LocalDateTime firstAcknowledgedAt = incident.getAcknowledgedAt();
        assertNotNull(firstAcknowledgedAt);

        // Cycle 1: resolve
        incident.transitionTo(IncidentStatus.INVESTIGATING);
        incident.transitionTo(IncidentStatus.IN_PROGRESS);
        incident.transitionTo(IncidentStatus.RESOLVED);
        LocalDateTime firstResolvedAt = incident.getResolvedAt();
        assertNotNull(firstResolvedAt);
        assertSame(firstAcknowledgedAt, incident.getAcknowledgedAt());

        // Cycle 1 -> Reopen 1
        incident.reopen();
        assertNull(incident.getResolvedAt());
        assertSame(firstAcknowledgedAt, incident.getAcknowledgedAt());

        // Cycle 2: resolve again
        incident.transitionTo(IncidentStatus.IN_PROGRESS);
        incident.transitionTo(IncidentStatus.RESOLVED);
        LocalDateTime secondResolvedAt = incident.getResolvedAt();
        assertNotNull(secondResolvedAt);
        assertSame(firstAcknowledgedAt, incident.getAcknowledgedAt());
        org.junit.jupiter.api.Assertions.assertFalse(secondResolvedAt.isBefore(firstResolvedAt));

        // Cycle 2 -> Reopen 2
        incident.reopen();
        assertNull(incident.getResolvedAt());
        assertSame(firstAcknowledgedAt, incident.getAcknowledgedAt());

        // Cycle 3: final resolve and close
        incident.transitionTo(IncidentStatus.IN_PROGRESS);
        incident.transitionTo(IncidentStatus.RESOLVED);
        LocalDateTime thirdResolvedAt = incident.getResolvedAt();
        assertNotNull(thirdResolvedAt);
        org.junit.jupiter.api.Assertions.assertFalse(thirdResolvedAt.isBefore(secondResolvedAt));

        incident.transitionTo(IncidentStatus.CLOSED);
        assertNotNull(incident.getClosedAt());
        assertSame(firstAcknowledgedAt, incident.getAcknowledgedAt());
    }

    @Test
    void shouldUpdateResolutionMetadataWithTrimmingAndPartialUpdates() {
        Incident incident = incidentWithStatus(IncidentStatus.INVESTIGATING);

        incident.updateResolution("  Connection pool leak in checkout worker  ", null);
        assertEquals("Connection pool leak in checkout worker", incident.getRootCauseSummary());
        assertNull(incident.getResolutionSummary());

        incident.updateResolution(null, "  Rolled back v2.14.0 and increased pool cap  ");
        assertEquals("Connection pool leak in checkout worker", incident.getRootCauseSummary());
        assertEquals("Rolled back v2.14.0 and increased pool cap", incident.getResolutionSummary());
    }

    @Test
    void shouldRejectUpdateResolutionWhenBothSummariesAreBlankOrNull() {
        Incident incident = incidentWithStatus(IncidentStatus.RESOLVED);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> incident.updateResolution("   ", null)
        );

        assertEquals(
                "At least one of rootCauseSummary or resolutionSummary must be provided",
                exception.getMessage()
        );
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private Incident incidentWithStatus(IncidentStatus status) {
        return new Incident(
                "Payment API failure",
                "Customers cannot complete payments",
                Severity.P1,
                status,
                "Rahul",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
    }

    private static Stream<Arguments> allInvalidStatusTransitions() {
        Map<IncidentStatus, Set<IncidentStatus>> validTransitions = Map.of(
                IncidentStatus.REPORTED, Set.of(IncidentStatus.ACKNOWLEDGED, IncidentStatus.INVESTIGATING),
                IncidentStatus.ACKNOWLEDGED, Set.of(IncidentStatus.INVESTIGATING),
                IncidentStatus.INVESTIGATING, Set.of(IncidentStatus.IN_PROGRESS),
                IncidentStatus.IN_PROGRESS, Set.of(IncidentStatus.RESOLVED),
                IncidentStatus.RESOLVED, Set.of(IncidentStatus.CLOSED),
                IncidentStatus.CLOSED, Set.of()
        );

        return Stream.of(IncidentStatus.values())
                .flatMap(from -> Stream.of(IncidentStatus.values())
                        .filter(to -> !validTransitions.get(from).contains(to))
                        .map(to -> Arguments.of(from, to)));
    }
}