package com.devforge.pipeline;

import com.devforge.adapter.LanguageAdapter;
import com.devforge.adapter.LanguageAdapterRegistry;
import com.devforge.config.DevForgeProperties;
import com.devforge.domain.*;
import com.devforge.ingestion.RepoIngestionService;
import com.devforge.repository.*;
import com.devforge.security.AuditService;
import com.devforge.security.OwnershipAuthorizationService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Publishes validated challenge packages (FR-045, FR-060..FR-062) and executes reproducible verification (FR-052).
 */
@Service
public class ChallengePackageService {
    private final ChallengeTaskRepository taskRepository;
    private final PipelineRunRepository runRepository;
    private final RepositoryEntityRepository repoRepository;
    private final SolutionRepository solutionRepository;
    private final TestSuiteRepository testSuiteRepository;
    private final ValidationReportRepository reportRepository;
    private final ChallengePackageRepository packageRepository;
    private final ValidationService validationService;
    private final LanguageAdapterRegistry adapterRegistry;
    private final ObjectMapper objectMapper;
    private final DevForgeProperties properties;
    private final AuditService auditService;
    private final OwnershipAuthorizationService authz;

    public ChallengePackageService(
            ChallengeTaskRepository taskRepository,
            PipelineRunRepository runRepository,
            RepositoryEntityRepository repoRepository,
            SolutionRepository solutionRepository,
            TestSuiteRepository testSuiteRepository,
            ValidationReportRepository reportRepository,
            ChallengePackageRepository packageRepository,
            ValidationService validationService,
            LanguageAdapterRegistry adapterRegistry,
            ObjectMapper objectMapper,
            DevForgeProperties properties,
            AuditService auditService,
            OwnershipAuthorizationService authz
    ) {
        this.taskRepository = taskRepository;
        this.runRepository = runRepository;
        this.repoRepository = repoRepository;
        this.solutionRepository = solutionRepository;
        this.testSuiteRepository = testSuiteRepository;
        this.reportRepository = reportRepository;
        this.packageRepository = packageRepository;
        this.validationService = validationService;
        this.adapterRegistry = adapterRegistry;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.auditService = auditService;
        this.authz = authz;
    }

    @Transactional
    public ChallengePackageEntity publishTask(UUID taskId, String actor) {
        ChallengeTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new IllegalArgumentException("Task not found: " + taskId));
        authz.assertTaskServiceAccess(task, actor);
        ValidationReportEntity report = reportRepository.findTopByTaskIdOrderByCreatedAtDesc(taskId)
                .orElseThrow(() -> new IllegalStateException("Cannot publish task without validation report (FR-045)"));

        if (!report.isOverallPassed() || !report.isBaselineFailed() || !report.isReferencePassed()
                || !report.isRegressionPassed() || !report.isDeterministicPassed()) {
            throw new IllegalStateException("Publish blocked by FR-045 validation gate: not all Must checks passed");
        }

        PipelineRun run = runRepository.findById(task.getRunId()).orElseThrow();
        RepositoryEntity repo = repoRepository.findById(run.getRepositoryId()).orElseThrow();
        SolutionEntity solution = solutionRepository.findByTaskId(taskId).orElseThrow();
        TestSuiteEntity testSuite = testSuiteRepository.findByTaskId(taskId).orElseThrow();

        if (!solution.isExistingTestsUntouched()) {
            throw new IllegalStateException("Publish blocked: existing test files were modified (FR-024)");
        }

        Path pkgDir = Path.of(properties.getStorage().getRootDir(), "packages", task.getId().toString())
                .toAbsolutePath().normalize();
        try {
            Files.createDirectories(pkgDir);
            Files.createDirectories(pkgDir.resolve("public-tests"));
            Files.createDirectories(pkgDir.resolve("hidden-tests"));

            Map<String, Object> taskJsonMap = new LinkedHashMap<>();
            taskJsonMap.put("id", task.getExternalTaskId());
            taskJsonMap.put("uuid", task.getId());
            taskJsonMap.put("title", task.getTitle());
            taskJsonMap.put("type", task.getTaskType());
            taskJsonMap.put("difficulty", task.getDifficultyLabel());
            taskJsonMap.put("difficultyScore", task.getDifficultyScore());
            taskJsonMap.put("difficultyComponents", objectMapper.readTree(task.getDifficultyComponentsJson()));
            taskJsonMap.put("description", task.getDescription());
            taskJsonMap.put("requirements", objectMapper.readTree(task.getRequirementsJson()));
            taskJsonMap.put("acceptanceCriteria", objectMapper.readTree(task.getAcceptanceCriteriaJson()));
            taskJsonMap.put("affectedFiles", objectMapper.readTree(task.getAffectedFilesJson()));
            taskJsonMap.put("hints", objectMapper.readTree(task.getHintsJson() == null ? "[]" : task.getHintsJson()));
            String taskJson = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(taskJsonMap);
            Files.writeString(pkgDir.resolve("task.json"), taskJson);

            String requirementsMd = renderRequirementsMarkdown(task, repo, testSuite);
            Files.writeString(pkgDir.resolve("requirements.md"), requirementsMd);
            Files.writeString(pkgDir.resolve("reference-solution.patch"), solution.getPatchDiff());
            Files.writeString(pkgDir.resolve("validation-report.json"), report.getReportJson());

            Path pubRoot = pkgDir.resolve("public-tests").normalize();
            List<TestGeneratorService.GeneratedTestFile> pubFiles = objectMapper.readValue(
                    testSuite.getPublicTestsJson(), new TypeReference<>() {});
            for (var f : pubFiles) {
                Path p = pubRoot.resolve(f.path()).normalize();
                if (!p.startsWith(pubRoot)) {
                    throw new IllegalArgumentException("Unsafe public test file path rejected: " + f.path());
                }
                Files.createDirectories(p.getParent());
                Files.writeString(p, f.content());
            }

            Path hidRoot = pkgDir.resolve("hidden-tests").normalize();
            List<TestGeneratorService.GeneratedTestFile> hidFiles = objectMapper.readValue(
                    testSuite.getHiddenTestsJson(), new TypeReference<>() {});
            for (var f : hidFiles) {
                Path p = hidRoot.resolve(f.path()).normalize();
                if (!p.startsWith(hidRoot)) {
                    throw new IllegalArgumentException("Unsafe hidden test file path rejected: " + f.path());
                }
                Files.createDirectories(p.getParent());
                Files.writeString(p, f.content());
            }

            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("schemaVersion", "devforge.package.v1");
            metadata.put("taskId", task.getId());
            metadata.put("externalTaskId", task.getExternalTaskId());
            metadata.put("repositoryUrl", repo.getSourceUrl());
            metadata.put("commitHash", repo.getCommitHash());
            metadata.put("language", repo.getLanguage());
            metadata.put("licenseSpdx", repo.getLicenseSpdx());
            metadata.put("llmProvider", run.getLlmProvider());
            metadata.put("llmModel", run.getLlmModel());
            metadata.put("promptVersionTask", task.getPromptVersion());
            metadata.put("promptVersionSolution", solution.getPromptVersion());
            metadata.put("promptVersionTests", testSuite.getPromptVersion());
            metadata.put("sandboxMode", report.getSandboxMode());
            metadata.put("sandboxImageDigest", report.getSandboxImageDigest());
            metadata.put("workerSchemaVersion", run.getWorkerSchemaVersion());
            metadata.put("runCommand", testSuite.getRunCommand());
            String metadataJson = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(metadata);
            Files.writeString(pkgDir.resolve("metadata.json"), metadataJson);

            Path fullZip = pkgDir.resolve("challenge-full.zip");
            Path publicZip = pkgDir.resolve("challenge-public.zip");
            buildFullZip(pkgDir, fullZip);
            buildPublicOnlyZip(pkgDir, repo, pubFiles, publicZip);
            verifyPublicZipClean(publicZip);

            String sha256 = RepoIngestionService.sha256Hex(taskJson + metadataJson + solution.getPatchDiff());
            ChallengePackageEntity pkg = packageRepository.findByTaskId(taskId).orElseGet(ChallengePackageEntity::new);
            pkg.setTaskId(taskId);
            pkg.setPackageDir(pkgDir.toString());
            pkg.setFullZipPath(fullZip.toString());
            pkg.setPublicZipPath(publicZip.toString());
            pkg.setManifestSha256(sha256);
            ChallengePackageEntity saved = packageRepository.save(pkg);

            task.setState("PUBLISHED");
            taskRepository.save(task);
            auditService.record(actor, "TASK_PUBLISHED", "CHALLENGE_PACKAGE", saved.getId().toString(),
                    objectMapper.writeValueAsString(Map.of("taskId", taskId.toString(), "sha256", sha256)));
            return saved;
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to build challenge package: " + ex.getMessage(), ex);
        }
    }

    public ValidationReportEntity reproduce(UUID taskId, String actor) {
        ChallengeTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new IllegalArgumentException("Task not found: " + taskId));
        authz.assertTaskServiceAccess(task, actor);
        PipelineRun run = runRepository.findById(task.getRunId()).orElseThrow();
        RepositoryEntity repo = repoRepository.findById(run.getRepositoryId()).orElseThrow();
        SolutionEntity solution = solutionRepository.findByTaskId(taskId)
                .orElseThrow(() -> new IllegalStateException("Solution missing for task: " + taskId));
        TestSuiteEntity suite = testSuiteRepository.findByTaskId(taskId)
                .orElseThrow(() -> new IllegalStateException("Test suite missing for task: " + taskId));

        double originalMutationThreshold = 70.0;
        try {
            if (run.getConfigJson() != null && !run.getConfigJson().isBlank()) {
                var cfg = objectMapper.readValue(run.getConfigJson(), PipelineOrchestratorService.RunConfig.class);
                originalMutationThreshold = cfg.mutationThreshold();
            }
        } catch (Exception ignored) {
        }

        LanguageAdapter adapter = adapterRegistry.resolveForRepo(Path.of(repo.getLocalClonePath()));
        ValidationReportEntity report = validationService.validateTask(
                run.getId(), repo, task, solution, suite, adapter, originalMutationThreshold);
        if (report.isOverallPassed() && packageRepository.findByTaskId(taskId).isPresent()) {
            task.setState("PUBLISHED");
            taskRepository.save(task);
        }
        String reproDetails = "{\"overallPassed\":" + report.isOverallPassed() + "}";
        try {
            reproDetails = objectMapper.writeValueAsString(Map.of("overallPassed", report.isOverallPassed()));
        } catch (Exception ignored) {
        }
        auditService.record(actor, "PACKAGE_REPRODUCED", "CHALLENGE_TASK", taskId.toString(), reproDetails);
        return report;
    }

    private void buildFullZip(Path pkgDir, Path zipOut) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipOut))) {
            try (var stream = Files.walk(pkgDir)) {
                for (Path p : stream.filter(Files::isRegularFile).toList()) {
                    if (p.getFileName().toString().endsWith(".zip")) continue;
                    String entryName = pkgDir.relativize(p).toString().replace("\\", "/");
                    zos.putNextEntry(new ZipEntry(entryName));
                    zos.write(Files.readAllBytes(p));
                    zos.closeEntry();
                }
            }
        }
    }

    private void buildPublicOnlyZip(
            Path pkgDir,
            RepositoryEntity repo,
            List<TestGeneratorService.GeneratedTestFile> publicTests,
            Path publicZipOut
    ) throws IOException {
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(publicZipOut))) {
            addZipEntry(zos, "requirements.md", Files.readAllBytes(pkgDir.resolve("requirements.md")));
            addZipEntry(zos, "task.json", Files.readAllBytes(pkgDir.resolve("task.json")));
            addZipEntry(zos, "starting-repo.json", objectMapper.writeValueAsBytes(
                    Map.of("sourceUrl", repo.getSourceUrl(), "commitHash", repo.getCommitHash())));
            // Include build file needed to run public tests (A4 FR-062)
            Path repoRoot = Path.of(repo.getLocalClonePath());
            for (String buildFile : List.of("pom.xml", "pytest.ini", "pyproject.toml", "requirements.txt")) {
                Path bf = repoRoot.resolve(buildFile);
                if (Files.isRegularFile(bf)) {
                    addZipEntry(zos, buildFile, Files.readAllBytes(bf));
                }
            }
            for (var tf : publicTests) {
                addZipEntry(zos, tf.path(), tf.content().getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    /**
     * Automated check verifying public-only export never leaks hidden tests or reference patches (FR-062).
     */
    public void verifyPublicZipClean(Path publicZip) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(publicZip))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName().toLowerCase();
                if (name.contains("hidden") || name.endsWith(".patch") || name.contains("reference-solution")) {
                    throw new IllegalStateException("Security violation: public export leaked restricted file: " + entry.getName());
                }
                zis.closeEntry();
            }
        }
    }

    private static void addZipEntry(ZipOutputStream zos, String name, byte[] bytes) throws IOException {
        zos.putNextEntry(new ZipEntry(name.replace("\\", "/")));
        zos.write(bytes);
        zos.closeEntry();
    }

    private String renderRequirementsMarkdown(ChallengeTask task, RepositoryEntity repo, TestSuiteEntity suite) throws Exception {
        List<String> reqs = objectMapper.readValue(task.getRequirementsJson(), new TypeReference<>() {});
        List<String> criteria = objectMapper.readValue(task.getAcceptanceCriteriaJson(), new TypeReference<>() {});
        StringBuilder sb = new StringBuilder();
        sb.append("# ").append(task.getTitle()).append("\n\n")
                .append("- **Task ID:** ").append(task.getExternalTaskId()).append("\n")
                .append("- **Type:** ").append(task.getTaskType()).append("\n")
                .append("- **Difficulty:** ").append(task.getDifficultyLabel())
                .append(" (score: ").append(task.getDifficultyScore()).append("/100)\n")
                .append("- **Repository:** ").append(repo.getName()).append(" (`").append(repo.getCommitHash()).append("`)\n")
                .append("- **Run Command:** `").append(suite.getRunCommand()).append("`\n\n")
                .append("## Description\n\n").append(task.getDescription()).append("\n\n")
                .append("## Requirements\n\n");
        for (String r : reqs) sb.append("- ").append(r).append("\n");
        sb.append("\n## Acceptance Criteria\n\n");
        for (String c : criteria) sb.append("- ").append(c).append("\n");
        return sb.toString();
    }
}
