package com.opspilot.ai;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
class OpspilotAiApplicationTests {

    @Autowired
    private Environment environment;

    @Test
    void contextLoads() {
    }

    @Test
    void shouldLoadHardenedJpaAndTestProfileConfiguration() {
        assertEquals("false", environment.getProperty("spring.jpa.open-in-view"));
        assertEquals("false", environment.getProperty("spring.jpa.show-sql"));
        assertEquals("false", environment.getProperty("spring.flyway.enabled"));
        assertEquals("create-drop", environment.getProperty("spring.jpa.hibernate.ddl-auto"));
    }

}
