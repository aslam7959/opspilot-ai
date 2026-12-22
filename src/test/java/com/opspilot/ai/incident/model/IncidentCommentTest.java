package com.opspilot.ai.incident.model;

import com.opspilot.ai.organization.model.Organization;
import com.opspilot.ai.support.TestFixtures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IncidentCommentTest {

    @Test
    void shouldCreateIncidentCommentWithTrimmedFieldsAndDerivedOrganizationId() {
        Organization organization = TestFixtures.organizationWithId(7L, "Acme Ops");
        Incident incident = TestFixtures.incident(
                "Checkout Latency",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                organization
        );

        IncidentComment comment = new IncidentComment(
                incident,
                CommentType.INVESTIGATION,
                "  Inspecting database lock contention  ",
                "  Aslam  ",
                ActorType.HUMAN
        );

        assertSame(incident, comment.getIncident());
        assertEquals(7L, comment.getOrganizationId());
        assertEquals(CommentType.INVESTIGATION, comment.getCommentType());
        assertEquals("Inspecting database lock contention", comment.getBody());
        assertEquals("Aslam", comment.getAuthorName());
        assertEquals(ActorType.HUMAN, comment.getAuthorType());
    }

    @Test
    void shouldRejectNullIncidentCommentTypeOrAuthorType() {
        Incident incident = TestFixtures.incident(
                "Checkout Latency",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                TestFixtures.defaultOrganization()
        );

        assertThrows(NullPointerException.class, () ->
                new IncidentComment(null, CommentType.INVESTIGATION, "Body", "Aslam", ActorType.HUMAN));
        assertThrows(NullPointerException.class, () ->
                new IncidentComment(incident, null, "Body", "Aslam", ActorType.HUMAN));
        assertThrows(NullPointerException.class, () ->
                new IncidentComment(incident, CommentType.INVESTIGATION, "Body", "Aslam", null));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void shouldRejectBlankBodyOrAuthorName(String blankValue) {
        Incident incident = TestFixtures.incident(
                "Checkout Latency",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                TestFixtures.defaultOrganization()
        );

        assertThrows(IllegalArgumentException.class, () ->
                new IncidentComment(incident, CommentType.INVESTIGATION, blankValue, "Aslam", ActorType.HUMAN));
        assertThrows(IllegalArgumentException.class, () ->
                new IncidentComment(incident, CommentType.INVESTIGATION, "Valid body", blankValue, ActorType.HUMAN));
    }

    @Test
    void shouldRejectIncidentWhoseOrganizationHasNoPersistedId() {
        Organization transientOrg = new Organization("Transient Org");
        Incident incident = TestFixtures.incident(
                "Checkout Latency",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                transientOrg
        );

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> new IncidentComment(
                        incident,
                        CommentType.INVESTIGATION,
                        "Body",
                        "Aslam",
                        ActorType.HUMAN
                )
        );

        assertEquals(
                "Incident organization must have a valid persisted ID before creating a comment",
                exception.getMessage()
        );
    }

    @Test
    void shouldUpdateBodyAndOptionallyCommentType() {
        Incident incident = TestFixtures.incident(
                "Checkout Latency",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                TestFixtures.defaultOrganization()
        );
        IncidentComment comment = new IncidentComment(
                incident,
                CommentType.INVESTIGATION,
                "Initial note",
                "Aslam",
                ActorType.HUMAN
        );

        comment.updateContent("  Updated investigation note  ", null);
        assertEquals("Updated investigation note", comment.getBody());
        assertEquals(CommentType.INVESTIGATION, comment.getCommentType());

        comment.updateContent("  Confirmed root cause  ", CommentType.RESOLUTION);
        assertEquals("Confirmed root cause", comment.getBody());
        assertEquals(CommentType.RESOLUTION, comment.getCommentType());

        assertThrows(IllegalArgumentException.class, () -> comment.updateContent("   ", CommentType.RESOLUTION));
    }
}

