package com.opspilot.ai.incident.service;

import com.opspilot.ai.common.exception.IncidentNotFoundException;
import com.opspilot.ai.incident.model.ActorType;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentHistory;
import com.opspilot.ai.incident.model.IncidentStatus;
import com.opspilot.ai.incident.repository.IncidentHistoryRepository;
import com.opspilot.ai.incident.repository.IncidentRepository;
import com.opspilot.ai.incident.specification.IncidentSpecification;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;

import java.util.Objects;

@Service
public class IncidentWorkflowService {

    private final IncidentRepository incidentRepository;
    private final IncidentHistoryRepository incidentHistoryRepository;

    public IncidentWorkflowService(
            IncidentRepository incidentRepository,
            IncidentHistoryRepository incidentHistoryRepository
    ) {
        this.incidentRepository = incidentRepository;
        this.incidentHistoryRepository = incidentHistoryRepository;

    }


    @Transactional
    public Incident transitionStatus(
            Long incidentId,
            Long expectedVersion,
            IncidentStatus newStatus,
            String reason,
            String actorName,
            ActorType actorType
    ) {
        Incident incident = findActiveIncidentById(incidentId);
        validateExpectedVersion(incident, expectedVersion);

        IncidentStatus previousStatus = incident.getStatus();

        incident.transitionTo(newStatus);

        IncidentHistory history = IncidentHistory.forStatusChange(
                incident,
                previousStatus,
                newStatus,
                reason,
                actorName,
                actorType
        );

        incidentHistoryRepository.save(history);

        return incident;
    }

    private Incident findActiveIncidentById(Long incidentId) {
        return incidentRepository.findOne(
                IncidentSpecification.isActive()
                        .and((root, query, criteriaBuilder) ->
                                criteriaBuilder.equal(root.get("id"), incidentId)
                        )
        ).orElseThrow(() -> new IncidentNotFoundException(incidentId));
    }

    private void validateExpectedVersion(Incident incident, Long expectedVersion) {
        if (expectedVersion == null || !Objects.equals(expectedVersion, incident.getVersion())) {
            throw new OptimisticLockingFailureException(
                    "This incident was modified by another user. Please refresh and try again."
            );
        }
    }

    @Transactional
    public Incident reopenIncident(
            Long incidentId,
            Long expectedVersion,
            String reason,
            String actorName,
            ActorType actorType
    ) {
        Incident incident = findActiveIncidentById(incidentId);
        validateExpectedVersion(incident, expectedVersion);

        incident.reopen();

        IncidentHistory history = IncidentHistory.forReopen(
                incident,
                reason,
                actorName,
                actorType
        );

        incidentHistoryRepository.save(history);

        return incident;
    }

    @Transactional
    public Incident reassignIncident(
            Long incidentId,
            Long expectedVersion,
            String newAssigneeName,
            String newAssigneeRole,
            String reason,
            String actorName,
            ActorType actorType
    ) {
        Incident incident = findActiveIncidentById(incidentId);
        validateExpectedVersion(incident, expectedVersion);

        String previousAssigneeName = incident.getAssigneeName();
        String previousAssigneeRole = incident.getAssigneeRole();

        incident.reassign(newAssigneeName, newAssigneeRole);

        boolean assignmentUnchanged =
                Objects.equals(previousAssigneeName, incident.getAssigneeName())
                        && Objects.equals(previousAssigneeRole, incident.getAssigneeRole());

        if (assignmentUnchanged) {
            return incident;
        }

        IncidentHistory history = IncidentHistory.forReassignment(
                incident,
                previousAssigneeName,
                previousAssigneeRole,
                incident.getAssigneeName(),
                incident.getAssigneeRole(),
                reason,
                actorName,
                actorType
        );

        incidentHistoryRepository.save(history);

        return incident;
    }

    @Transactional
    public Incident updateResolution(
            Long incidentId,
            Long expectedVersion,
            String rootCauseSummary,
            String resolutionSummary
    ) {
        if (incidentId == null || incidentId <= 0) {
            throw new IllegalArgumentException("Invalid incident ID");
        }

        boolean hasRootCause = rootCauseSummary != null && !rootCauseSummary.isBlank();
        boolean hasResolution = resolutionSummary != null && !resolutionSummary.isBlank();
        if (!hasRootCause && !hasResolution) {
            throw new IllegalArgumentException(
                    "At least one of rootCauseSummary or resolutionSummary must be provided"
            );
        }

        Incident incident = findActiveIncidentById(incidentId);
        validateExpectedVersion(incident, expectedVersion);

        incident.updateResolution(rootCauseSummary, resolutionSummary);

        return incident;
    }

    @Transactional(readOnly = true)
    public Page<IncidentHistory> getIncidentHistory(
            Long incidentId,
            int page,
            int size
    ) {
        if (incidentId == null || incidentId <= 0) {
            throw new IllegalArgumentException("Invalid incident ID");
        }
        if (!incidentRepository.existsById(incidentId)) {
            throw new IncidentNotFoundException(incidentId);
        }

        if (page < 0) {
            throw new IllegalArgumentException("Page number cannot be negative");
        }

        if (size < 1 || size > 100) {
            throw new IllegalArgumentException(
                    "Page size must be between 1 and 100"
            );
        }

        Pageable pageable = PageRequest.of(page, size);

        return incidentHistoryRepository
                .findByIncidentIdOrderByChangedAtDescIdDesc(
                        incidentId,
                        pageable
                );
    }
}