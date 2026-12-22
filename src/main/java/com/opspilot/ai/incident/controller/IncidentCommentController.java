package com.opspilot.ai.incident.controller;

import com.opspilot.ai.common.dto.PageResponse;
import com.opspilot.ai.incident.dto.CreateIncidentCommentRequest;
import com.opspilot.ai.incident.dto.IncidentCommentResponse;
import com.opspilot.ai.incident.dto.UpdateIncidentCommentRequest;
import com.opspilot.ai.incident.model.IncidentComment;
import com.opspilot.ai.incident.service.IncidentCommentService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/incidents/{incidentId}/comments")
public class IncidentCommentController {

    private final IncidentCommentService incidentCommentService;

    public IncidentCommentController(IncidentCommentService incidentCommentService) {
        this.incidentCommentService = incidentCommentService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IncidentCommentResponse addComment(
            @PathVariable("incidentId") Long incidentId,
            @Valid @RequestBody CreateIncidentCommentRequest request
    ) {
        IncidentComment created = incidentCommentService.addComment(incidentId, request);
        return new IncidentCommentResponse(created);
    }

    @GetMapping
    public PageResponse<IncidentCommentResponse> getComments(
            @PathVariable("incidentId") Long incidentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Page<IncidentComment> commentPage =
                incidentCommentService.getComments(incidentId, page, size);

        return PageResponse.from(commentPage, IncidentCommentResponse::new);
    }

    @PutMapping("/{commentId}")
    public IncidentCommentResponse updateComment(
            @PathVariable("incidentId") Long incidentId,
            @PathVariable("commentId") Long commentId,
            @Valid @RequestBody UpdateIncidentCommentRequest request
    ) {
        IncidentComment updated = incidentCommentService.updateComment(
                incidentId,
                commentId,
                request
        );

        return new IncidentCommentResponse(updated);
    }
}

