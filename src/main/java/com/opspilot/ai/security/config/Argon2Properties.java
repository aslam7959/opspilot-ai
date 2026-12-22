package com.opspilot.ai.security.config;

import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "security.password.argon2")
public class Argon2Properties {

    @Min(8)
    private int saltLength = 16;

    @Min(16)
    private int hashLength = 32;

    @Min(1)
    private int parallelism = 1;

    @Min(8)
    private int memory = 19456;

    @Min(1)
    private int iterations = 2;
}