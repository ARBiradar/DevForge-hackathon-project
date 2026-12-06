package com.devforge.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.Profiles;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Loads non-overridden variables from `.env` (or `../.env`) for standalone local Spring Boot / CLI runs
 * while staying disabled under the `test` profile so test suites remain hermetic.
 */
public class DotenvEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {
    public static final int ORDER = Ordered.LOWEST_PRECEDENCE - 10;
    private static final String SOURCE_NAME = "devforgeDotenv";

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (environment.acceptsProfiles(Profiles.of("test"))) {
            return;
        }
        Path envFile = resolveEnvFile();
        if (envFile == null) {
            return;
        }
        Map<String, Object> parsed = parseDotenv(envFile);
        Map<String, Object> nonBlank = new LinkedHashMap<>();
        parsed.forEach((k, v) -> {
            if (v instanceof String s && !s.isEmpty()) {
                nonBlank.put(k, s);
            }
        });
        if (!nonBlank.isEmpty()) {
            environment.getPropertySources().addLast(new MapPropertySource(SOURCE_NAME, nonBlank));
        }
    }

    static Path resolveEnvFile() {
        for (Path candidate : new Path[]{Path.of(".env"), Path.of("../.env"), Path.of("../../.env")}) {
            if (Files.isRegularFile(candidate)) {
                return candidate.toAbsolutePath().normalize();
            }
        }
        return null;
    }

    public static Map<String, Object> parseDotenv(Path file) {
        Map<String, Object> values = new LinkedHashMap<>();
        try {
            for (String rawLine : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String line = rawLine.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                if (line.startsWith("export ")) {
                    line = line.substring(7).trim();
                }
                int eq = line.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String key = line.substring(0, eq).trim();
                String val = line.substring(eq + 1).trim();
                if ((val.startsWith("\"") && val.endsWith("\"") && val.length() >= 2)
                        || (val.startsWith("'") && val.endsWith("'") && val.length() >= 2)) {
                    val = val.substring(1, val.length() - 1);
                }
                if (!key.isEmpty()) {
                    values.put(key, val);
                }
            }
        } catch (IOException ignored) {
        }
        return values;
    }
}
