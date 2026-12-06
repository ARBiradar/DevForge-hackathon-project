package com.devforge.sandbox;

import java.util.Map;
import java.util.Set;

/**
 * Restricted local process runner used when Docker daemon is unavailable.
 * Strips all secret environment variables (SEC-005) and enforces strict timeouts + process-tree termination.
 */
public class ProcessSandboxRunner implements SandboxRunner {
    private static final Set<String> SAFE_ENV_KEYS = Set.of(
            "PATH", "Path", "JAVA_HOME", "HOME", "USERPROFILE", "SYSTEMROOT", "SystemRoot",
            "TEMP", "TMP", "ComSpec", "PATHEXT", "M2_HOME", "MAVEN_HOME"
    );

    @Override
    public String mode() {
        return "LOCAL_PROCESS_UNCONTAINED";
    }

    @Override
    public String imageDigest() {
        return "host-jdk:" + System.getProperty("java.version");
    }

    @Override
    public SandboxResult execute(SandboxCommand command) {
        ProcessBuilder pb = new ProcessBuilder(command.command());
        pb.directory(command.workspaceDir().toFile());

        Map<String, String> env = pb.environment();
        Map<String, String> original = Map.copyOf(env);
        env.clear();
        for (String key : SAFE_ENV_KEYS) {
            if (original.containsKey(key)) {
                env.put(key, original.get(key));
            }
        }
        env.putAll(command.safeEnv());

        return SandboxProcessHelper.runProcess(
                pb, command.timeoutSeconds(), mode(), imageDigest(), "Sandbox process error"
        );
    }
}
