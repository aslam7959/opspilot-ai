package com.opspilot.ai.incident.repository;

import com.opspilot.ai.incident.model.Incident;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import com.opspilot.ai.incident.model.Severity;
import com.opspilot.ai.incident.model.IncidentStatus;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface IncidentRepository
        extends JpaRepository<Incident, Long>,
        JpaSpecificationExecutor<Incident> {

    List<Incident> findBySeverity(Severity severity);

    List<Incident> findByStatus(IncidentStatus status);

    List<Incident> findBySeverityAndStatus(
            Severity severity,
            IncidentStatus status
    );

    List<Incident> findByAssigneeName(String assigneeName);





}