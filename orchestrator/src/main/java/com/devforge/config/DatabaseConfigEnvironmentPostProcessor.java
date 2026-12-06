package com.devforge.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/**
 * Validates required DataSource and Flyway settings before JPA/Flyway beans initialize
 * so misconfigured credentials or URLs fail with a clear, sanitized error instead of cryptic driver packets.
 */
public class DatabaseConfigEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {
    public static final int ORDER = Ordered.LOWEST_PRECEDENCE;

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        validate(environment);
    }

    public static void validate(Environment env) {
        String dbUrl = env.getProperty("spring.datasource.url");
        if (isBlank(dbUrl)) {
            throw new IllegalStateException(
                    "Database configuration error: 'spring.datasource.url' (DEVFORGE_DB_URL) is missing or blank. "
                            + "Set DEVFORGE_DB_URL (e.g. jdbc:postgresql://localhost:5432/devforge) in D:\\DevForge AI\\.env.");
        }

        String dbUser = env.getProperty("spring.datasource.username");
        if (isBlank(dbUser)) {
            throw new IllegalStateException(
                    "Database configuration error: 'spring.datasource.username' (DEVFORGE_DB_USER) is missing or blank. "
                            + "Set DEVFORGE_DB_USER (e.g. devforge) in D:\\DevForge AI\\.env.");
        }

        boolean flywayEnabled = env.getProperty("spring.flyway.enabled", Boolean.class, true);
        if (flywayEnabled) {
            if (env.containsProperty("spring.flyway.user")) {
                String rawFlywayUser = env.getProperty("spring.flyway.user");
                if (isBlank(rawFlywayUser)) {
                    throw new IllegalStateException(
                            "Database configuration error: 'spring.flyway.user' (DEVFORGE_FLYWAY_USER) resolved to a blank value. "
                                    + "Omit DEVFORGE_FLYWAY_USER to inherit DEVFORGE_DB_USER, or set a non-blank username.");
                }
            }
            String effectiveFlywayUser = env.containsProperty("spring.flyway.user")
                    ? env.getProperty("spring.flyway.user")
                    : dbUser;
            if (isBlank(effectiveFlywayUser)) {
                throw new IllegalStateException(
                        "Database configuration error: effective Flyway database username is blank.");
            }
        }

        if (env.acceptsProfiles(Profiles.of("prod")) && dbUrl.startsWith("jdbc:postgresql:")) {
            String dbPass = env.getProperty("spring.datasource.password");
            if (isBlank(dbPass)) {
                throw new IllegalStateException(
                        "Database configuration error: 'spring.datasource.password' (DEVFORGE_DB_PASSWORD) is required in prod profile.");
            }
        }
    }

    private static boolean isBlank(String v) {
        return v == null || v.isBlank();
    }
}
