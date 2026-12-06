package com.devforge.sandbox;

public record SandboxResult(
        int exitCode,
        boolean timedOut,
        long durationMs,
        String output,
        String sandboxMode,
        String imageDigest
) {
    public boolean isSuccess() {
        return exitCode == 0 && !timedOut;
    }
}
