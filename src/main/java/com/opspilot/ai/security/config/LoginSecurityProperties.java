package com.opspilot.ai.security.config;

import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "security.login")
public class LoginSecurityProperties {

    @Min(1)
    private int maxFailedAttempts;

    @Min(1)
    private long lockDurationMinutes;
}