package com.devforge.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class RootController {
    private final String applicationName;
    private final String applicationVersion;

    public RootController(
            @Value("${spring.application.name:devforge-orchestrator}") String applicationName,
            @Value("${info.app.version:1.0.0}") String applicationVersion
    ) {
        this.applicationName = applicationName;
        String pkgVersion = RootController.class.getPackage().getImplementationVersion();
        this.applicationVersion = (pkgVersion != null && !pkgVersion.isBlank()) ? pkgVersion : applicationVersion;
    }

    @GetMapping("/")
    public Map<String, String> root() {
        return Map.of(
                "name", applicationName,
                "version", applicationVersion,
                "status", "UP"
        );
    }
}
