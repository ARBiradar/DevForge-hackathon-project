package com.devforge.sandbox;

import com.devforge.config.DevForgeProperties;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Executes untrusted repository commands inside hardened ephemeral Docker containers (SEC-001..SEC-005).
 * Supports both direct host execution and Docker-out-of-Docker (DooD) container sharing using
 * isolated Docker volume subpaths (`volume-subpath`) or mapped host bind paths.
 */
public class DockerSandboxRunner implements SandboxRunner {
    private static final Set<String> ALLOWED_RUNTIMES = Set.of("runc", "runsc", "kata");

    public record MountSpec(String type, String source) {
        public boolean isVolume() {
            return "volume".equalsIgnoreCase(type);
        }
    }

    private final DevForgeProperties properties;
    private volatile MountSpec cachedWorkspacesMount;
    private volatile boolean workspacesMountResolved;
    private volatile MountSpec cachedM2Mount;
    private volatile boolean m2MountResolved;

    public DockerSandboxRunner(DevForgeProperties properties) {
        this.properties = properties;
    }

    @Override
    public String mode() {
        return "DOCKER_CONTAINED";
    }

    @Override
    public String imageDigest() {
        return properties.getSandbox().getJavaImage();
    }

    /**
     * Validates that {@code workspaceDir} resolves to an existing directory strictly inside {@code workspacesRoot},
     * rejecting parent traversal, symlink escapes, or mounting the root workspace directory itself.
     */
    public static String validateConfinedSubpath(Path workspaceDir, Path workspacesRoot) {
        if (workspaceDir == null || workspacesRoot == null) {
            throw new IllegalArgumentException("Workspace path and workspaces root must not be null");
        }
        try {
            Path normRoot = workspacesRoot.toAbsolutePath().normalize();
            Path realRoot = Files.exists(normRoot) ? normRoot.toRealPath() : normRoot;
            Path normWorkspace = workspaceDir.toAbsolutePath().normalize();
            if (!Files.isDirectory(normWorkspace)) {
                throw new IllegalArgumentException("Sandbox workspace directory does not exist: " + normWorkspace);
            }
            Path realWorkspace = normWorkspace.toRealPath();
            if (realWorkspace.equals(realRoot) || !realWorkspace.startsWith(realRoot)) {
                throw new IllegalArgumentException("Workspace path escapes authorized workspaces root: " + realWorkspace);
            }
            String rel = realRoot.relativize(realWorkspace).toString().replace("\\", "/");
            if (rel.isBlank() || rel.equals(".") || rel.startsWith("..") || rel.contains("/../")) {
                throw new IllegalArgumentException("Invalid confined workspace subpath: " + rel);
            }
            return rel;
        } catch (IOException ex) {
            throw new IllegalArgumentException("Failed to verify workspace confinement: " + ex.getMessage(), ex);
        }
    }

    public List<String> buildDockerArgs(SandboxCommand cmd) {
        return buildDockerArgs(cmd, "devforge-sbx-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
    }

    public List<String> buildDockerArgs(SandboxCommand cmd, String containerName) {
        if (cmd.workspaceDir() == null) {
            throw new IllegalArgumentException("Sandbox workspaceDir must not be null");
        }
        MountSpec wsMount = resolveWorkspacesMount();
        boolean enforceConfinement = wsMount != null || properties.getSandbox().isEnforceWorkspaceConfinement();

        String workspaceMountFlag;
        String workspaceMountSpec;
        if (wsMount != null) {
            Path root = Path.of(properties.getStorage().getWorkspacesDir());
            String subpath = validateConfinedSubpath(cmd.workspaceDir(), root);
            if (wsMount.isVolume()) {
                workspaceMountFlag = "--mount";
                workspaceMountSpec = "type=volume,src=" + wsMount.source() + ",dst=/workspace,volume-subpath=" + subpath;
            } else {
                workspaceMountFlag = "-v";
                String hostBase = wsMount.source().endsWith("/") ? wsMount.source().substring(0, wsMount.source().length() - 1) : wsMount.source();
                workspaceMountSpec = hostBase + "/" + subpath + ":/workspace:rw";
            }
        } else {
            if (enforceConfinement) {
                validateConfinedSubpath(cmd.workspaceDir(), Path.of(properties.getStorage().getWorkspacesDir()));
            }
            workspaceMountFlag = "-v";
            workspaceMountSpec = cmd.workspaceDir().toAbsolutePath().normalize() + ":/workspace:rw";
        }

        List<String> args = new ArrayList<>();
        args.add("docker");
        args.add("run");
        args.add("--rm");
        String runtime = properties.getSandbox().getRuntime();
        if (runtime != null && !runtime.isBlank()) {
            String trimmedRuntime = runtime.trim();
            if (!ALLOWED_RUNTIMES.contains(trimmedRuntime)) {
                throw new IllegalArgumentException("Disallowed sandbox OCI runtime: " + trimmedRuntime);
            }
            args.add("--runtime=" + trimmedRuntime);
        }
        if (containerName != null && !containerName.isBlank()) {
            args.add("--name");
            args.add(containerName);
        }
        args.add("--user");
        args.add("10001:10001");
        args.add("--read-only");
        args.add("--cap-drop=ALL");
        args.add("--security-opt=no-new-privileges:true");
        args.add("--cpus=" + properties.getSandbox().getCpuLimit());
        args.add("--memory=" + properties.getSandbox().getMemoryLimit());
        args.add("--pids-limit=" + properties.getSandbox().getPidsLimit());
        args.add("--tmpfs");
        args.add("/tmp:rw,exec,nosuid,nodev,size=1g");
        args.add("--network=" + (cmd.networkEnabled() ? "bridge" : "none"));
        args.add(workspaceMountFlag);
        args.add(workspaceMountSpec);

        appendMavenCacheMount(args, cmd.networkEnabled());

        args.add("-w");
        args.add("/workspace");
        cmd.safeEnv().forEach((k, v) -> {
            args.add("-e");
            args.add(k + "=" + v);
        });
        args.add(cmd.image());
        args.addAll(cmd.command());
        return args;
    }

    private void appendMavenCacheMount(List<String> args, boolean networkEnabled) {
        MountSpec m2Mount = resolveMavenCacheMount();
        if (m2Mount != null) {
            if (m2Mount.isVolume()) {
                args.add("--mount");
                args.add("type=volume,src=" + m2Mount.source()
                        + ",dst=/home/devforge/.m2/repository"
                        + (networkEnabled ? "" : ",readonly"));
            } else {
                args.add("-v");
                args.add(m2Mount.source() + ":/home/devforge/.m2/repository:" + (networkEnabled ? "rw" : "ro"));
            }
            return;
        }
        String m2Cache = properties.getStorage().getMavenCacheDir();
        if (m2Cache != null && !m2Cache.isBlank()) {
            args.add("-v");
            args.add(Path.of(m2Cache).toAbsolutePath().normalize()
                    + ":/home/devforge/.m2/repository:" + (networkEnabled ? "rw" : "ro"));
        }
    }

    @Override
    public SandboxResult execute(SandboxCommand command) {
        String containerName = "devforge-sbx-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        List<String> dockerArgs = buildDockerArgs(command, containerName);
        ProcessBuilder pb = new ProcessBuilder(dockerArgs);
        return SandboxProcessHelper.runProcess(
                pb,
                command.timeoutSeconds(),
                mode(),
                command.image() != null && !command.image().isBlank() ? command.image() : imageDigest(),
                "Docker execution error",
                () -> forceRemoveContainer(containerName)
        );
    }

    private MountSpec resolveWorkspacesMount() {
        String configured = properties.getStorage().getDockerWorkspacesVolume();
        if (configured != null && !configured.isBlank()) {
            return new MountSpec("volume", configured.trim());
        }
        if (!workspacesMountResolved) {
            synchronized (this) {
                if (!workspacesMountResolved) {
                    cachedWorkspacesMount = inspectSelfMount(properties.getStorage().getWorkspacesDir()).orElse(null);
                    workspacesMountResolved = true;
                }
            }
        }
        return cachedWorkspacesMount;
    }

    private MountSpec resolveMavenCacheMount() {
        String configured = properties.getStorage().getDockerMavenCacheVolume();
        if (configured != null && !configured.isBlank()) {
            return new MountSpec("volume", configured.trim());
        }
        String m2Dir = properties.getStorage().getMavenCacheDir();
        if (m2Dir == null || m2Dir.isBlank()) {
            return null;
        }
        if (!m2MountResolved) {
            synchronized (this) {
                if (!m2MountResolved) {
                    cachedM2Mount = inspectSelfMount(m2Dir).orElse(null);
                    m2MountResolved = true;
                }
            }
        }
        return cachedM2Mount;
    }

    static Optional<MountSpec> inspectSelfMount(String containerDestination) {
        if (containerDestination == null || containerDestination.isBlank()) {
            return Optional.empty();
        }
        String dockerHost = System.getenv("DOCKER_HOST");
        boolean hasDockerTransport = Files.exists(Path.of("/var/run/docker.sock"))
                || (dockerHost != null && !dockerHost.isBlank());
        if (!Files.exists(Path.of("/.dockerenv")) || !hasDockerTransport) {
            return Optional.empty();
        }
        String selfId = resolveSelfContainerId();
        if (selfId == null || selfId.isBlank()) {
            return Optional.empty();
        }
        String normalizedDest = Path.of(containerDestination).toAbsolutePath().normalize().toString().replace("\\", "/");
        String format = "{{range .Mounts}}{{if eq .Destination \"" + normalizedDest + "\"}}{{.Type}}|{{.Name}}|{{.Source}}{{end}}{{end}}";
        try {
            Process proc = new ProcessBuilder("docker", "inspect", selfId, "--format", format)
                    .redirectErrorStream(true)
                    .start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line.trim());
                }
            }
            if (!proc.waitFor(5, TimeUnit.SECONDS) || proc.exitValue() != 0) {
                return Optional.empty();
            }
            String out = sb.toString().trim();
            if (out.isEmpty()) {
                return Optional.empty();
            }
            String[] parts = out.split("\\|", -1);
            if (parts.length < 3) {
                return Optional.empty();
            }
            String type = parts[0].trim();
            String name = parts[1].trim();
            String source = parts[2].trim();
            if ("volume".equalsIgnoreCase(type) && !name.isEmpty()) {
                return Optional.of(new MountSpec("volume", name));
            }
            if ("bind".equalsIgnoreCase(type) && !source.isEmpty()) {
                return Optional.of(new MountSpec("bind", source));
            }
        } catch (Exception ignored) {
        }
        return Optional.empty();
    }

    private static String resolveSelfContainerId() {
        String hostname = System.getenv("HOSTNAME");
        if (hostname != null && !hostname.isBlank()) {
            return hostname.trim();
        }
        try {
            Path p = Path.of("/etc/hostname");
            if (Files.isRegularFile(p)) {
                return Files.readString(p, StandardCharsets.UTF_8).trim();
            }
        } catch (IOException ignored) {
        }
        return null;
    }

    private static void forceRemoveContainer(String containerName) {
        try {
            Process p = new ProcessBuilder("docker", "rm", "-f", containerName)
                    .redirectErrorStream(true)
                    .start();
            p.waitFor(5, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }
}
