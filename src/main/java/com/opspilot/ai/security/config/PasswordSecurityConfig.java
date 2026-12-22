package com.opspilot.ai.security.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

@Configuration
@EnableConfigurationProperties(Argon2Properties.class)
public class PasswordSecurityConfig {

    @Bean
    public Argon2PasswordEncoder argon2PasswordEncoder(
            Argon2Properties properties) {

        return new Argon2PasswordEncoder(
                properties.getSaltLength(),
                properties.getHashLength(),
                properties.getParallelism(),
                properties.getMemory(),
                properties.getIterations()
        );
    }
}