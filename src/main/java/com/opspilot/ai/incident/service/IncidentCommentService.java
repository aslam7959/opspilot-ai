package com.opspilot.ai.incident.service;

import com.opspilot.ai.common.exception.IncidentCommentNotFoundException;
import com.opspilot.ai.common.exception.IncidentNotFoundException;
import com.opspilot.ai.incident.dto.CreateIncidentCommentRequest;
import com.opspilot.ai.incident.dto.UpdateIncidentCommentRequest;
import com.opspilot.ai.incident.model.CommentType;
import com.opspilot.ai.incident.model.Incident;
import com.opspilot.ai.incident.model.IncidentComment;
import com.opspilot.ai.incident.repository.IncidentCommentRepository;
import com.opspilot.ai.incident.repository.IncidentRepository;
import com.opspilot.ai.incident.specification.IncidentSpecification;
import com.opspilot.ai.organization.model.Organization;
import com.opspilot.ai.organization.model.OrganizationStatus;
import com.opspilot.ai.organization.repository.OrganizationRepository;
import com.opspilot.ai.tenant.TenantContext;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Service
public class IncidentCommentService {

    private final IncidentCommentRepository incidentCommentRepository;
    private final IncidentRepository incidentRepository;
    private final OrganizationRepository organizationRepository;

    public IncidentCommentService(
            IncidentCommentRepository incidentCommentRepository,
            IncidentRepository incidentRepository,
            OrganizationRepository organizationRepository
    ) {
        this.incidentCommentRepository = incidentCommentRepository;
        this.incidentRepository = incidentRepository;
        this.organizationRepository = organizationRepository;
    }

    @Transactional
    public IncidentComment addComment(
            Long incidentId,
            CreateIncidentCommentRequest request
    ) {
        validatePositiveId(incidentId, "Invalid incident ID");
        Objects.requireNonNull(request, "Create comment request cannot be null");

        Organization activeOrganization = resolveActiveOrganization();
        Incident incident = findActiveIncidentById(incidentId);
        verifyIncidentOrganizationConsistency(incident, activeOrganization);

        CommentType commentType = request.getCommentType() != null
                ? request.getCommentType()
                : CommentType.INVESTIGATION;

        IncidentComment comment = new IncidentComment(
                incident,
                commentType,
                request.getBody(),
                request.getAuthorName(),
                request.getAuthorType()
        );

        return incidentCommentRepository.save(comment);
    }

    @Transactional(readOnly = true)
    public Page<IncidentComment> getComments(Long incidentId, int page, int size) {
        validatePositiveId(incidentId, "Invalid incident ID");

        if (!incidentRepository.existsById(incidentId)) {
            throw new IncidentNotFoundException(incidentId);
        }

        if (page < 0) {
            throw new IllegalArgumentException("Page number cannot be negative");
        }

        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }

        Pageable pageable = PageRequest.of(page, size);

        return incidentCommentRepository.findByIncidentIdOrderByCreatedAtAscIdAsc(
                incidentId,
                pageable
        );
    }

    @Transactional
    public IncidentComment updateComment(
            Long incidentId,
            Long commentId,
            UpdateIncidentCommentRequest request
    ) {
        validatePositiveId(incidentId, "Invalid incident ID");
        validatePositiveId(commentId, "Invalid comment ID");
        Objects.requireNonNull(request, "Update comment request cannot be null");

        Organization activeOrganization = resolveActiveOrganization();
        Incident incident = findActiveIncidentById(incidentId);
        verifyIncidentOrganizationConsistency(incident, activeOrganization);

        IncidentComment comment = incidentCommentRepository
                .findByIdAndIncidentId(commentId, incidentId)
                .orElseThrow(() -> new IncidentCommentNotFoundException(commentId));

        if (!Objects.equals(request.getExpectedVersion(), comment.getVersion())) {
            throw new OptimisticLockingFailureException(
                    "This comment was modified by another user. Please refresh and try again."
            );
        }

        comment.updateContent(request.getBody(), request.getCommentType());

        return comment;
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

    private Incident findActiveIncidentById(Long incidentId) {
        return incidentRepository.findOne(
                IncidentSpecification.isActive()
                        .and((root, query, criteriaBuilder) ->
                                criteriaBuilder.equal(root.get("id"), incidentId)
                        )
        ).orElseThrow(() -> new IncidentNotFoundException(incidentId));
    }

    private void verifyIncidentOrganizationConsistency(
            Incident incident,
            Organization activeOrganization
    ) {
        if (incident.getOrganization() == null
                || !Objects.equals(incident.getOrganization().getId(), activeOrganization.getId())) {
            throw new IllegalStateException(
                    "Incident does not belong to the active organization"
            );
        }
    }

    private void validatePositiveId(Long id, String message) {
        if (id == null || id <= 0) {
            throw new IllegalArgumentException(message);
        }
    }
}

