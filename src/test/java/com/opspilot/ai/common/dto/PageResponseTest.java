package com.opspilot.ai.common.dto;

import com.opspilot.ai.incident.dto.IncidentResponse;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;
import com.opspilot.ai.support.TestFixtures;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageResponseTest {

    @Test
    void shouldMapNonEmptyFirstPageWithNextPageCorrectly() {

        // Arrange — page 0 of 3 (size 2, total 5)
        Page<String> springPage = new PageImpl<>(
                List.of("alpha", "beta"),
                PageRequest.of(0, 2),
                5
        );

        // Act
        PageResponse<String> response = PageResponse.from(springPage);

        // Assert
        assertEquals(List.of("alpha", "beta"), response.getItems());
        assertEquals(0, response.getPage());
        assertEquals(2, response.getSize());
        assertEquals(5, response.getTotalElements());
        assertEquals(3, response.getTotalPages());
        assertTrue(response.isFirst());
        assertFalse(response.isLast());
        assertTrue(response.isHasNext());
        assertFalse(response.isHasPrevious());
    }

    @Test
    void shouldMapMiddlePageWithBothNextAndPreviousFlagsTrue() {

        // Arrange — page 1 of 3 (size 2, total 5)
        Page<String> springPage = new PageImpl<>(
                List.of("gamma", "delta"),
                PageRequest.of(1, 2),
                5
        );

        // Act
        PageResponse<String> response = PageResponse.from(springPage);

        // Assert
        assertEquals(List.of("gamma", "delta"), response.getItems());
        assertEquals(1, response.getPage());
        assertEquals(2, response.getSize());
        assertEquals(5, response.getTotalElements());
        assertEquals(3, response.getTotalPages());
        assertFalse(response.isFirst());
        assertFalse(response.isLast());
        assertTrue(response.isHasNext());
        assertTrue(response.isHasPrevious());
    }

    @Test
    void shouldMapLastPageWithPreviousFlagTrueAndNextFlagFalse() {

        // Arrange — page 2 of 3 (size 2, total 5)
        Page<String> springPage = new PageImpl<>(
                List.of("epsilon"),
                PageRequest.of(2, 2),
                5
        );

        // Act
        PageResponse<String> response = PageResponse.from(springPage);

        // Assert
        assertEquals(List.of("epsilon"), response.getItems());
        assertEquals(2, response.getPage());
        assertEquals(2, response.getSize());
        assertEquals(5, response.getTotalElements());
        assertEquals(3, response.getTotalPages());
        assertFalse(response.isFirst());
        assertTrue(response.isLast());
        assertFalse(response.isHasNext());
        assertTrue(response.isHasPrevious());
    }

    @Test
    void shouldMapEmptyPageSafely() {

        // Arrange
        Page<Incident> emptyPage = Page.empty(PageRequest.of(0, 20));

        // Act
        PageResponse<IncidentResponse> response = PageResponse.from(emptyPage, IncidentResponse::new);

        // Assert
        assertTrue(response.getItems().isEmpty());
        assertEquals(0, response.getPage());
        assertEquals(20, response.getSize());
        assertEquals(0, response.getTotalElements());
        assertEquals(0, response.getTotalPages());
        assertTrue(response.isFirst());
        assertTrue(response.isLast());
        assertFalse(response.isHasNext());
        assertFalse(response.isHasPrevious());
    }

    @Test
    void shouldMapEntitiesToDtosUsingMapperFunction() {

        // Arrange
        Incident incident = new Incident(
                "Database Connection Failure",
                "Primary database connections exhausted",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
        ReflectionTestUtils.setField(incident, "id", 10L);
        ReflectionTestUtils.setField(incident, "version", 2L);

        Page<Incident> entityPage = new PageImpl<>(
                List.of(incident),
                PageRequest.of(0, 20),
                1
        );

        // Act
        PageResponse<IncidentResponse> response = PageResponse.from(entityPage, IncidentResponse::new);

        // Assert
        assertEquals(1, response.getItems().size());
        IncidentResponse dto = response.getItems().get(0);
        assertEquals(10L, dto.getId());
        assertEquals(2L, dto.getVersion());
        assertEquals("Database Connection Failure", dto.getTitle());
        assertEquals(Severity.P1, dto.getSeverity());
        assertEquals(IncidentStatus.INVESTIGATING, dto.getStatus());
        assertEquals("Aslam", dto.getAssigneeName());
        assertEquals(1, response.getTotalElements());
        assertEquals(1, response.getTotalPages());
        assertTrue(response.isFirst());
        assertTrue(response.isLast());
        assertFalse(response.isHasNext());
        assertFalse(response.isHasPrevious());
    }

    @Test
    void shouldEncapsulateItemsAsImmutableList() {

        // Arrange
        List<String> mutableSource = new ArrayList<>(List.of("a", "b"));
        PageResponse<String> response = new PageResponse<>(
                mutableSource, 0, 10, 2, 1, true, true, false, false
        );

        // Mutating caller's list must not mutate PageResponse
        mutableSource.add("c");

        // Assert
        assertEquals(List.of("a", "b"), response.getItems());
        assertThrows(UnsupportedOperationException.class, () -> response.getItems().add("d"));
    }

    @Test
    void shouldHandleNullItemsInConstructorAsEmptyList() {

        PageResponse<String> response = new PageResponse<>(
                null, 0, 20, 0, 0, true, true, false, false
        );

        assertTrue(response.getItems().isEmpty());
    }

    @Test
    void shouldRejectNullPageOrMapper() {

        Page<String> page = Page.empty(PageRequest.of(0, 10));

        assertThrows(NullPointerException.class, () -> PageResponse.from(null));
        assertThrows(NullPointerException.class, () -> PageResponse.from(null, s -> s));
        assertThrows(NullPointerException.class, () -> PageResponse.from(page, null));
    }
}
