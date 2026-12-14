package com.opspilot.ai.incident.controller;

import com.opspilot.ai.common.dto.PageResponse;
import com.opspilot.ai.incident.dto.CreateIncidentRequest;
import com.opspilot.ai.incident.dto.IncidentResponse;
import com.opspilot.ai.incident.dto.UpdateIncidentRequest;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.model.Severity;
import com.opspilot.ai.incident.service.IncidentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/incidents")
public class IncidentController {

    private final IncidentService incidentService;

    public IncidentController(IncidentService incidentService) {
        this.incidentService = incidentService;
    }

    @GetMapping
    public PageResponse<IncidentResponse> getIncidents(
            @RequestParam(required = false) Severity severity,
            @RequestParam(required = false) IncidentStatus status,
            @RequestParam(required = false) String assigneeName,
            @RequestParam(required = false) String title,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "desc") String direction) {

        return PageResponse.from(
                incidentService.filterIncidents(
                        severity,
                        status,
                        assigneeName,
                        page,
                        size,
                        sortBy,
                        direction,
                        title
                ),
                IncidentResponse::new
        );
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IncidentResponse createIncident(
            @Valid @RequestBody CreateIncidentRequest request) {

        Incident incident = incidentService.createIncident(request);

        return new IncidentResponse(incident);
    }

    @GetMapping("/{id}")
    public IncidentResponse getIncidentById(@PathVariable Long id) {

        Incident incident = incidentService.getIncidentById(id);

        return new IncidentResponse(incident);
    }

    @PutMapping("/{id}")
    public IncidentResponse updateIncident(
            @PathVariable Long id,
            @Valid @RequestBody UpdateIncidentRequest request) {

        Incident updatedIncident =
                incidentService.updateIncident(id, request);

        return new IncidentResponse(updatedIncident);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteIncident(@PathVariable Long id) {

        incidentService.deleteIncident(id);
    }

    @GetMapping("/archived")
    public PageResponse<IncidentResponse> getArchivedIncidents(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        return PageResponse.from(
                incidentService.getArchivedIncidents(page, size),
                IncidentResponse::new
        );
    }

    /**
     * @deprecated Use {@code GET /api/incidents?page=0&size=20} instead.
     * Retained temporarily for backward compatibility during API consolidation.
     */
    @Deprecated
    @GetMapping("/paginated")
    public PageResponse<IncidentResponse> getIncidentsPaginated(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {

        return PageResponse.from(
                incidentService.getIncidentsPaginated(page, size),
                IncidentResponse::new
        );
    }

    /**
     * @deprecated Use {@code GET /api/incidents} with optional filter query parameters instead.
     * Retained temporarily for backward compatibility during API consolidation.
     */
    @Deprecated
    @GetMapping("/filter")
    public List<IncidentResponse> filterIncidents(
            @RequestParam(required = false) Severity severity,
            @RequestParam(required = false) IncidentStatus status,
            @RequestParam(required = false) String assigneeName) {

        return incidentService.filterIncidents(severity, status, assigneeName)
                .stream()
                .map(IncidentResponse::new)
                .toList();
    }

    /**
     * @deprecated Use {@code GET /api/incidents} with optional filter, pagination, and sorting parameters instead.
     * Retained temporarily for backward compatibility during API consolidation.
     */
    @Deprecated
    @GetMapping("/filter/paginated")
    public PageResponse<IncidentResponse> filterIncidentsPaginated(
            @RequestParam(required = false) Severity severity,
            @RequestParam(required = false) IncidentStatus status,
            @RequestParam(required = false) String assigneeName,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "desc") String direction,
            @RequestParam(required = false) String title) {

        return PageResponse.from(
                incidentService.filterIncidents(
                        severity,
                        status,
                        assigneeName,
                        page,
                        size,
                        sortBy,
                        direction,
                        title
                ),
                IncidentResponse::new
        );
    }

    /**
     * @deprecated Use {@code GET /api/incidents/archived?page=0&size=20} instead.
     * Retained temporarily for backward compatibility during API consolidation.
     */
    @Deprecated
    @GetMapping("/archived/paginated")
    public PageResponse<IncidentResponse> getArchivedIncidentsPaginated(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {

        return PageResponse.from(
                incidentService.getArchivedIncidents(page, size),
                IncidentResponse::new
        );
    }
}