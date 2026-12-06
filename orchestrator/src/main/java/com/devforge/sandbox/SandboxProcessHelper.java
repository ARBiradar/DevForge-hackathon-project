package com.devforge.sandbox;

import com.devforge.security.SecretRedactor;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * Shared non-blocking stream capture + process-tree timeout termination helper for all SandboxRunners.
 */
final class SandboxProcessHelper {
    private SandboxProcessHelper() {}

    static SandboxResult runProcess(
            ProcessBuilder pb,
            int timeoutSeconds,
            String mode,
            String imageDigest,
            String errorPrefix
    ) {
        return runProcess(pb, timeoutSeconds, mode, imageDigest, errorPrefix, null);
    }

    static SandboxResult runProcess(
            ProcessBuilder pb,
            int timeoutSeconds,
            String mode,
            String imageDigest,
            String errorPrefix,
            Runnable onTimeoutOrError
    ) {
        long start = System.currentTimeMillis();
        Process proc = null;
        try {
            pb.redirectErrorStream(true);
            proc = pb.start();

            StringBuilder output = new StringBuilder();
            Process finalProc = proc;
            Thread readerThread = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(finalProc.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (output.length() < 64_000) {
                            output.append(line).append('\n');
                        }
                    }
                } catch (Exception ignored) {
                }
            }, "sandbox-output-reader");
            readerThread.setDaemon(true);
            readerThread.start();

            boolean finished = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                proc.descendants().forEach(ProcessHandle::destroyForcibly);
                proc.destroyForcibly();
                runCleanupQuietly(onTimeoutOrError);
                readerThread.join(1000);
                return new SandboxResult(124, true, System.currentTimeMillis() - start,
                        SecretRedactor.redact(output + "\n[SANDBOX TIMEOUT KILLED]"), mode, imageDigest);
            }
            readerThread.join(2000);
            return new SandboxResult(proc.exitValue(), false, System.currentTimeMillis() - start,
                    SecretRedactor.redact(output.toString()), mode, imageDigest);
        } catch (Exception ex) {
            if (proc != null) {
                proc.descendants().forEach(ProcessHandle::destroyForcibly);
                proc.destroyForcibly();
            }
            runCleanupQuietly(onTimeoutOrError);
            return new SandboxResult(1, false, System.currentTimeMillis() - start,
                    SecretRedactor.redact(errorPrefix + ": " + ex.getMessage()), mode, imageDigest);
        }
    }

    private static void runCleanupQuietly(Runnable cleanup) {
        if (cleanup != null) {
            try {
                cleanup.run();
            } catch (Exception ignored) {
            }
        }
    }
}
