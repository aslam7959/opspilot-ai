package com.opspilot.ai.service;

import com.opspilot.ai.incident.service.IncidentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest
@ActiveProfiles("test")
class IncidentServiceSpringTest {

    @Autowired
    private IncidentService incidentService;

    @Test
    void shouldLoadIncidentServiceBean() {

        assertNotNull(incidentService);
    }
}