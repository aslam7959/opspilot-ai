package com.opspilot.ai.incident.service;
import java.util.Objects;
import com.opspilot.ai.common.exception.IncidentNotFoundException;
import com.opspilot.ai.incident.dto.CreateIncidentRequest;
import com.opspilot.ai.incident.dto.UpdateIncidentRequest;
import com.opspilot.ai.incident.model.*;
import com.opspilot.ai.incident.repository.IncidentHistoryRepository;
import com.opspilot.ai.incident.specification.IncidentSpecification;
import com.opspilot.ai.organization.model.Organization;
import com.opspilot.ai.organization.model.OrganizationStatus;
import com.opspilot.ai.organization.repository.OrganizationRepository;
import com.opspilot.ai.tenant.TenantContext;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

import com.opspilot.ai.incident.repository.IncidentRepository;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;




@Service
public class IncidentService {

    private final IncidentRepository incidentRepository;
    private final IncidentHistoryRepository incidentHistoryRepository;
    private final OrganizationRepository organizationRepository;

    public IncidentService(
            IncidentRepository incidentRepository,
            IncidentHistoryRepository incidentHistoryRepository,
            OrganizationRepository organizationRepository
    ) {
        this.incidentRepository = incidentRepository;
        this.incidentHistoryRepository = incidentHistoryRepository;
        this.organizationRepository = organizationRepository;
    }

    public void changeIncidentStatus(
            Incident incident,
            IncidentStatus newStatus) {

        incident.transitionTo(newStatus);
    }

    public List<Incident> getAllIncidents() {
        return incidentRepository.findAll(
                IncidentSpecification.isActive()
        );
    }


    @Transactional
    public Incident createIncident(CreateIncidentRequest request) {

        Organization organization = resolveActiveOrganization();

        Incident incident = new Incident(
                request.getTitle(),
                request.getDescription(),
                request.getSeverity(),
                IncidentStatus.REPORTED,
                request.getAssigneeName(),
                request.getAssigneeRole(),
                organization
        );

        Incident savedIncident = incidentRepository.save(incident);

        IncidentHistory history = IncidentHistory.forCreation(
                savedIncident,
                "SYSTEM",
                ActorType.SYSTEM
        );

        incidentHistoryRepository.save(history);

        return savedIncident;
    }

    private Organization resolveActiveOrganization() {
        Long organizationId = TenantContext.getRequiredOrganizationId();

        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new IllegalStateException(
                        "Active organization not found: " + organizationId
                ));

        if (organization.getStatus() != OrganizationStatus.ACTIVE) {
            throw new IllegalStateException(
                    "Organization is not active: " + organizationId
            );
        }

        return organization;
    }

    public Incident getIncidentById(Long id) {
        Specification<Incident> specification =
                IncidentSpecification.isActive()
                        .and((root, query, criteriaBuilder) ->
                                criteriaBuilder.equal(root.get("id"), id));

        return incidentRepository.findOne(specification)
                .orElseThrow(() -> new IncidentNotFoundException(id));
    }


    @Transactional
    public Incident updateIncident(Long id, UpdateIncidentRequest request) {

        // 1. Retrieve the active incident
        Incident incident = getIncidentById(id);

        // 2. Validate the client's expected version
        if (!Objects.equals(request.getExpectedVersion(), incident.getVersion())) {
            throw new OptimisticLockingFailureException(
                    "This incident was modified by another user. Please refresh and try again."
            );
        }

        // 3. Capture the previous assignee before making changes
        String previousAssigneeName = incident.getAssigneeName();
        String previousAssigneeRole = incident.getAssigneeRole();

        // 4. Update incident details
        incident.setTitle(request.getTitle());
        incident.setDescription(request.getDescription());
        incident.setSeverity(request.getSeverity());

        // 5. Check whether the assignee has actually changed
        boolean assigneeChanged =
                !previousAssigneeName.equals(request.getAssigneeName().trim())
                        || !previousAssigneeRole.equals(request.getAssigneeRole().trim());

        // 6. Reassign and record history only when necessary
        if (assigneeChanged) {

            incident.reassign(
                    request.getAssigneeName(),
                    request.getAssigneeRole()
            );

            IncidentHistory history = IncidentHistory.forReassignment(
                    incident,
                    previousAssigneeName,
                    previousAssigneeRole,
                    incident.getAssigneeName(),
                    incident.getAssigneeRole(),
                    request.getReason(),
                    request.getActorName(),
                    request.getActorType()
            );

            incidentHistoryRepository.save(history);
        }

        // 7. Return the updated incident
        return incident;
    }

    @Transactional
    public void deleteIncident(Long id) {

        Incident incident = getIncidentById(id);

        incident.archive();

        IncidentHistory history = IncidentHistory.forArchival(
                incident,
                "SYSTEM",
                ActorType.SYSTEM
        );

        incidentHistoryRepository.save(history);
    }

    public List<Incident> getArchivedIncidents() {
        return incidentRepository.findAll(
                IncidentSpecification.isArchived()
        );
    }

    private void validatePagination(int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException(
                    "Page number cannot be negative"
            );
        }

        if (size <= 0 || size > 100) {
            throw new IllegalArgumentException(
                    "Page size must be between 1 and 100"
            );
        }
    }

    public Page<Incident> getArchivedIncidents(int page, int size) {

        validatePagination(page, size);

        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(
                        Sort.Order.desc("archivedAt"),
                        Sort.Order.desc("id")
                )
        );

        return incidentRepository.findAll(
                IncidentSpecification.isArchived(),
                pageable
        );
    }

    public Page<Incident> getIncidentsPaginated(int page, int size) {

        validatePagination(page, size);

        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Order.desc("id"))
        );

        return incidentRepository.findAll(
                IncidentSpecification.isActive(),
                pageable
        );
    }

    public List<Incident> getIncidentsBySeverity(Severity severity) {
        Specification<Incident> specification =
                IncidentSpecification.isActive()
                        .and(IncidentSpecification.hasSeverity(severity));

        return incidentRepository.findAll(specification);
    }

    public List<Incident> getIncidentsByStatus(IncidentStatus status) {
        Specification<Incident> specification =
                IncidentSpecification.isActive()
                        .and(IncidentSpecification.hasStatus(status));

        return incidentRepository.findAll(specification);
    }

    public List<Incident> getIncidentsBySeverityAndStatus(
            Severity severity,
            IncidentStatus status) {

        Specification<Incident> specification =
                IncidentSpecification.isActive()
                        .and(IncidentSpecification.hasSeverity(severity))
                        .and(IncidentSpecification.hasStatus(status));

        return incidentRepository.findAll(specification);
    }



    public List<Incident> getIncidentsByAssigneeName(String assigneeName) {
        Specification<Incident> specification =
                IncidentSpecification.isActive()
                        .and(IncidentSpecification.hasAssigneeName(assigneeName));

        return incidentRepository.findAll(specification);
    }

    private Specification<Incident> buildIncidentSpecification(
            Severity severity,
            IncidentStatus status,
            String assigneeName,
            String title) {

        Specification<Incident> specification =
                IncidentSpecification.isActive();

        if (severity != null) {
            specification = specification.and(
                    IncidentSpecification.hasSeverity(severity)
            );
        }

        if (status != null) {
            specification = specification.and(
                    IncidentSpecification.hasStatus(status)
            );
        }

        if (assigneeName != null && !assigneeName.isBlank()) {
            specification = specification.and(
                    IncidentSpecification.hasAssigneeName(assigneeName.trim())
            );
        }

        if (title != null && !title.isBlank()) {
            specification = specification.and(
                    IncidentSpecification.hasTitle(title.trim())
            );
        }

        return specification;
    }

    public List<Incident> filterIncidents(
            Severity severity,
            IncidentStatus status,
            String assigneeName) {

        Specification<Incident> specification =
                buildIncidentSpecification(
                        severity,
                        status,
                        assigneeName,
                        null
                );

        return incidentRepository.findAll(specification);
    }


    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "id",
            "title",
            "severity",
            "status",
            "assigneeName",
            "createdAt",
            "updatedAt"
    );

    public Page<Incident> filterIncidents(
            Severity severity,
            IncidentStatus status,
            String assigneeName,
            int page,
            int size,
            String sortBy,
            String direction,
            String title) {

        // 1. Validate pagination
        validatePagination(page, size);

        // 2. Validate sorting
        if (sortBy == null || !ALLOWED_SORT_FIELDS.contains(sortBy)) {
            throw new IllegalArgumentException(
                    "Invalid sort field: " + sortBy);
        }

        if (direction == null ||
                (!direction.equalsIgnoreCase("ASC")
                        && !direction.equalsIgnoreCase("DESC"))) {
            throw new IllegalArgumentException(
                    "Invalid sort direction: " + direction);
        }

        // 3. Build all filters once
        Specification<Incident> specification =
                buildIncidentSpecification(
                        severity,
                        status,
                        assigneeName,
                        title
                );

        // 4. Create deterministic sorting (with stable secondary ID ordering)
        Sort.Direction sortDirection =
                Sort.Direction.fromString(direction);

        Sort sort = "id".equals(sortBy)
                ? Sort.by(sortDirection, "id")
                : Sort.by(
                        new Sort.Order(sortDirection, sortBy),
                        new Sort.Order(sortDirection, "id")
                );

        // 5. Create pagination
        Pageable pageable = PageRequest.of(page, size, sort);

        // 6. Fetch results
        return incidentRepository.findAll(specification, pageable);
    }

}