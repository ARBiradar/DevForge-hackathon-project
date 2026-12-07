package com.devforge.sandbox;

import com.devforge.config.DevForgeProperties;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

@Service
public class SandboxService {
    private static final boolean POSIX_FS = FileSystems.getDefault().supportedFileAttributeViews().contains("posix");

    private final DevForgeProperties properties;
    private final DockerSandboxRunner dockerRunner;
    private final ProcessSandboxRunner processRunner;

    public SandboxService(DevForgeProperties properties) {
        this.properties = properties;
        this.dockerRunner = new DockerSandboxRunner(properties);
        this.processRunner = new ProcessSandboxRunner();
    }

    public SandboxRunner activeRunner() {
        return "docker".equalsIgnoreCase(properties.getSandbox().getMode()) ? dockerRunner : processRunner;
    }

    public SandboxResult runMavenTestOffline(Path workspaceDir, int timeoutSeconds) {
        return runMavenTestOffline(workspaceDir, timeoutSeconds, null);
    }

    public SandboxResult runMavenTestOffline(Path workspaceDir, int timeoutSeconds, String testFilter) {
        validateAndPrepareWorkspace(workspaceDir);
        boolean dockerMode = isDockerMode();
        List<String> cmd = new ArrayList<>();
        cmd.add(resolveMavenExecutable());
        if (!java.nio.file.Files.isRegularFile(workspaceDir.resolve("pom.xml")) && java.nio.file.Files.isRegularFile(workspaceDir.resolve("backend/pom.xml"))) {
            cmd.add("-f");
            cmd.add("backend/pom.xml");
        }
        cmd.add("-B");
        cmd.add("-o");
        cmd.add("test");
        if (testFilter != null && !testFilter.isBlank()) {
            cmd.add("-Dtest=" + testFilter);
            cmd.add("-DfailIfNoTests=false");
        }
        if (!dockerMode) {
            String agentJar = resolveByteBuddyAgentJar();
            if (agentJar != null) {
                cmd.add("-DargLine=-javaagent:" + agentJar + " -XX:+EnableDynamicAgentLoading -Dnet.bytebuddy.experimental=true");
            }
        }
        Map<String, String> env = dockerMode ? Map.of() : resolveJavaHomeEnv();
        return activeRunner().execute(new SandboxCommand(
                cmd, workspaceDir, false, timeoutSeconds, properties.getSandbox().getJavaImage(), env
        ));
    }

    public SandboxResult prepareMavenDependencies(Path workspaceDir, int timeoutSeconds) {
        validateAndPrepareWorkspace(workspaceDir);
        if (!properties.getSandbox().isAllowBuildNetwork()) {
            return runMavenTestOffline(workspaceDir, timeoutSeconds, null);
        }
        ensureMavenCacheWritable();
        List<String> cmd = new ArrayList<>();
        cmd.add(resolveMavenExecutable());
        if (!java.nio.file.Files.isRegularFile(workspaceDir.resolve("pom.xml")) && java.nio.file.Files.isRegularFile(workspaceDir.resolve("backend/pom.xml"))) {
            cmd.add("-f");
            cmd.add("backend/pom.xml");
        }
        cmd.addAll(List.of(
                "-B",
                "dependency:go-offline",
                "test-compile",
                "surefire:test",
                "-Dgroups=__devforge_warmup__",
                "-DfailIfNoTests=false"
        ));
        Map<String, String> env = isDockerMode() ? Map.of() : resolveJavaHomeEnv();
        return activeRunner().execute(new SandboxCommand(
                cmd, workspaceDir, true, timeoutSeconds, properties.getSandbox().getJavaImage(), env
        ));
    }

    public SandboxResult runPythonTestOffline(Path workspaceDir, int timeoutSeconds) {
        validateAndPrepareWorkspace(workspaceDir);
        List<String> cmd = List.of("python", "-m", "pytest", "-q");
        Map<String, String> env = isDockerMode() ? Map.of("HOME", "/tmp") : Map.of();
        return activeRunner().execute(new SandboxCommand(
                cmd, workspaceDir, false, timeoutSeconds, properties.getSandbox().getPythonImage(), env
        ));
    }

    public SandboxResult runCustomCommand(Path workspaceDir, String image, List<String> command, boolean networkEnabled, int timeoutSeconds) {
        validateAndPrepareWorkspace(workspaceDir);
        Map<String, String> env = isDockerMode() ? Map.of("HOME", "/tmp") : Map.of();
        return activeRunner().execute(new SandboxCommand(
                command, workspaceDir, networkEnabled, timeoutSeconds, image, env
        ));
    }

    public String resolveMavenExecutable() {
        String configured = properties.getSandbox().getMavenExecutable();
        if (configured != null && !configured.isBlank() && Files.isRegularFile(Path.of(configured))) {
            return configured;
        }
        if (isDockerMode()) {
            return "mvn";
        }
        Path wrapperMvn = Path.of(System.getProperty("user.home"),
                ".m2", "wrapper", "dists", "apache-maven-3.9.9",
                "8e74001100ff70d6af083c5511fcc5ec49282d7017cde82c3698eee8fdf86698", "bin",
                isWindows() ? "mvn.cmd" : "mvn");
        if (Files.isRegularFile(wrapperMvn)) {
            return wrapperMvn.toString();
        }
        return isWindows() ? "mvn.cmd" : "mvn";
    }

    private void validateAndPrepareWorkspace(Path workspaceDir) {
        if (properties.getSandbox().isEnforceWorkspaceConfinement()
                || (isDockerMode() && Files.exists(Path.of("/.dockerenv")))) {
            DockerSandboxRunner.validateConfinedSubpath(workspaceDir, Path.of(properties.getStorage().getWorkspacesDir()));
        }
        if (POSIX_FS && isDockerMode() && workspaceDir != null && Files.isDirectory(workspaceDir)) {
            makePosixWritableForSandboxUser(workspaceDir);
        }
    }

    private void ensureMavenCacheWritable() {
        String m2 = properties.getStorage().getMavenCacheDir();
        if (POSIX_FS && isDockerMode() && m2 != null && !m2.isBlank()) {
            Path p = Path.of(m2);
            try {
                Files.createDirectories(p);
                makePosixWritableForSandboxUser(p);
            } catch (IOException ignored) {
            }
        }
    }

    private static void makePosixWritableForSandboxUser(Path root) {
        Set<PosixFilePermission> dirPerms = EnumSet.allOf(PosixFilePermission.class);
        Set<PosixFilePermission> rwPerms = EnumSet.of(
                PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_WRITE,
                PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_WRITE
        );
        try (Stream<Path> walk = Files.walk(root)) {
            walk.forEach(p -> {
                try {
                    if (Files.isSymbolicLink(p)) {
                        return;
                    }
                    if (Files.isDirectory(p)) {
                        Files.setPosixFilePermissions(p, dirPerms);
                    } else if (Files.isRegularFile(p)) {
                        Set<PosixFilePermission> existing = Files.getPosixFilePermissions(p);
                        if (existing.contains(PosixFilePermission.OWNER_EXECUTE)) {
                            Files.setPosixFilePermissions(p, dirPerms);
                        } else {
                            Files.setPosixFilePermissions(p, rwPerms);
                        }
                    }
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    private boolean isDockerMode() {
        return "docker".equalsIgnoreCase(properties.getSandbox().getMode());
    }

    private String resolveByteBuddyAgentJar() {
        String configured = properties.getSandbox().getByteBuddyAgentJar();
        if (configured != null && !configured.isBlank() && Files.isRegularFile(Path.of(configured))) {
            return configured.replace("\\", "/");
        }
        Path candidate = Path.of(System.getProperty("user.home"),
                ".m2", "repository", "net", "bytebuddy", "byte-buddy-agent", "1.15.11", "byte-buddy-agent-1.15.11.jar");
        if (Files.isRegularFile(candidate)) {
            return candidate.toString().replace("\\", "/");
        }
        return null;
    }

    private Map<String, String> resolveJavaHomeEnv() {
        String javaHome = System.getenv("JAVA_HOME");
        if (javaHome == null || javaHome.isBlank()) {
            javaHome = System.getProperty("java.home");
        }
        return javaHome != null && !javaHome.isBlank() ? Map.of("JAVA_HOME", javaHome) : Map.of();
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }
}
