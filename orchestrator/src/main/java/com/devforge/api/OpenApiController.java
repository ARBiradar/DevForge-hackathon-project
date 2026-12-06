package com.devforge.api;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;

@RestController
public class OpenApiController {
    @GetMapping(value = "/api/v1/openapi.yaml", produces = "application/yaml")
    public ResponseEntity<String> openApiSpec() {
        for (Path p : new Path[]{Path.of("../docs/API_SPECIFICATION.yaml"), Path.of("docs/API_SPECIFICATION.yaml")}) {
            if (Files.isRegularFile(p)) {
                try {
                    return ResponseEntity.ok()
                            .contentType(MediaType.parseMediaType("application/yaml"))
                            .body(Files.readString(p));
                } catch (Exception ignored) {
                }
            }
        }
        return ResponseEntity.ok("openapi: 3.1.0\ninfo:\n  title: DevForge Platform API\n  version: 1.0.0\n");
    }
}
