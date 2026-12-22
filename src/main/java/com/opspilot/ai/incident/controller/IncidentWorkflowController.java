package com.opspilot.ai.incident.controller;

import com.opspilot.ai.common.dto.PageResponse;
import com.opspilot.ai.incident.dto.ChangeIncidentStatusRequest;
import com.opspilot.ai.incident.dto.IncidentHistoryResponse;
import com.opspilot.ai.incident.dto.IncidentResponse;
import com.opspilot.ai.incident.dto.ReassignIncidentRequest;
import com.opspilot.ai.incident.dto.ReopenIncidentRequest;
import com.opspilot.ai.incident.dto.UpdateIncidentResolutionRequest;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentHistory;
import com.opspilot.ai.incident.service.IncidentWorkflowService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/incidents")
public class IncidentWorkflowController {

    private final IncidentWorkflowService workflowService;

    public IncidentWorkflowController(IncidentWorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    @PatchMapping("/{id}/status")
    public IncidentResponse transitionStatus(
            @PathVariable("id") Long incidentId,
            @Valid @RequestBody ChangeIncidentStatusRequest request
    ) {
        Incident incident = workflowService.transitionStatus(
                incidentId,
                request.getExpectedVersion(),
                request.getNewStatus(),
                request.getReason(),
                request.getActorName(),
                request.getActorType()
        );

        return new IncidentResponse(incident);
    }

    @PostMapping("/{id}/reopen")
    public IncidentResponse reopenIncident(
            @PathVariable("id") Long incidentId,
            @Valid @RequestBody ReopenIncidentRequest request
    ) {
        Incident incident = workflowService.reopenIncident(
                incidentId,
                request.getExpectedVersion(),
                request.getReason(),
                request.getActorName(),
                request.getActorType()
        );

        return new IncidentResponse(incident);
    }

    @PatchMapping("/{id}/assignee")
    public IncidentResponse reassignIncident(
            @PathVariable("id") Long incidentId,
            @Valid @RequestBody ReassignIncidentRequest request
    ) {
        Incident incident = workflowService.reassignIncident(
                incidentId,
                request.getExpectedVersion(),
                request.getAssigneeName(),
                request.getAssigneeRole(),
                request.getReason(),
                request.getActorName(),
                request.getActorType()
        );

        return new IncidentResponse(incident);
    }

    @PatchMapping("/{id}/resolution")
    public IncidentResponse updateResolution(
            @PathVariable("id") Long incidentId,
            @Valid @RequestBody UpdateIncidentResolutionRequest request
    ) {
        Incident incident = workflowService.updateResolution(
                incidentId,
                request.getExpectedVersion(),
                request.getRootCauseSummary(),
                request.getResolutionSummary()
        );

        return new IncidentResponse(incident);
    }

    @GetMapping("/{id}/history")
    public PageResponse<IncidentHistoryResponse> getIncidentHistory(
            @PathVariable("id") Long incidentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Page<IncidentHistory> historyPage =
                workflowService.getIncidentHistory(incidentId, page, size);

        return PageResponse.from(historyPage, IncidentHistoryResponse::new);
    }
}
