package com.devforge.adapter;

import com.devforge.config.DevForgeProperties;
import com.devforge.sandbox.SandboxResult;
import com.devforge.sandbox.SandboxService;
import com.devforge.security.SecretRedactor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Delegates Python/pytest operations to the containerized Python FastAPI Worker over versioned REST/JSON (ARC-002..ARC-005).
 */
@Component
public class PythonWorkerAdapter implements LanguageAdapter {
    public static final String CONTRACT_VERSION = "worker.v1";
    private static final Pattern PYTEST_PASSED = Pattern.compile("(\\d+)\\s+passed");
    private static final Pattern PYTEST_FAILED = Pattern.compile("(\\d+)\\s+(?:failed|error)");

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final DevForgeProperties properties;
    private final SandboxService sandboxService;

    public PythonWorkerAdapter(DevForgeProperties properties, ObjectMapper objectMapper) {
        this(properties, objectMapper, null);
    }

    @Autowired
    public PythonWorkerAdapter(DevForgeProperties properties, ObjectMapper objectMapper, SandboxService sandboxService) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.sandboxService = sandboxService;
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofSeconds(5));
        rf.setReadTimeout(Duration.ofSeconds(Math.max(5, properties.getPythonWorker().getTimeoutSeconds())));
        this.restClient = RestClient.builder()
                .baseUrl(properties.getPythonWorker().getBaseUrl())
                .requestFactory(rf)
                .build();
    }

    @Override
    public String language() {
        return "python";
    }

    @Override
    public boolean supports(Path repoRoot) {
        if (Files.isRegularFile(repoRoot.resolve("pom.xml")) || Files.isRegularFile(repoRoot.resolve("backend/pom.xml"))) {
            return false;
        }
        if (Files.isRegularFile(repoRoot.resolve("pyproject.toml")) || Files.isRegularFile(repoRoot.resolve("requirements.txt"))) {
            return true;
        }
        try (var stream = Files.walk(repoRoot, 3)) {
            return stream.anyMatch(p -> p.toString().endsWith(".py"));
        } catch (Exception ex) {
            return false;
        }
    }

    @Override
    public DetectionResult detect(Path repoRoot) {
        JsonNode node = post("/worker/v1/detect", Map.of("repo_path", repoRoot.toAbsolutePath().toString()));
        List<String> deps = new ArrayList<>();
        node.path("dependencies").forEach(d -> deps.add(d.asText()));
        return new DetectionResult(
                node.path("language").asText("python"),
                node.path("framework").isNull() ? null : node.path("framework").asText(),
                node.path("build_tool").asText("pip/pytest"),
                node.path("runtime_version").asText("3.12"),
                node.path("test_framework").asText("pytest"),
                deps
        );
    }

    @Override
    public void prepareDependencies(Path repoRoot) {
        // Python worker runs against pre-installed pinned virtualenv in sandbox
    }

    @Override
    public TestExecutionResult build(Path repoRoot) {
        return runTests(repoRoot);
    }

    @Override
    public TestExecutionResult runTests(Path repoRoot) {
        if (sandboxService != null && "docker".equalsIgnoreCase(properties.getSandbox().getMode())) {
            SandboxResult res = sandboxService.runPythonTestOffline(repoRoot, properties.getSandbox().getTimeoutSeconds());
            String output = res.output() == null ? "" : res.output();
            int passed = parsePytestCount(PYTEST_PASSED, output);
            int failed = parsePytestCount(PYTEST_FAILED, output);
            boolean success = res.isSuccess() && passed > 0 && failed == 0;
            if (!success && failed == 0) {
                failed = 1;
            }
            return new TestExecutionResult(
                    success,
                    passed,
                    failed,
                    res.durationMs(),
                    output,
                    res.sandboxMode(),
                    res.imageDigest(),
                    "python -m pytest -q"
            );
        }
        try {
            JsonNode node = post("/worker/v1/test", Map.of(
                    "repo_path", repoRoot.toAbsolutePath().toString(),
                    "timeout_seconds", properties.getPythonWorker().getTimeoutSeconds()
            ));
            return new TestExecutionResult(
                    node.path("success").asBoolean(false),
                    node.path("passed_count").asInt(0),
                    node.path("failed_count").asInt(0),
                    node.path("duration_ms").asLong(0),
                    node.path("output").asText(""),
                    "PYTHON_WORKER_SANDBOX",
                    properties.getSandbox().getPythonImage(),
                    "pytest -q"
            );
        } catch (Exception ex) {
            return new TestExecutionResult(false, 0, 1, 0,
                    "WORKER_UNAVAILABLE: " + ex.getMessage(),
                    "PYTHON_WORKER_UNAVAILABLE", properties.getSandbox().getPythonImage(), "pytest -q");
        }
    }

    private static int parsePytestCount(Pattern pattern, String output) {
        Matcher m = pattern.matcher(output);
        int sum = 0;
        while (m.find()) {
            sum += Integer.parseInt(m.group(1));
        }
        return sum;
    }

    @Override
    public CoverageResult collectCoverage(Path repoRoot) {
        CodeMapResult map = listCodeUnits(repoRoot);
        return new CoverageResult(Math.round(map.parseCoverageRatio() * 10000.0) / 100.0, "python-worker-ast");
    }

    @Override
    public MutationResult runMutationTests(Path repoRoot, List<String> targetFiles) {
        JsonNode node = post("/worker/v1/mutate", Map.of(
                "repo_path", repoRoot.toAbsolutePath().toString(),
                "target_files", targetFiles
        ));
        return new MutationResult(
                node.path("total_mutants").asInt(0),
                node.path("killed_mutants").asInt(0),
                node.path("survived_mutants").asInt(0),
                node.path("mutation_score").asDouble(0.0),
                "python-worker-ast-mutator"
        );
    }

    @Override
    public CodeMapResult listCodeUnits(Path repoRoot) {
        JsonNode node = post("/worker/v1/analyze", Map.of("repo_path", repoRoot.toAbsolutePath().toString()));
        List<CodeUnit> units = new ArrayList<>();
        for (JsonNode u : node.path("units")) {
            List<String> methods = new ArrayList<>();
            u.path("functions").forEach(f -> methods.add(f.asText()));
            List<String> imports = new ArrayList<>();
            u.path("imports").forEach(i -> imports.add(i.asText()));
            units.add(new CodeUnit(
                    u.path("file_path").asText(),
                    u.path("module_name").asText(),
                    u.path("classes").size() > 0 ? u.path("classes").get(0).asText() : "module",
                    "MODULE",
                    List.of(),
                    methods,
                    imports,
                    u.path("line_count").asInt(0)
            ));
        }
        return new CodeMapResult(
                node.path("total_python_files").asInt(0),
                node.path("parsed_files").asInt(0),
                node.path("coverage_ratio").asDouble(0.0),
                node.path("total_lines").asInt(0),
                units
        );
    }

    @Override
    public String schemaVersion() {
        return CONTRACT_VERSION;
    }

    public JsonNode computeSimilarityRemote(List<Map<String, Object>> tasks, double threshold) {
        return post("/worker/v1/similarity", Map.of("tasks", tasks, "threshold", threshold));
    }

    public boolean isWorkerHealthy() {
        try {
            String resp = restClient.get().uri("/health").retrieve().body(String.class);
            return resp != null && resp.contains("UP");
        } catch (Exception ex) {
            return false;
        }
    }

    private JsonNode post(String path, Object body) {
        try {
            var spec = restClient.post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON);
            String workerSecret = properties.getPythonWorker().getSharedSecret();
            if (workerSecret != null && !workerSecret.isBlank()) {
                spec = spec.header("X-DevForge-Worker-Token", workerSecret.trim());
            }
            String raw = spec
                    .body(body)
                    .retrieve()
                    .body(String.class);
            return objectMapper.readTree(raw);
        } catch (Exception ex) {
            throw new IllegalStateException("Python worker unavailable or returned error on " + path + ": " + SecretRedactor.redact(ex.getMessage()), ex);
        }
    }
}
