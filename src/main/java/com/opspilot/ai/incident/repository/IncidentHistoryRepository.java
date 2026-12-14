package com.opspilot.ai.incident.repository;

import com.opspilot.ai.incident.model.IncidentHistory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentHistoryRepository
        extends JpaRepository<IncidentHistory, Long>
{
    Page<IncidentHistory> findByIncidentIdOrderByChangedAtDescIdDesc(
            Long incidentId,
            Pageable pageable
    );
}