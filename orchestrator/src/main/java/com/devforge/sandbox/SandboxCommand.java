package com.devforge.sandbox;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public record SandboxCommand(
        List<String> command,
        Path workspaceDir,
        boolean networkEnabled,
        int timeoutSeconds,
        String image,
        Map<String, String> safeEnv
) {
    public SandboxCommand(List<String> command, Path workspaceDir, boolean networkEnabled, int timeoutSeconds, String image) {
        this(command, workspaceDir, networkEnabled, timeoutSeconds, image, Map.of());
    }
}
