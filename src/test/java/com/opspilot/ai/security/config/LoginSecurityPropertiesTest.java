package com.opspilot.ai.security.config;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationPropertiesBindException;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoginSecurityPropertiesTest {

    @Configuration
    @ConfigurationPropertiesScan(basePackageClasses = LoginSecurityProperties.class)
    static class PropertiesScanTestConfig {
    }

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ConfigurationPropertiesAutoConfiguration.class))
            .withUserConfiguration(PropertiesScanTestConfig.class);

    @Nested
    @SpringBootTest
    @ActiveProfiles("test")
    class ApplicationConfigurationBindingTests {

        @Autowired
        private LoginSecurityProperties loginSecurityProperties;

        @Test
        void shouldBindConfiguredLoginSecurityPropertiesFromApplicationYaml() {
            assertNotNull(loginSecurityProperties);
            assertEquals(5, loginSecurityProperties.getMaxFailedAttempts());
            assertEquals(15L, loginSecurityProperties.getLockDurationMinutes());
        }
    }

    @Test
    void shouldBindMinimumValidPositiveBoundaryValues() {
        contextRunner
                .withPropertyValues(
                        "security.login.max-failed-attempts=1",
                        "security.login.lock-duration-minutes=1"
                )
                .run(context -> {
                    assertTrue(context.getStartupFailure() == null);
                    LoginSecurityProperties properties = context.getBean(LoginSecurityProperties.class);
                    assertEquals(1, properties.getMaxFailedAttempts());
                    assertEquals(1L, properties.getLockDurationMinutes());
                });
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, -10})
    void shouldRejectZeroOrNegativeMaxFailedAttempts(int invalidAttempts) {
        contextRunner
                .withPropertyValues(
                        "security.login.max-failed-attempts=" + invalidAttempts,
                        "security.login.lock-duration-minutes=15"
                )
                .run(context -> {
                    Throwable failure = context.getStartupFailure();
                    assertNotNull(failure);
                    assertHasBindValidationFailure(failure, "maxFailedAttempts");
                });
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L, -15L})
    void shouldRejectZeroOrNegativeLockDurationMinutes(long invalidMinutes) {
        contextRunner
                .withPropertyValues(
                        "security.login.max-failed-attempts=5",
                        "security.login.lock-duration-minutes=" + invalidMinutes
                )
                .run(context -> {
                    Throwable failure = context.getStartupFailure();
                    assertNotNull(failure);
                    assertHasBindValidationFailure(failure, "lockDurationMinutes");
                });
    }

    @Test
    void shouldRejectMissingPropertiesBecauseDefaultsAreZero() {
        contextRunner.run(context -> {
            Throwable failure = context.getStartupFailure();
            assertNotNull(failure);
            assertHasBindValidationFailure(failure, "maxFailedAttempts");
            assertHasBindValidationFailure(failure, "lockDurationMinutes");
        });
    }

    private static void assertHasBindValidationFailure(Throwable failure, String expectedField) {
        Throwable current = failure;
        ConfigurationPropertiesBindException bindException = null;
        BindValidationException validationException = null;

        while (current != null) {
            if (current instanceof ConfigurationPropertiesBindException cbe) {
                bindException = cbe;
            }
            if (current instanceof BindValidationException bve) {
                validationException = bve;
            }
            current = current.getCause();
        }

        assertNotNull(bindException, "Expected ConfigurationPropertiesBindException in failure chain");
        assertNotNull(validationException, "Expected BindValidationException in failure chain");
        assertInstanceOf(BindValidationException.class, validationException);
        boolean mentionsField = validationException.getValidationErrors()
                .getAllErrors()
                .stream()
                .anyMatch(error -> error.toString().contains(expectedField));
        assertTrue(mentionsField, "Expected validation error for field: " + expectedField);
    }
}

