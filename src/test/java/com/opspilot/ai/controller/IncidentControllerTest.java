package com.opspilot.ai.controller;

import com.opspilot.ai.common.exception.InvalidIncidentStatusTransitionException;
import com.opspilot.ai.incident.controller.IncidentController;
import com.opspilot.ai.incident.model.Incident;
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
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(IncidentController.class)
@Import(IncidentService.class)
class IncidentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IncidentRepository incidentRepository;

    @MockitoBean
    private IncidentHistoryRepository incidentHistoryRepository;

    @MockitoBean
    private OrganizationRepository organizationRepository;

    @BeforeEach
    void setUpTenantContext() {
        Organization defaultOrganization = TestFixtures.defaultOrganization();
        TenantContext.setCurrentOrganizationId(defaultOrganization.getId());
        when(organizationRepository.findById(defaultOrganization.getId()))
                .thenReturn(java.util.Optional.of(defaultOrganization));
    }

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    void shouldCreateIncidentSuccessfully() throws Exception {

        when(incidentRepository.save(any(Incident.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        mockMvc.perform(post("/api/incidents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Database Connection Failure",
                                    "description": "Database connections are exhausted",
                                    "severity": "P1",
                                    "assigneeName": "Aslam",
                                    "assigneeRole": "Backend Engineer"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title")
                        .value("Database Connection Failure"))
                .andExpect(jsonPath("$.severity").value("P1"))
                .andExpect(jsonPath("$.status").value("REPORTED"));
    }


    @Test
    void shouldReturnBadRequestWhenTitleIsEmpty() throws Exception {

        mockMvc.perform(post("/api/incidents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "title": "",
                                "description": "Database connections are exhausted",
                                "severity": "P1",
                                "assigneeName": "Aslam",
                                "assigneeRole": "Backend Engineer"
                            }
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.title")
                        .value("Incident title is required"));
    }


    @Test
    void shouldReturnAllIncidentsSuccessfully() throws Exception {

        Incident incident = new Incident(
                "Payment API Failure",
                "Customers cannot complete payments",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Rahul",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );

        Pageable defaultPageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "id"));
        Page<Incident> page = new PageImpl<>(List.of(incident), defaultPageable, 1);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                eq(defaultPageable)))
                .thenReturn(page);

        mockMvc.perform(get("/api/incidents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].title")
                        .value("Payment API Failure"))
                .andExpect(jsonPath("$.items[0].severity")
                        .value("P1"))
                .andExpect(jsonPath("$.items[0].status")
                        .value("REPORTED"))
                .andExpect(jsonPath("$.items[0].archivedAt").value(nullValue()))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(false))
                .andExpect(jsonPath("$.content").doesNotExist())
                .andExpect(jsonPath("$.pageable").doesNotExist());
    }


    @Test
    void shouldReturnIncidentByIdSuccessfully() throws Exception {

        Incident incident = new Incident(
                "Database Connection Failure",
                "Database connections are exhausted",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );

        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(java.util.Optional.of(incident));

        mockMvc.perform(get("/api/incidents/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title")
                        .value("Database Connection Failure"))
                .andExpect(jsonPath("$.severity").value("P1"))
                .andExpect(jsonPath("$.status").value("REPORTED"));
    }


    @Test
    void shouldReturn404WhenIncidentDoesNotExist() throws Exception {

        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(java.util.Optional.empty());

        mockMvc.perform(get("/api/incidents/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message")
                        .value("Incident not found with ID: 999"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());
    }


    @Test
    void shouldUpdateIncidentSuccessfully() throws Exception {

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

        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(java.util.Optional.of(incident));

        mockMvc.perform(put("/api/incidents/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                    {
                        "expectedVersion": 0,
                        "title": "Database Connection Failure",
                        "description": "Connection pool exhaustion affects payments",
                        "severity": "P1",
                        "assigneeName": "Rahul",
                        "assigneeRole": "Senior Backend Engineer",
                        "reason": "Escalated to senior backend engineer",
                        "actorName": "Aslam",
                        "actorType": "HUMAN"
                    }
                    """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.title")
                        .value("Database Connection Failure"))
                .andExpect(jsonPath("$.description")
                        .value("Connection pool exhaustion affects payments"))
                .andExpect(jsonPath("$.assigneeName").value("Rahul"))
                .andExpect(jsonPath("$.assigneeRole")
                        .value("Senior Backend Engineer"))
                .andExpect(jsonPath("$.status").value("REPORTED"));
    }


    @Test
    void shouldReturn404WhenUpdatingNonExistingIncident() throws Exception {

        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(java.util.Optional.empty());

        mockMvc.perform(put("/api/incidents/999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                    {
                        "expectedVersion": 0,
                        "title": "Updated Incident",
                        "description": "Updated description",
                        "severity": "P1",
                        "assigneeName": "Rahul",
                        "assigneeRole": "Backend Engineer",
                        "actorName": "Aslam",
                        "actorType": "HUMAN"
                    }
                    """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message")
                        .value("Incident not found with ID: 999"));
    }


    @Test
    void shouldDeleteIncidentSuccessfully() throws Exception {

        Incident incident = sampleIncident(
                "Database Connection Failure",
                "Database connections are exhausted",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam"
        );

        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(java.util.Optional.of(incident));

        mockMvc.perform(delete("/api/incidents/1"))
                .andExpect(status().isNoContent());

        assertNotNull(incident.getArchivedAt());
        verify(incidentHistoryRepository).save(any(IncidentHistory.class));
        verify(incidentRepository, never()).deleteById(any());
    }


    @Test
    void shouldReturn404WhenDeletingNonExistingIncident() throws Exception {

        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(java.util.Optional.empty());

        mockMvc.perform(delete("/api/incidents/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message")
                        .value("Incident not found with ID: 999"));

        verifyNoInteractions(incidentHistoryRepository);
    }

    @Test
    void shouldReturnPaginatedIncidentsSuccessfully() throws Exception {

        Incident incident = new Incident(
                "Payment Gateway Failure",
                "Payment gateway unavailable",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam",
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );

        Pageable pageable = PageRequest.of(0, 10, Sort.by(Sort.Order.desc("id")));

        Page<Incident> incidentPage =
                new PageImpl<>(List.of(incident), pageable, 1);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                eq(pageable)))
                .thenReturn(incidentPage);

        mockMvc.perform(get("/api/incidents/paginated")
                        .param("page", "0")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].title")
                        .value("Payment Gateway Failure"))
                .andExpect(jsonPath("$.items[0].archivedAt").value(nullValue()))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(false))
                .andExpect(jsonPath("$.content").doesNotExist());
    }

    // -------------------------------------------------------------------------
    // A. Dynamic filtering (GET /api/incidents/filter)
    // -------------------------------------------------------------------------

    @Test
    void shouldFilterIncidentsWhenNoFiltersAreProvided() throws Exception {

        // Arrange
        Incident incident = sampleIncident(
                "Database Connection Failure",
                "Database connections are exhausted",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam"
        );
        when(incidentRepository.findAll(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(List.of(incident));

        // Act & Assert
        mockMvc.perform(get("/api/incidents/filter"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("Database Connection Failure"))
                .andExpect(jsonPath("$[0].description").value("Database connections are exhausted"))
                .andExpect(jsonPath("$[0].severity").value("P1"))
                .andExpect(jsonPath("$[0].status").value("REPORTED"))
                .andExpect(jsonPath("$[0].assigneeName").value("Aslam"))
                .andExpect(jsonPath("$[0].assigneeRole").value("Backend Engineer"));

        verify(incidentRepository).findAll(ArgumentMatchers.<Specification<Incident>>any());
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {
                    "P1, NULL, NULL",
                    "NULL, INVESTIGATING, NULL",
                    "NULL, NULL, Aslam",
                    "P1, REPORTED, NULL",
                    "P1, REPORTED, Aslam"
            }
    )
    void shouldFilterIncidentsBySingleAndCombinedFilters(
            String severity,
            String status,
            String assigneeName) throws Exception {

        // Arrange
        Incident incident = sampleIncident(
                "Database Connection Failure",
                "Database connections are exhausted",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam"
        );
        when(incidentRepository.findAll(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(List.of(incident));

        MockHttpServletRequestBuilder request = get("/api/incidents/filter");
        if (severity != null) {
            request.param("severity", severity);
        }
        if (status != null) {
            request.param("status", status);
        }
        if (assigneeName != null) {
            request.param("assigneeName", assigneeName);
        }

        // Act & Assert
        mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("Database Connection Failure"))
                .andExpect(jsonPath("$[0].description").value("Database connections are exhausted"))
                .andExpect(jsonPath("$[0].severity").value("P1"))
                .andExpect(jsonPath("$[0].status").value("REPORTED"))
                .andExpect(jsonPath("$[0].assigneeName").value("Aslam"))
                .andExpect(jsonPath("$[0].assigneeRole").value("Backend Engineer"));

        verify(incidentRepository).findAll(ArgumentMatchers.<Specification<Incident>>any());
    }

    // -------------------------------------------------------------------------
    // B. Paginated filtering and title search (GET /api/incidents/filter/paginated)
    // -------------------------------------------------------------------------

    @Test
    void shouldSearchIncidentsByTitleWithDefaultPagination() throws Exception {

        // Arrange
        Incident incident = sampleIncident(
                "Database Connection Failure",
                "Database connections are exhausted",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam"
        );
        Pageable defaultPageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "id"));
        Page<Incident> page = new PageImpl<>(List.of(incident), defaultPageable, 1);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenReturn(page);

        // Act & Assert
        mockMvc.perform(get("/api/incidents/filter/paginated")
                        .param("title", "Database"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Database Connection Failure"))
                .andExpect(jsonPath("$.items[0].description").value("Database connections are exhausted"))
                .andExpect(jsonPath("$.items[0].severity").value("P1"))
                .andExpect(jsonPath("$.items[0].status").value("REPORTED"))
                .andExpect(jsonPath("$.items[0].assigneeName").value("Aslam"))
                .andExpect(jsonPath("$.items[0].assigneeRole").value("Backend Engineer"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(false));

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(incidentRepository).findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                pageableCaptor.capture()
        );
        Pageable captured = pageableCaptor.getValue();
        assertEquals(0, captured.getPageNumber());
        assertEquals(10, captured.getPageSize());
        Sort.Order idOrder = captured.getSort().getOrderFor("id");
        assertNotNull(idOrder);
        assertEquals(Sort.Direction.DESC, idOrder.getDirection());
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {
                    "Conn, NULL, NULL, NULL",
                    "Database, P1, NULL, NULL",
                    "Database, NULL, INVESTIGATING, NULL",
                    "Database, NULL, NULL, Aslam",
                    "Database, P1, REPORTED, Aslam"
            }
    )
    void shouldFilterPaginatedIncidentsByPartialTitleAndCombinedFilters(
            String title,
            String severity,
            String status,
            String assigneeName) throws Exception {

        // Arrange
        Incident incident = sampleIncident(
                "Database Connection Failure",
                "Database connections are exhausted",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam"
        );
        Pageable pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "id"));
        Page<Incident> page = new PageImpl<>(List.of(incident), pageable, 1);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenReturn(page);

        MockHttpServletRequestBuilder request = get("/api/incidents/filter/paginated")
                .param("title", title);
        if (severity != null) {
            request.param("severity", severity);
        }
        if (status != null) {
            request.param("status", status);
        }
        if (assigneeName != null) {
            request.param("assigneeName", assigneeName);
        }

        // Act & Assert
        mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Database Connection Failure"))
                .andExpect(jsonPath("$.items[0].severity").value("P1"))
                .andExpect(jsonPath("$.items[0].status").value("REPORTED"))
                .andExpect(jsonPath("$.items[0].assigneeName").value("Aslam"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));

        verify(incidentRepository).findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)
        );
    }

    @Test
    void shouldApplyCustomPageSizeAndAscendingSortingOnPaginatedFilter() throws Exception {

        // Arrange
        Incident incident = sampleIncident(
                "Auth Token Timeout",
                "Token service timing out",
                Severity.P2,
                IncidentStatus.INVESTIGATING,
                "Rahul"
        );
        Pageable expectedPageable = PageRequest.of(1, 5, Sort.by(Sort.Direction.ASC, "title"));
        Page<Incident> page = new PageImpl<>(List.of(incident), expectedPageable, 6);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenReturn(page);

        // Act & Assert
        mockMvc.perform(get("/api/incidents/filter/paginated")
                        .param("title", "Auth")
                        .param("page", "1")
                        .param("size", "5")
                        .param("sortBy", "title")
                        .param("direction", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Auth Token Timeout"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.totalElements").value(6))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(true));

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(incidentRepository).findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                pageableCaptor.capture()
        );
        Pageable captured = pageableCaptor.getValue();
        assertEquals(1, captured.getPageNumber());
        assertEquals(5, captured.getPageSize());
        Sort.Order titleOrder = captured.getSort().getOrderFor("title");
        assertNotNull(titleOrder);
        assertEquals(Sort.Direction.ASC, titleOrder.getDirection());
    }

    @Test
    void shouldApplyDescendingSortingOnPaginatedFilter() throws Exception {

        // Arrange
        Pageable expectedPageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Incident> emptyPage = new PageImpl<>(List.of(), expectedPageable, 0);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenReturn(emptyPage);

        // Act & Assert
        mockMvc.perform(get("/api/incidents/filter/paginated")
                        .param("sortBy", "createdAt")
                        .param("direction", "desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(incidentRepository).findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                pageableCaptor.capture()
        );
        Sort.Order createdAtOrder = pageableCaptor.getValue().getSort().getOrderFor("createdAt");
        assertNotNull(createdAtOrder);
        assertEquals(Sort.Direction.DESC, createdAtOrder.getDirection());
    }

    @Test
    void shouldReturnEmptyPageWhenNoIncidentMatchesTitle() throws Exception {

        // Arrange
        Pageable pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "id"));
        Page<Incident> emptyPage = new PageImpl<>(List.of(), pageable, 0);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenReturn(emptyPage);

        // Act & Assert
        mockMvc.perform(get("/api/incidents/filter/paginated")
                        .param("title", "NonExistentKeyword"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void shouldHandleEmptyAndWhitespaceTitleOnPaginatedFilter(String blankTitle) throws Exception {

        // Arrange
        Incident incident = sampleIncident(
                "Payment Gateway Failure",
                "Payment gateway unavailable",
                Severity.P1,
                IncidentStatus.REPORTED,
                "Aslam"
        );
        Pageable pageable = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "id"));
        Page<Incident> page = new PageImpl<>(List.of(incident), pageable, 1);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenReturn(page);

        // Act & Assert
        mockMvc.perform(get("/api/incidents/filter/paginated")
                        .param("title", blankTitle))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Payment Gateway Failure"))
                .andExpect(jsonPath("$.totalElements").value(1));

        verify(incidentRepository).findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)
        );
    }

    // -------------------------------------------------------------------------
    // C. Pagination and sorting validation
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({
            "page, -1, Page number cannot be negative",
            "size, 0, Page size must be between 1 and 100",
            "size, 101, Page size must be between 1 and 100",
            "sortBy, unsupportedField, Invalid sort field: unsupportedField",
            "direction, sideways, Invalid sort direction: sideways"
    })
    void shouldReturn400ForInvalidPaginationOrSortingArguments(
            String paramName,
            String paramValue,
            String expectedMessage) throws Exception {

        // Act & Assert
        mockMvc.perform(get("/api/incidents/filter/paginated")
                        .param(paramName, paramValue))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(expectedMessage))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verifyNoInteractions(incidentRepository);
    }

    @ParameterizedTest
    @CsvSource({
            "page, abc",
            "size, xyz"
    })
    void shouldReturn400WhenPageOrSizeParameterTypeIsInvalid(
            String paramName,
            String invalidValue) throws Exception {

        // Act & Assert
        mockMvc.perform(get("/api/incidents/filter/paginated")
                        .param(paramName, invalidValue))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid value or format for parameter: " + paramName))
                .andExpect(jsonPath("$.fieldErrors." + paramName)
                        .value("Please provide a valid value"));

        verifyNoInteractions(incidentRepository);
    }

    // -------------------------------------------------------------------------
    // D. Invalid enum parameters
    // -------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({
            "severity, INVALID",
            "status, UNKNOWN"
    })
    void shouldReturn400WhenEnumQueryParameterIsInvalid(
            String paramName,
            String invalidValue) throws Exception {

        // Act & Assert
        mockMvc.perform(get("/api/incidents/filter/paginated")
                        .param(paramName, invalidValue))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid value or format for parameter: " + paramName))
                .andExpect(jsonPath("$.fieldErrors." + paramName)
                        .value("Please provide a valid value"));

        verifyNoInteractions(incidentRepository);
    }

    // -------------------------------------------------------------------------
    // E. Request body validation (POST and PUT)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn400WhenCreateIncidentHasInvalidRequiredFields() throws Exception {

        // Act & Assert
        mockMvc.perform(post("/api/incidents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Valid Title",
                                    "description": "   ",
                                    "severity": null,
                                    "assigneeName": "",
                                    "assigneeRole": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.description")
                        .value("Incident description is required"))
                .andExpect(jsonPath("$.fieldErrors.severity")
                        .value("Incident severity is required"))
                .andExpect(jsonPath("$.fieldErrors.assigneeName")
                        .value("Assignee name is required"))
                .andExpect(jsonPath("$.fieldErrors.assigneeRole")
                        .value("Assignee role is required"));

        verifyNoInteractions(incidentRepository);
    }

    @Test
    void shouldReturn400WhenUpdateIncidentHasInvalidRequiredFields() throws Exception {

        // Act & Assert
        mockMvc.perform(put("/api/incidents/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "",
                                    "description": "",
                                    "severity": null,
                                    "assigneeName": "   ",
                                    "assigneeRole": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.title")
                        .value("Incident title is required"))
                .andExpect(jsonPath("$.fieldErrors.description")
                        .value("Incident description is required"))
                .andExpect(jsonPath("$.fieldErrors.severity")
                        .value("Incident severity is required"))
                .andExpect(jsonPath("$.fieldErrors.assigneeName")
                        .value("Assignee name is required"))
                .andExpect(jsonPath("$.fieldErrors.assigneeRole")
                        .value("Assignee role is required"));

        verifyNoInteractions(incidentRepository);
    }

    // -------------------------------------------------------------------------
    // F. Unexpected exception handling (safe HTTP 500)
    // -------------------------------------------------------------------------

    @Test
    void shouldReturnSafe500ResponseWithoutLeakingInternalDetails() throws Exception {

        // Arrange
        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenThrow(new RuntimeException("Internal database host db-prod-01 unreachable"));

        // Act & Assert
        mockMvc.perform(get("/api/incidents/filter/paginated")
                        .param("title", "Database"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Internal Server Error"))
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(content().string(not(containsString("db-prod-01"))))
                .andExpect(content().string(not(containsString("Internal database host"))))
                .andExpect(content().string(not(containsString("RuntimeException"))))
                .andExpect(content().string(not(containsString("at com.opspilot"))));
    }

    @Test
    void shouldReturnSafe400WhenRequestBodyHasMalformedJson() throws Exception {

        // Act & Assert
        mockMvc.perform(post("/api/incidents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"title\": \"Broken JSON\" "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid request payload. Please verify the JSON syntax and field values."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(content().string(not(containsString("Jackson"))))
                .andExpect(content().string(not(containsString("JsonParseException"))))
                .andExpect(content().string(not(containsString("com.fasterxml"))));

        verifyNoInteractions(incidentRepository);
    }

    @Test
    void shouldReturnSafe400WhenRequestBodyHasInvalidEnumValue() throws Exception {

        // Act & Assert
        mockMvc.perform(post("/api/incidents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Database Connection Failure",
                                    "description": "Database connections are exhausted",
                                    "severity": "INVALID_SEVERITY",
                                    "assigneeName": "Aslam",
                                    "assigneeRole": "Backend Engineer"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid request payload. Please verify the JSON syntax and field values."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(content().string(not(containsString("InvalidFormatException"))))
                .andExpect(content().string(not(containsString("com.opspilot"))));

        verifyNoInteractions(incidentRepository);
    }

    @Test
    void shouldReturn409ConflictWhenInvalidIncidentStatusTransitionOccurs() throws Exception {

        // Arrange
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenThrow(new InvalidIncidentStatusTransitionException(
                        IncidentStatus.CLOSED,
                        IncidentStatus.INVESTIGATING
                ));

        // Act & Assert
        mockMvc.perform(get("/api/incidents/1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid incident status transition: CLOSED -> INVESTIGATING"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());
    }

    // -------------------------------------------------------------------------
    // G. Archived incidents (GET /api/incidents/archived & /archived/paginated)
    // -------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnArchivedIncidentsOnlyWithSerializedResponseFields() throws Exception {

        // Arrange
        Incident archivedIncident = sampleIncident(
                "Legacy Queue Saturation",
                "Message backlog cleared and archived",
                Severity.P2,
                IncidentStatus.CLOSED,
                "Aslam"
        );
        ReflectionTestUtils.setField(archivedIncident, "id", 42L);
        ReflectionTestUtils.setField(archivedIncident, "version", 2L);
        ReflectionTestUtils.setField(archivedIncident, "createdAt", LocalDateTime.of(2026, 4, 1, 9, 15, 30));
        ReflectionTestUtils.setField(archivedIncident, "updatedAt", LocalDateTime.of(2026, 4, 2, 14, 20, 45));
        ReflectionTestUtils.setField(archivedIncident, "archivedAt", LocalDateTime.of(2026, 4, 3, 16, 45, 10));

        Sort archivedSort = Sort.by(Sort.Order.desc("archivedAt"), Sort.Order.desc("id"));
        Pageable defaultArchivedPageable = PageRequest.of(0, 20, archivedSort);
        Page<Incident> archivedPage = new PageImpl<>(List.of(archivedIncident), defaultArchivedPageable, 1);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                eq(defaultArchivedPageable)))
                .thenReturn(archivedPage);

        // Act & Assert
        mockMvc.perform(get("/api/incidents/archived"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(42))
                .andExpect(jsonPath("$.items[0].version").value(2))
                .andExpect(jsonPath("$.items[0].title").value("Legacy Queue Saturation"))
                .andExpect(jsonPath("$.items[0].description").value("Message backlog cleared and archived"))
                .andExpect(jsonPath("$.items[0].severity").value("P2"))
                .andExpect(jsonPath("$.items[0].status").value("CLOSED"))
                .andExpect(jsonPath("$.items[0].assigneeName").value("Aslam"))
                .andExpect(jsonPath("$.items[0].assigneeRole").value("Backend Engineer"))
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-04-01T09:15:30"))
                .andExpect(jsonPath("$.items[0].updatedAt").value("2026-04-02T14:20:45"))
                .andExpect(jsonPath("$.items[0].archivedAt").value("2026-04-03T16:45:10"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(false))
                .andExpect(jsonPath("$.content").doesNotExist());

        // Verify the Specification enforces archivedAt IS NOT NULL (excluding active incidents)
        ArgumentCaptor<Specification<Incident>> specCaptor = ArgumentCaptor.forClass(Specification.class);
        verify(incidentRepository).findAll(specCaptor.capture(), eq(defaultArchivedPageable));

        Root<Incident> root = mock(Root.class);
        CriteriaQuery<?> query = mock(CriteriaQuery.class);
        CriteriaBuilder criteriaBuilder = mock(CriteriaBuilder.class);
        Path<Object> archivedAtPath = mock(Path.class);
        when(root.get("archivedAt")).thenReturn(archivedAtPath);

        specCaptor.getValue().toPredicate(root, query, criteriaBuilder);
        verify(criteriaBuilder).isNotNull(archivedAtPath);
        verify(criteriaBuilder, never()).isNull(archivedAtPath);
    }

    @Test
    void shouldReturnEmptyListWhenNoArchivedIncidentsExist() throws Exception {

        // Arrange
        Pageable defaultArchivedPageable = PageRequest.of(
                0,
                20,
                Sort.by(Sort.Order.desc("archivedAt"), Sort.Order.desc("id"))
        );
        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                eq(defaultArchivedPageable)))
                .thenReturn(Page.empty(defaultArchivedPageable));

        // Act & Assert
        mockMvc.perform(get("/api/incidents/archived"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(false));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnArchivedIncidentsPaginatedWithDefaultPageAndSize() throws Exception {

        // Arrange
        Incident archivedIncident = sampleIncident(
                "Archived Disk Alert",
                "Storage expanded and incident archived",
                Severity.P3,
                IncidentStatus.CLOSED,
                "Priya"
        );
        ReflectionTestUtils.setField(archivedIncident, "id", 50L);
        ReflectionTestUtils.setField(archivedIncident, "version", 1L);
        ReflectionTestUtils.setField(archivedIncident, "createdAt", LocalDateTime.of(2026, 4, 5, 8, 0, 10));
        ReflectionTestUtils.setField(archivedIncident, "updatedAt", LocalDateTime.of(2026, 4, 5, 10, 30, 20));
        ReflectionTestUtils.setField(archivedIncident, "archivedAt", LocalDateTime.of(2026, 4, 5, 12, 15, 30));

        Sort archivedSort = Sort.by(Sort.Order.desc("archivedAt"), Sort.Order.desc("id"));
        Pageable defaultPageable = PageRequest.of(0, 10, archivedSort);
        Page<Incident> archivedPage = new PageImpl<>(List.of(archivedIncident), defaultPageable, 1);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                eq(defaultPageable)))
                .thenReturn(archivedPage);

        // Act & Assert — default page=0 and size=10 when query params are omitted
        mockMvc.perform(get("/api/incidents/archived/paginated"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(50))
                .andExpect(jsonPath("$.items[0].version").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Archived Disk Alert"))
                .andExpect(jsonPath("$.items[0].severity").value("P3"))
                .andExpect(jsonPath("$.items[0].status").value("CLOSED"))
                .andExpect(jsonPath("$.items[0].assigneeName").value("Priya"))
                .andExpect(jsonPath("$.items[0].createdAt").value("2026-04-05T08:00:10"))
                .andExpect(jsonPath("$.items[0].updatedAt").value("2026-04-05T10:30:20"))
                .andExpect(jsonPath("$.items[0].archivedAt").value("2026-04-05T12:15:30"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(false));

        ArgumentCaptor<Specification<Incident>> specCaptor = ArgumentCaptor.forClass(Specification.class);
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(incidentRepository).findAll(specCaptor.capture(), pageableCaptor.capture());

        assertEquals(0, pageableCaptor.getValue().getPageNumber());
        assertEquals(10, pageableCaptor.getValue().getPageSize());
        assertEquals(archivedSort, pageableCaptor.getValue().getSort());

        Root<Incident> root = mock(Root.class);
        CriteriaQuery<?> query = mock(CriteriaQuery.class);
        CriteriaBuilder criteriaBuilder = mock(CriteriaBuilder.class);
        Path<Object> archivedAtPath = mock(Path.class);
        when(root.get("archivedAt")).thenReturn(archivedAtPath);

        specCaptor.getValue().toPredicate(root, query, criteriaBuilder);
        verify(criteriaBuilder).isNotNull(archivedAtPath);
        verify(criteriaBuilder, never()).isNull(archivedAtPath);
    }

    @Test
    void shouldReturnArchivedIncidentsPaginatedWithCustomPageAndSize() throws Exception {

        // Arrange — middle page (page=1, size=2) out of 5 archived incidents
        Incident archived1 = sampleIncident(
                "Archived Outage A",
                "Historical outage A",
                Severity.P1,
                IncidentStatus.CLOSED,
                "Aslam"
        );
        archived1.archive();

        Incident archived2 = sampleIncident(
                "Archived Outage B",
                "Historical outage B",
                Severity.P2,
                IncidentStatus.CLOSED,
                "Priya"
        );
        archived2.archive();

        Pageable customPageable = PageRequest.of(
                1,
                2,
                Sort.by(Sort.Order.desc("archivedAt"), Sort.Order.desc("id"))
        );
        Page<Incident> archivedPage = new PageImpl<>(List.of(archived1, archived2), customPageable, 5);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                eq(customPageable)))
                .thenReturn(archivedPage);

        // Act & Assert
        mockMvc.perform(get("/api/incidents/archived/paginated")
                        .param("page", "1")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].title").value("Archived Outage A"))
                .andExpect(jsonPath("$.items[1].title").value("Archived Outage B"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.hasPrevious").value(true));
    }

    @Test
    void shouldReturnLastPageMetadataForArchivedIncidentsPaginated() throws Exception {

        // Arrange — final page (page=2, size=2) out of 5 archived incidents
        Incident archivedLast = sampleIncident(
                "Archived Outage E",
                "Historical outage E",
                Severity.P3,
                IncidentStatus.CLOSED,
                "Rahul"
        );
        archivedLast.archive();

        Pageable lastPageable = PageRequest.of(
                2,
                2,
                Sort.by(Sort.Order.desc("archivedAt"), Sort.Order.desc("id"))
        );
        Page<Incident> archivedPage = new PageImpl<>(List.of(archivedLast), lastPageable, 5);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                eq(lastPageable)))
                .thenReturn(archivedPage);

        // Act & Assert
        mockMvc.perform(get("/api/incidents/archived/paginated")
                        .param("page", "2")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Archived Outage E"))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(true));
    }

    @Test
    void shouldReturnEmptyPageWhenNoArchivedIncidentsExistForPaginatedEndpoint() throws Exception {

        // Arrange
        Pageable defaultPageable = PageRequest.of(
                0,
                10,
                Sort.by(Sort.Order.desc("archivedAt"), Sort.Order.desc("id"))
        );
        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                eq(defaultPageable)))
                .thenReturn(Page.empty(defaultPageable));

        // Act & Assert
        mockMvc.perform(get("/api/incidents/archived/paginated"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(false));
    }

    @Test
    void shouldReturn400WhenArchivedPaginatedPageIsNegative() throws Exception {

        // Act & Assert
        mockMvc.perform(get("/api/incidents/archived/paginated")
                        .param("page", "-1")
                        .param("size", "10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Page number cannot be negative"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verifyNoInteractions(incidentRepository);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -5, 101})
    void shouldReturn400WhenArchivedPaginatedSizeIsInvalid(int invalidSize) throws Exception {

        // Act & Assert
        mockMvc.perform(get("/api/incidents/archived/paginated")
                        .param("page", "0")
                        .param("size", String.valueOf(invalidSize)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Page size must be between 1 and 100"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verifyNoInteractions(incidentRepository);
    }

    @ParameterizedTest
    @CsvSource({
            "abc, 10, page",
            "0, xyz, size"
    })
    void shouldReturn400WhenArchivedPaginatedParamsAreNonNumeric(
            String page,
            String size,
            String expectedInvalidParam) throws Exception {

        // Act & Assert
        mockMvc.perform(get("/api/incidents/archived/paginated")
                        .param("page", page)
                        .param("size", size))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid value or format for parameter: " + expectedInvalidParam))
                .andExpect(jsonPath("$.fieldErrors." + expectedInvalidParam)
                        .value("Please provide a valid value"));

        verifyNoInteractions(incidentRepository);
    }

    // -------------------------------------------------------------------------
    // H. Optimistic locking version serialization & HTTP 409 conflict mapping
    // -------------------------------------------------------------------------

    @Test
    void shouldIncludeVersionInIncidentResponseJson() throws Exception {

        // Arrange
        Incident incident = sampleIncident(
                "Database Pool Saturation",
                "Connections maxed out",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                "Aslam"
        );
        ReflectionTestUtils.setField(incident, "id", 7L);
        ReflectionTestUtils.setField(incident, "version", 3L);

        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(java.util.Optional.of(incident));

        // Act & Assert
        mockMvc.perform(get("/api/incidents/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.version").value(3))
                .andExpect(jsonPath("$.archivedAt").value(nullValue()))
                .andExpect(jsonPath("$.title").value("Database Pool Saturation"));
    }

    @Test
    void shouldReturn409ConflictWithSafeMessageWhenOptimisticLockingFailureOccurs() throws Exception {

        // Arrange
        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenThrow(new ObjectOptimisticLockingFailureException(Incident.class, 1L));

        // Act & Assert
        mockMvc.perform(put("/api/incidents/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": 0,
                                    "title": "Updated Database Outage",
                                    "description": "Updated description",
                                    "severity": "P1",
                                    "assigneeName": "Aslam",
                                    "assigneeRole": "Backend Engineer",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message")
                        .value("This resource was modified by another user. Please refresh and try again."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(content().string(not(containsString("ObjectOptimisticLockingFailureException"))))
                .andExpect(content().string(not(containsString("com.opspilot"))));
    }

    @Test
    void shouldReturn400WhenUpdateIncidentIsMissingExpectedVersion() throws Exception {

        // Act & Assert
        mockMvc.perform(put("/api/incidents/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Updated Database Outage",
                                    "description": "Updated description",
                                    "severity": "P1",
                                    "assigneeName": "Aslam",
                                    "assigneeRole": "Backend Engineer",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.expectedVersion")
                        .value("Incident version is required"));

        verifyNoInteractions(incidentRepository);
    }

    @Test
    void shouldReturn400WhenUpdateIncidentHasNegativeExpectedVersion() throws Exception {

        // Act & Assert
        mockMvc.perform(put("/api/incidents/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": -1,
                                    "title": "Updated Database Outage",
                                    "description": "Updated description",
                                    "severity": "P1",
                                    "assigneeName": "Aslam",
                                    "assigneeRole": "Backend Engineer",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.expectedVersion")
                        .value("Incident version cannot be negative"));

        verifyNoInteractions(incidentRepository);
    }

    @Test
    void shouldReturn409ConflictAndNotModifyFieldsWhenUpdateHasStaleExpectedVersion() throws Exception {

        // Arrange — real IncidentService checks expectedVersion (1) against incident version (2)
        Incident incident = sampleIncident(
                "Original Database Outage",
                "Original description",
                Severity.P2,
                IncidentStatus.INVESTIGATING,
                "Aslam"
        );
        ReflectionTestUtils.setField(incident, "id", 1L);
        ReflectionTestUtils.setField(incident, "version", 2L);

        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(java.util.Optional.of(incident));

        // Act & Assert
        mockMvc.perform(put("/api/incidents/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": 1,
                                    "title": "Stale Overwrite Attempt",
                                    "description": "Stale description",
                                    "severity": "P1",
                                    "assigneeName": "Rahul",
                                    "assigneeRole": "Staff SRE",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message")
                        .value("This resource was modified by another user. Please refresh and try again."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        assertEquals("Original Database Outage", incident.getTitle());
        assertEquals("Original description", incident.getDescription());
        assertEquals(Severity.P2, incident.getSeverity());
        assertEquals("Aslam", incident.getAssigneeName());
        assertEquals("Backend Engineer", incident.getAssigneeRole());
    }

    @Test
    void shouldReturn409ConflictWhenUpdatingClosedIncidentWithReassignment() throws Exception {

        // Arrange
        Incident closedIncident = sampleIncident(
                "Closed Database Outage",
                "Resolved and closed",
                Severity.P2,
                IncidentStatus.CLOSED,
                "Aslam"
        );
        ReflectionTestUtils.setField(closedIncident, "id", 1L);
        ReflectionTestUtils.setField(closedIncident, "version", 1L);

        when(incidentRepository.findOne(ArgumentMatchers.<Specification<Incident>>any()))
                .thenReturn(java.util.Optional.of(closedIncident));

        // Act & Assert
        mockMvc.perform(put("/api/incidents/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": 1,
                                    "title": "Closed Database Outage",
                                    "description": "Attempted reassignment",
                                    "severity": "P2",
                                    "assigneeName": "Priya",
                                    "assigneeRole": "Senior SRE",
                                    "reason": "Should be rejected for CLOSED incident",
                                    "actorName": "Aslam",
                                    "actorType": "HUMAN"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").value("Cannot reassign a CLOSED incident"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verify(incidentHistoryRepository, never()).save(any(IncidentHistory.class));
    }

    @Test
    void shouldReturn400WhenUpdateIncidentIsMissingActorFields() throws Exception {

        // Act & Assert
        mockMvc.perform(put("/api/incidents/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "expectedVersion": 0,
                                    "title": "Updated Database Outage",
                                    "description": "Updated description",
                                    "severity": "P1",
                                    "assigneeName": "Aslam",
                                    "assigneeRole": "Backend Engineer"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.actorName").value("Actor name is required"))
                .andExpect(jsonPath("$.fieldErrors.actorType").value("Actor type is required"));

        verifyNoInteractions(incidentRepository);
    }

    // -------------------------------------------------------------------------
    // I. Stage A API Hardening — DTO size limits, pagination safety & 4xx/409 handlers
    // -------------------------------------------------------------------------

    @Test
    void shouldReturn400WhenCreateIncidentFieldsExceedMaxLengths() throws Exception {

        // Arrange
        String payload = """
                {
                    "title": "%s",
                    "description": "%s",
                    "severity": "P1",
                    "assigneeName": "%s",
                    "assigneeRole": "%s"
                }
                """.formatted("T".repeat(256), "D".repeat(10001), "N".repeat(101), "R".repeat(101));

        // Act & Assert
        mockMvc.perform(post("/api/incidents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.title").value("Incident title cannot exceed 255 characters"))
                .andExpect(jsonPath("$.fieldErrors.description").value("Incident description cannot exceed 10000 characters"))
                .andExpect(jsonPath("$.fieldErrors.assigneeName").value("Assignee name cannot exceed 100 characters"))
                .andExpect(jsonPath("$.fieldErrors.assigneeRole").value("Assignee role cannot exceed 100 characters"));

        verifyNoInteractions(incidentRepository);
    }

    @Test
    void shouldReturn400WhenUpdateIncidentFieldsExceedMaxLengths() throws Exception {

        // Arrange
        String payload = """
                {
                    "expectedVersion": 0,
                    "title": "%s",
                    "description": "%s",
                    "severity": "P1",
                    "assigneeName": "%s",
                    "assigneeRole": "%s",
                    "reason": "%s",
                    "actorName": "%s",
                    "actorType": "HUMAN"
                }
                """.formatted(
                "T".repeat(256),
                "D".repeat(10001),
                "N".repeat(101),
                "R".repeat(101),
                "X".repeat(501),
                "A".repeat(101)
        );

        // Act & Assert
        mockMvc.perform(put("/api/incidents/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.title").value("Incident title cannot exceed 255 characters"))
                .andExpect(jsonPath("$.fieldErrors.description").value("Incident description cannot exceed 10000 characters"))
                .andExpect(jsonPath("$.fieldErrors.assigneeName").value("Assignee name cannot exceed 100 characters"))
                .andExpect(jsonPath("$.fieldErrors.assigneeRole").value("Assignee role cannot exceed 100 characters"))
                .andExpect(jsonPath("$.fieldErrors.reason").value("Reason cannot exceed 500 characters"))
                .andExpect(jsonPath("$.fieldErrors.actorName").value("Actor name cannot exceed 100 characters"));

        verifyNoInteractions(incidentRepository);
    }

    @Test
    void shouldReturn400WhenActivePaginatedPageIsNegative() throws Exception {

        mockMvc.perform(get("/api/incidents/paginated")
                        .param("page", "-1")
                        .param("size", "10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Page number cannot be negative"));

        verifyNoInteractions(incidentRepository);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -5, 101})
    void shouldReturn400WhenActivePaginatedSizeIsInvalid(int invalidSize) throws Exception {

        mockMvc.perform(get("/api/incidents/paginated")
                        .param("page", "0")
                        .param("size", String.valueOf(invalidSize)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Page size must be between 1 and 100"));

        verifyNoInteractions(incidentRepository);
    }

    @Test
    void shouldReturn409WithoutLeakingSqlWhenDataIntegrityViolationOccurs() throws Exception {

        // Arrange
        when(incidentRepository.save(any(Incident.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "ERROR: value too long for type character varying(100) on table incidents"
                ));

        // Act & Assert
        mockMvc.perform(post("/api/incidents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Database Connection Failure",
                                    "description": "Database connections are exhausted",
                                    "severity": "P1",
                                    "assigneeName": "Aslam",
                                    "assigneeRole": "Backend Engineer"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message")
                        .value("Request could not be completed due to a data integrity conflict."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(content().string(not(containsString("character varying"))))
                .andExpect(content().string(not(containsString("table incidents"))));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturn400WhenConstraintViolationExceptionOccurs() throws Exception {

        // Arrange
        ConstraintViolation<Incident> violation = mock(ConstraintViolation.class);
        jakarta.validation.Path propertyPath = new jakarta.validation.Path() {
            @Override
            public java.util.Iterator<Node> iterator() {
                return java.util.Collections.emptyIterator();
            }

            @Override
            public String toString() {
                return "title";
            }
        };
        when(violation.getPropertyPath()).thenReturn(propertyPath);
        when(violation.getMessage()).thenReturn("Incident title cannot be blank");
        ConstraintViolationException constraintViolationException =
                new ConstraintViolationException(java.util.Set.of(violation));

        when(incidentRepository.save(any(Incident.class)))
                .thenThrow(constraintViolationException);

        // Act & Assert
        mockMvc.perform(post("/api/incidents")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "title": "Database Connection Failure",
                                    "description": "Database connections are exhausted",
                                    "severity": "P1",
                                    "assigneeName": "Aslam",
                                    "assigneeRole": "Backend Engineer"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.title").value("Incident title cannot be blank"));
    }

    @Test
    void shouldReturn404WhenEndpointDoesNotExist() throws Exception {

        mockMvc.perform(get("/api/incidents/unknown/nonexistent/route"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Requested endpoint was not found"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());
    }

    @Test
    void shouldReturn405WhenHttpMethodIsNotSupported() throws Exception {

        mockMvc.perform(delete("/api/incidents"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.error").value("Method Not Allowed"))
                .andExpect(jsonPath("$.message")
                        .value("HTTP method 'DELETE' is not supported for this endpoint"))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());
    }

    @Test
    void shouldReturn415WhenMediaTypeIsNotSupported() throws Exception {

        mockMvc.perform(post("/api/incidents")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("plain text body"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.error").value("Unsupported Media Type"))
                .andExpect(jsonPath("$.message")
                        .value("Unsupported media type. Please use application/json."))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());
    }

    // -------------------------------------------------------------------------
    // J. Stage C — Unified GET /api/incidents & /api/incidents/archived contract
    // -------------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnUnifiedPaginatedIncidentsWithCombinedFiltersAndDeterministicTieBreaker() throws Exception {

        // Arrange — middle page (page=1, size=5, total=12) with all combined filters
        Incident incident = sampleIncident(
                "Database Connection Pool Exhaustion",
                "Primary database connections saturated",
                Severity.P1,
                IncidentStatus.INVESTIGATING,
                "Aslam"
        );
        ReflectionTestUtils.setField(incident, "id", 12L);
        ReflectionTestUtils.setField(incident, "version", 2L);

        Sort expectedSort = Sort.by(
                new Sort.Order(Sort.Direction.ASC, "createdAt"),
                new Sort.Order(Sort.Direction.ASC, "id")
        );
        Pageable expectedPageable = PageRequest.of(1, 5, expectedSort);
        Page<Incident> page = new PageImpl<>(List.of(incident), expectedPageable, 12);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenReturn(page);

        // Act & Assert
        mockMvc.perform(get("/api/incidents")
                        .param("severity", "P1")
                        .param("status", "INVESTIGATING")
                        .param("assigneeName", "Aslam")
                        .param("title", "Database")
                        .param("page", "1")
                        .param("size", "5")
                        .param("sortBy", "createdAt")
                        .param("direction", "asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(12))
                .andExpect(jsonPath("$.items[0].version").value(2))
                .andExpect(jsonPath("$.items[0].title").value("Database Connection Pool Exhaustion"))
                .andExpect(jsonPath("$.items[0].severity").value("P1"))
                .andExpect(jsonPath("$.items[0].status").value("INVESTIGATING"))
                .andExpect(jsonPath("$.items[0].assigneeName").value("Aslam"))
                .andExpect(jsonPath("$.items[0].archivedAt").value(nullValue()))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.totalElements").value(12))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.hasPrevious").value(true))
                .andExpect(jsonPath("$.content").doesNotExist())
                .andExpect(jsonPath("$.pageable").doesNotExist())
                .andExpect(jsonPath("$.number").doesNotExist())
                .andExpect(jsonPath("$.sort").doesNotExist());

        ArgumentCaptor<Specification<Incident>> specCaptor = ArgumentCaptor.forClass(Specification.class);
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(incidentRepository).findAll(specCaptor.capture(), pageableCaptor.capture());

        Pageable captured = pageableCaptor.getValue();
        assertEquals(1, captured.getPageNumber());
        assertEquals(5, captured.getPageSize());
        assertEquals(expectedSort, captured.getSort());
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
    void shouldAcceptEveryAllowedSortFieldWithDeterministicIdTieBreakerOnUnifiedEndpoint(String sortBy) throws Exception {

        // Arrange
        Sort expectedSort = "id".equals(sortBy)
                ? Sort.by(Sort.Direction.DESC, "id")
                : Sort.by(
                        new Sort.Order(Sort.Direction.DESC, sortBy),
                        new Sort.Order(Sort.Direction.DESC, "id")
                );
        Pageable expectedPageable = PageRequest.of(0, 20, expectedSort);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenReturn(Page.empty(expectedPageable));

        // Act & Assert
        mockMvc.perform(get("/api/incidents")
                        .param("sortBy", sortBy)
                        .param("direction", "desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20));

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(incidentRepository).findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                pageableCaptor.capture()
        );
        assertEquals(expectedSort, pageableCaptor.getValue().getSort());
    }

    @ParameterizedTest
    @CsvSource({
            "page, -1, Page number cannot be negative",
            "size, 0, Page size must be between 1 and 100",
            "size, 101, Page size must be between 1 and 100",
            "sortBy, unsupportedField, Invalid sort field: unsupportedField",
            "direction, sideways, Invalid sort direction: sideways"
    })
    void shouldReturn400ForInvalidPaginationOrSortingOnUnifiedIncidentsEndpoint(
            String paramName,
            String paramValue,
            String expectedMessage) throws Exception {

        mockMvc.perform(get("/api/incidents")
                        .param(paramName, paramValue))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(expectedMessage))
                .andExpect(jsonPath("$.fieldErrors").isMap())
                .andExpect(jsonPath("$.fieldErrors").isEmpty());

        verifyNoInteractions(incidentRepository);
    }

    @ParameterizedTest
    @CsvSource({
            "severity, INVALID",
            "status, UNKNOWN",
            "page, abc",
            "size, xyz"
    })
    void shouldReturn400ForInvalidEnumOrNonNumericParamsOnUnifiedIncidentsEndpoint(
            String paramName,
            String invalidValue) throws Exception {

        mockMvc.perform(get("/api/incidents")
                        .param(paramName, invalidValue))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message")
                        .value("Invalid value or format for parameter: " + paramName))
                .andExpect(jsonPath("$.fieldErrors." + paramName)
                        .value("Please provide a valid value"));

        verifyNoInteractions(incidentRepository);
    }

    @Test
    void shouldReturnEmptyPageResponseWhenUnifiedIncidentsQueryMatchesNothing() throws Exception {

        Pageable defaultPageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "id"));
        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                any(Pageable.class)))
                .thenReturn(Page.empty(defaultPageable));

        mockMvc.perform(get("/api/incidents")
                        .param("title", "NoSuchIncident"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(true))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.hasPrevious").value(false));
    }

    @Test
    void shouldReturnArchivedIncidentsWithCustomPageAndSizeOnUnifiedArchivedEndpoint() throws Exception {

        Incident archived = sampleIncident(
                "Archived Memory Spike",
                "Heap leak resolved and incident archived",
                Severity.P2,
                IncidentStatus.CLOSED,
                "Priya"
        );
        ReflectionTestUtils.setField(archived, "id", 77L);
        ReflectionTestUtils.setField(archived, "version", 3L);
        ReflectionTestUtils.setField(archived, "archivedAt", LocalDateTime.of(2026, 4, 8, 18, 0, 0));

        Pageable pageable = PageRequest.of(
                1,
                2,
                Sort.by(Sort.Order.desc("archivedAt"), Sort.Order.desc("id"))
        );
        Page<Incident> middlePage = new PageImpl<>(List.of(archived), pageable, 5);

        when(incidentRepository.findAll(
                ArgumentMatchers.<Specification<Incident>>any(),
                eq(pageable)))
                .thenReturn(middlePage);

        mockMvc.perform(get("/api/incidents/archived")
                        .param("page", "1")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(77))
                .andExpect(jsonPath("$.items[0].archivedAt").value("2026-04-08T18:00:00"))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.first").value(false))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.hasPrevious").value(true));
    }

    @ParameterizedTest
    @CsvSource({
            "-1, 20, Page number cannot be negative",
            "0, 0, Page size must be between 1 and 100",
            "0, 101, Page size must be between 1 and 100"
    })
    void shouldReturn400ForInvalidPaginationOnUnifiedArchivedEndpoint(
            String page,
            String size,
            String expectedMessage) throws Exception {

        mockMvc.perform(get("/api/incidents/archived")
                        .param("page", page)
                        .param("size", size))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").value(expectedMessage));

        verifyNoInteractions(incidentRepository);
    }

    private Incident sampleIncident(
            String title,
            String description,
            Severity severity,
            IncidentStatus status,
            String assigneeName) {

        return new Incident(
                title,
                description,
                severity,
                status,
                assigneeName,
                "Backend Engineer",
                TestFixtures.defaultOrganization()
        );
    }

}
