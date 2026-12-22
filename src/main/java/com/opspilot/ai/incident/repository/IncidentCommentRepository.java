package com.opspilot.ai.incident.repository;

import com.opspilot.ai.incident.model.IncidentComment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface IncidentCommentRepository
        extends JpaRepository<IncidentComment, Long> {

    Page<IncidentComment> findByIncidentIdOrderByCreatedAtAscIdAsc(
            Long incidentId,
            Pageable pageable
    );

    Optional<IncidentComment> findByIdAndIncidentId(
            Long id,
            Long incidentId
    );
}

