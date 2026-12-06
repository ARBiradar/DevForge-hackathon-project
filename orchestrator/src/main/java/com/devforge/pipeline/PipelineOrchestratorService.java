package com.devforge.pipeline;

import com.devforge.adapter.LanguageAdapter;
import com.devforge.adapter.LanguageAdapterRegistry;
import com.devforge.ai.RunBudgetService;
import com.devforge.config.DevForgeProperties;
import com.devforge.domain.*;
import com.devforge.ingestion.RepoIngestionService;
import com.devforge.repository.*;
import com.devforge.sandbox.SandboxService;
import com.devforge.security.AuditService;
import com.devforge.security.OwnershipAuthorizationService;
import com.devforge.security.SecretRedactor;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

@Service
public class PipelineOrchestratorService {
    public record RunConfig(
            int taskCount,
            List<String> taskTypes,
            BigDecimal budgetCapUsd,
            int maxRepairAttempts,
            double mutationThreshold,
            double similarityThreshold,
            boolean requireHumanReview
    ) {
        public static RunConfig defaults() {
            return new RunConfig(4, List.of("FEATURE", "BUG_FIX", "CODE_IMPROVEMENT"),
                    new BigDecimal("5.00"), 3, 70.0, 0.80, false);
        }
    }

    private final RepositoryEntityRepository repoRepository;
    private final PipelineRunRepository runRepository;
    private final ChallengeTaskRepository taskRepository;
    private final SolutionRepository solutionRepository;
    private final TestSuiteRepository testSuiteRepository;
    private final LanguageAdapterRegistry adapterRegistry;
    private final SandboxService sandboxService;
    private final TaskGeneratorService taskGenerator;
    private final SolutionAgentService solutionAgent;
    private final TestGeneratorService testGenerator;
    private final ValidationService validationService;
    private final ChallengePackageService packageService;
    private final ObjectMapper objectMapper;
    private final DevForgeProperties properties;
    private final AuditService auditService;
    private final OwnershipAuthorizationService authz;

    private final ExecutorService runExecutor = Executors.newFixedThreadPool(2);
    private final ExecutorService taskExecutor = Executors.newFixedThreadPool(3);
    private final ConcurrentMap<UUID, Object> activeRunLocks = new ConcurrentHashMap<>();

    @PreDestroy
    public void shutdownExecutors() {
        runExecutor.shutdownNow();
        taskExecutor.shutdownNow();
    }

    public PipelineOrchestratorService(
            RepositoryEntityRepository repoRepository,
            PipelineRunRepository runRepository,
            ChallengeTaskRepository taskRepository,
            SolutionRepository solutionRepository,
            TestSuiteRepository testSuiteRepository,
            LanguageAdapterRegistry adapterRegistry,
            SandboxService sandboxService,
            TaskGeneratorService taskGenerator,
            SolutionAgentService solutionAgent,
            TestGeneratorService testGenerator,
            ValidationService validationService,
            ChallengePackageService packageService,
            ObjectMapper objectMapper,
            DevForgeProperties properties,
            AuditService auditService,
            OwnershipAuthorizationService authz
    ) {
        this.repoRepository = repoRepository;
        this.runRepository = runRepository;
        this.taskRepository = taskRepository;
        this.solutionRepository = solutionRepository;
        this.testSuiteRepository = testSuiteRepository;
        this.adapterRegistry = adapterRegistry;
        this.sandboxService = sandboxService;
        this.taskGenerator = taskGenerator;
        this.solutionAgent = solutionAgent;
        this.testGenerator = testGenerator;
        this.validationService = validationService;
        this.packageService = packageService;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.auditService = auditService;
        this.authz = authz;
    }

    public RepositoryEntity analyzeRepository(UUID repoId, String actor) {
        RepositoryEntity repo = repoRepository.findById(repoId)
                .orElseThrow(() -> new IllegalArgumentException("Repository not found: " + repoId));
        authz.assertRepositoryAccess(repo, actor);
        if ("REJECTED".equals(repo.getStatus())) {
            return repo;
        }
        Path repoRoot = Path.of(repo.getLocalClonePath()).toAbsolutePath().normalize();
        try {
            LanguageAdapter adapter = adapterRegistry.resolveForRepo(repoRoot);
            LanguageAdapter.DetectionResult det = adapter.detect(repoRoot);
            repo.setLanguage(det.language());
            repo.setFramework(det.framework());
            repo.setBuildTool(det.buildTool());
            repo.setRuntimeVersion(det.runtimeVersion());

            adapter.prepareDependencies(repoRoot);
            LanguageAdapter.CodeMapResult codeMap = adapter.listCodeUnits(repoRoot);
            LanguageAdapter.CoverageResult coverage = adapter.collectCoverage(repoRoot);
            LanguageAdapter.TestExecutionResult baseline = adapter.runTests(repoRoot);

            repo.setBaselinePassed(baseline.passedCount());
            repo.setBaselineFailed(baseline.failedCount());
            repo.setCoveragePercent(coverage.lineCoveragePercent());
            repo.setCodeMapJson(objectMapper.writeValueAsString(codeMap));
            repo.setAnalysisJson(objectMapper.writeValueAsString(Map.of(
                    "detection", det,
                    "baseline", baseline,
                    "coverage", coverage,
                    "schemaVersion", adapter.schemaVersion()
            )));

            if (!baseline.success() || baseline.passedCount() == 0) {
                repo.setStatus("REJECTED");
                repo.setRejectionReason(baseline.passedCount() == 0
                        ? "Repository has no passing tests (" + SecretRedactor.redact(truncate(baseline.output(), 300)) + ")"
                        : "Baseline tests failed (" + baseline.failedCount() + " failed): " + SecretRedactor.redact(truncate(baseline.output(), 400)));
            } else {
                repo.setStatus("ANALYZED");
                repo.setRejectionReason(null);
            }
        } catch (Exception ex) {
            repo.setStatus("REJECTED");
            repo.setRejectionReason(SecretRedactor.redact(ex.getMessage()));
        }
        RepositoryEntity saved = repoRepository.save(repo);
        String analyzeDetails = "{\"status\":\"" + saved.getStatus() + "\"}";
        try {
            analyzeDetails = objectMapper.writeValueAsString(Map.of("status", saved.getStatus()));
        } catch (Exception ignored) {
        }
        auditService.record(actor, "REPO_ANALYZED", "REPOSITORY", saved.getId().toString(), analyzeDetails);
        return saved;
    }

    public PipelineRun startRunAsync(UUID repoId, RunConfig config, String actor) {
        PipelineRun run = createRunRecord(repoId, config, actor, null);
        runExecutor.submit(() -> executeRunInternal(run.getId(), config, actor));
        return run;
    }

    public PipelineRun runPipelineSync(UUID repoId, RunConfig config, String actor, UUID benchmarkSuiteId) {
        PipelineRun run = createRunRecord(repoId, config, actor, benchmarkSuiteId);
        return executeRunInternal(run.getId(), config, actor);
    }

    public PipelineRun resumeRun(UUID runId, String actor) {
        PipelineRun run = runRepository.findById(runId)
                .orElseThrow(() -> new IllegalArgumentException("Run not found: " + runId));
        authz.assertRunServiceAccess(run, actor);
        if ("COMPLETED".equals(run.getStatus())) {
            throw new IllegalStateException("Run is already COMPLETED and cannot be resumed: " + runId);
        }
        if ("RUNNING".equals(run.getStatus()) && activeRunLocks.containsKey(runId)) {
            throw new IllegalStateException("Run is currently executing and cannot be resumed concurrently: " + runId);
        }
        RunConfig config;
        try {
            config = objectMapper.readValue(run.getConfigJson(), RunConfig.class);
        } catch (Exception ex) {
            config = RunConfig.defaults();
        }
        return executeRunInternal(run.getId(), config, actor);
    }

    private PipelineRun createRunRecord(UUID repoId, RunConfig config, String actor, UUID benchmarkSuiteId) {
        RepositoryEntity repo = repoRepository.findById(repoId)
                .orElseThrow(() -> new IllegalArgumentException("Repository not found: " + repoId));
        authz.assertRepositoryAccess(repo, actor);
        if (!"ANALYZED".equals(repo.getStatus())) {
            repo = analyzeRepository(repoId, actor);
            if (!"ANALYZED".equals(repo.getStatus())) {
                throw new IllegalStateException("Repository failed baseline check and cannot run pipeline: " + repo.getRejectionReason());
            }
        }
        RunConfig effective = config == null ? RunConfig.defaults() : config;
        PipelineRun run = new PipelineRun();
        run.setRepositoryId(repo.getId());
        run.setBenchmarkSuiteId(benchmarkSuiteId);
        run.setInitiatedBy(actor == null ? "system" : actor);
        run.setStatus("RUNNING");
        run.setCurrentStep("INITIALIZING");
        run.setLlmProvider(properties.getAi().getProvider());
        run.setLlmModel(properties.getAi().resolveEffectiveModel());
        run.setSandboxMode(sandboxService.activeRunner().mode());
        run.setSandboxImageDigest(sandboxService.activeRunner().imageDigest());
        LanguageAdapter adapter = adapterRegistry.resolveForRepo(Path.of(repo.getLocalClonePath()));
        run.setWorkerSchemaVersion(adapter.schemaVersion());
        run.setBudgetCapUsd(effective.budgetCapUsd() != null ? effective.budgetCapUsd() : properties.getAi().getDefaultBudgetCapUsd());
        run.setRequestedTasks(Math.max(1, effective.taskCount()));
        try {
            run.setConfigJson(objectMapper.writeValueAsString(effective));
        } catch (Exception ignored) {
            run.setConfigJson("{}");
        }
        return runRepository.save(run);
    }

    private PipelineRun executeRunInternal(UUID runId, RunConfig config, String actor) {
        Object lock = new Object();
        if (activeRunLocks.putIfAbsent(runId, lock) != null) {
            throw new IllegalStateException("Pipeline run is already executing: " + runId);
        }
        try {
            PipelineRun run = runRepository.findById(runId).orElseThrow();
            RepositoryEntity repo = repoRepository.findById(run.getRepositoryId()).orElseThrow();
            Path repoRoot = Path.of(repo.getLocalClonePath()).toAbsolutePath().normalize();
            LanguageAdapter adapter = adapterRegistry.resolveForRepo(repoRoot);

            try {
                LanguageAdapter.CodeMapResult codeMap = objectMapper.readValue(repo.getCodeMapJson(), LanguageAdapter.CodeMapResult.class);
                List<ChallengeTask> tasks = taskRepository.findByRunIdOrderByCreatedAtAsc(runId);

                if (tasks.isEmpty()) {
                    updateRunStep(runId, "RUNNING", "GENERATING", "Step 1/4: Generating " + config.taskCount() + " grounded candidate tasks...");
                    tasks = taskGenerator.generateBatch(
                            run, repo, codeMap, config.taskCount(),
                            config.taskTypes(), config.similarityThreshold(), config.requireHumanReview()
                    );
                    appendLog(runId, "Generated " + tasks.size() + " tasks (non-rejected: "
                            + tasks.stream().filter(t -> !"REJECTED".equals(t.getState())).count() + ")");
                }

                List<ChallengeTask> runnableTasks = tasks.stream()
                        .filter(t -> !"REJECTED".equals(t.getState()) && !"PUBLISHED".equals(t.getState()) && !"AWAITING_APPROVAL".equals(t.getState()))
                        .toList();

                if (config.requireHumanReview() && runnableTasks.isEmpty()
                        && tasks.stream().anyMatch(t -> "AWAITING_APPROVAL".equals(t.getState()))) {
                    updateRunStep(runId, "AWAITING_APPROVAL", "HUMAN_REVIEW",
                            "Paused at human review checkpoint (AI-006). Approve tasks to continue.");
                    return runRepository.findById(runId).orElseThrow();
                }

                updateRunStep(runId, "RUNNING", "SOLVING_TESTING_VALIDATING",
                        "Step 2-4: Processing " + runnableTasks.size() + " tasks in parallel isolated workspaces...");

                List<CompletableFuture<Void>> futures = runnableTasks.stream()
                        .map(task -> CompletableFuture.runAsync(() -> processSingleTask(run, repo, codeMap, adapter, task, config, actor), taskExecutor))
                        .toList();

                for (CompletableFuture<Void> f : futures) {
                    try {
                        f.get();
                    } catch (ExecutionException ee) {
                        if (ee.getCause() instanceof RunBudgetService.BudgetExceededException bex) {
                            throw bex;
                        }
                    }
                }

                long published = taskRepository.findByRunIdOrderByCreatedAtAsc(runId).stream()
                        .filter(t -> "PUBLISHED".equals(t.getState())).count();
                return finishRun(runId, "COMPLETED", "COMPLETED", null,
                        "Pipeline finished. Published " + published + "/" + tasks.size() + " tasks.");
            } catch (RunBudgetService.BudgetExceededException bex) {
                return finishRun(runId, "BUDGET_STOPPED", "BUDGET_STOPPED", bex.getMessage(),
                        "Stopped due to budget cap: " + bex.getMessage());
            } catch (Exception ex) {
                String safeErr = SecretRedactor.redact(ex.getMessage());
                return finishRun(runId, "FAILED", "FAILED", safeErr, "Pipeline error: " + safeErr);
            }
        } finally {
            activeRunLocks.remove(runId);
        }
    }

    public void processSingleTask(
            PipelineRun run,
            RepositoryEntity repo,
            LanguageAdapter.CodeMapResult codeMap,
            LanguageAdapter adapter,
            ChallengeTask task,
            RunConfig config,
            String actor
    ) {
        try {
            SolutionEntity sol = solutionRepository.findByTaskId(task.getId()).orElse(null);
            if (sol == null || !sol.isPassed()) {
                sol = solutionAgent.solveTask(run, repo, task, adapter, config.maxRepairAttempts());
            }
            if (!sol.isPassed()) {
                return;
            }

            TestSuiteEntity suite = testSuiteRepository.findByTaskId(task.getId()).orElse(null);
            if (suite == null) {
                suite = testGenerator.generateTests(run, repo, task, codeMap);
            }
            if (suite == null) {
                return;
            }

            ValidationReportEntity report = validationService.validateTask(
                    run.getId(), repo, task, sol, suite, adapter, config.mutationThreshold()
            );
            if (report.isOverallPassed()) {
                packageService.publishTask(task.getId(), actor);
            }
        } catch (RunBudgetService.BudgetExceededException bex) {
            throw bex;
        } catch (Exception ex) {
            task.setState("REJECTED");
            task.setRejectionReason("Task execution failed: " + SecretRedactor.redact(ex.getMessage()));
            taskRepository.save(task);
        }
    }

    @Transactional
    public void deleteRepository(UUID repoId, String actor) {
        RepositoryEntity repo = repoRepository.findById(repoId)
                .orElseThrow(() -> new IllegalArgumentException("Repository not found: " + repoId));
        authz.assertRepositoryAccess(repo, actor);
        if (repo.getLocalClonePath() != null) {
            RepoIngestionService.deleteQuietly(Path.of(repo.getLocalClonePath()));
        }
        repoRepository.delete(repo);
        auditService.record(actor, "REPO_DELETED", "REPOSITORY", repoId.toString(), "{}");
    }

    private synchronized void updateRunStep(UUID runId, String status, String step, String msg) {
        PipelineRun fresh = runRepository.findById(runId).orElseThrow();
        fresh.setStatus(status);
        fresh.setCurrentStep(step);
        fresh.setLogsText(appendBoundedLog(fresh.getLogsText(), msg));
        runRepository.save(fresh);
    }

    private synchronized void appendLog(UUID runId, String msg) {
        PipelineRun fresh = runRepository.findById(runId).orElseThrow();
        fresh.setLogsText(appendBoundedLog(fresh.getLogsText(), msg));
        runRepository.save(fresh);
    }

    private synchronized PipelineRun finishRun(UUID runId, String status, String step, String errorMsg, String msg) {
        PipelineRun fresh = runRepository.findById(runId).orElseThrow();
        fresh.setStatus(status);
        fresh.setCurrentStep(step);
        fresh.setErrorMessage(errorMsg);
        fresh.setCompletedAt(Instant.now());
        fresh.setLogsText(appendBoundedLog(fresh.getLogsText(), msg));
        return runRepository.save(fresh);
    }

    private static String appendBoundedLog(String existing, String msg) {
        String combined = (existing == null ? "" : existing) + "[" + Instant.now() + "] " + msg + "\n";
        if (combined.length() > 65_536) {
            return combined.substring(combined.length() - 65_536);
        }
        return combined;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }
}
