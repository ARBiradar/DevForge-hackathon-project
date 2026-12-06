package com.devforge.cli;

import com.devforge.adapter.LanguageAdapter;
import com.devforge.adapter.LanguageAdapterRegistry;
import com.devforge.domain.*;
import com.devforge.ingestion.RepoIngestionService;
import com.devforge.pipeline.*;
import com.devforge.repository.*;
import com.devforge.security.UserInitializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;

@Component
@Command(
        name = "devforge",
        mixinStandardHelpOptions = true,
        version = "DevForge CLI 1.0.0",
        description = "Autonomous Repository-to-Challenge Pipeline CLI"
)
public class DevForgeCliCommand implements Callable<Integer> {
    private final RepoIngestionService ingestionService;
    private final PipelineOrchestratorService orchestrator;
    private final TaskGeneratorService taskGenerator;
    private final SolutionAgentService solutionAgent;
    private final TestGeneratorService testGenerator;
    private final ValidationService validationService;
    private final ChallengePackageService packageService;
    private final BenchmarkService benchmarkService;
    private final LanguageAdapterRegistry adapterRegistry;
    private final RepositoryEntityRepository repoRepository;
    private final PipelineRunRepository runRepository;
    private final ChallengeTaskRepository taskRepository;
    private final SolutionRepository solutionRepository;
    private final TestSuiteRepository testSuiteRepository;
    private final UserInitializer userInitializer;
    private final ObjectMapper objectMapper;

    public DevForgeCliCommand(
            RepoIngestionService ingestionService,
            PipelineOrchestratorService orchestrator,
            TaskGeneratorService taskGenerator,
            SolutionAgentService solutionAgent,
            TestGeneratorService testGenerator,
            ValidationService validationService,
            ChallengePackageService packageService,
            BenchmarkService benchmarkService,
            LanguageAdapterRegistry adapterRegistry,
            RepositoryEntityRepository repoRepository,
            PipelineRunRepository runRepository,
            ChallengeTaskRepository taskRepository,
            SolutionRepository solutionRepository,
            TestSuiteRepository testSuiteRepository,
            UserInitializer userInitializer,
            ObjectMapper objectMapper
    ) {
        this.ingestionService = ingestionService;
        this.orchestrator = orchestrator;
        this.taskGenerator = taskGenerator;
        this.solutionAgent = solutionAgent;
        this.testGenerator = testGenerator;
        this.validationService = validationService;
        this.packageService = packageService;
        this.benchmarkService = benchmarkService;
        this.adapterRegistry = adapterRegistry;
        this.repoRepository = repoRepository;
        this.runRepository = runRepository;
        this.taskRepository = taskRepository;
        this.solutionRepository = solutionRepository;
        this.testSuiteRepository = testSuiteRepository;
        this.userInitializer = userInitializer;
        this.objectMapper = objectMapper;
    }

    @Override
    public Integer call() {
        new CommandLine(this).usage(System.out);
        return 0;
    }

    @Command(name = "ingest", mixinStandardHelpOptions = true, description = "Ingest a Git repository URL or local fixture")
    public int ingest(
            @Option(names = {"-u", "--url"}, required = true, description = "Repository URL") String url,
            @Option(names = {"-b", "--branch"}, description = "Branch name") String branch,
            @Option(names = {"-c", "--commit"}, description = "Commit SHA") String commit
    ) {
        RepositoryEntity repo = ingestionService.ingestGit(url, branch, commit, "cli");
        System.out.println("Ingested repo id=" + repo.getId() + " commit=" + repo.getCommitHash() + " status=" + repo.getStatus());
        return "REJECTED".equals(repo.getStatus()) ? 1 : 0;
    }

    @Command(name = "analyze", mixinStandardHelpOptions = true, description = "Analyze repository code map and run baseline tests")
    public int analyze(@Option(names = {"-r", "--repo-id"}, required = true) UUID repoId) {
        RepositoryEntity repo = orchestrator.analyzeRepository(repoId, "cli");
        System.out.println("Analyzed repo id=" + repo.getId() + " status=" + repo.getStatus()
                + " passed=" + repo.getBaselinePassed() + " failed=" + repo.getBaselineFailed());
        return "ANALYZED".equals(repo.getStatus()) ? 0 : 1;
    }

    @Command(name = "generate", mixinStandardHelpOptions = true, description = "Generate candidate tasks for an analyzed repository")
    public int generate(
            @Option(names = {"-r", "--repo-id"}, required = true) UUID repoId,
            @Option(names = {"-n", "--count"}, defaultValue = "4") int count
    ) throws Exception {
        RepositoryEntity repo = repoRepository.findById(repoId).orElseThrow();
        PipelineRun run = new PipelineRun();
        run.setRepositoryId(repoId);
        run.setInitiatedBy("cli");
        run.setStatus("RUNNING");
        run.setCurrentStep("GENERATING");
        run.setLlmProvider("cli");
        run.setLlmModel("configured");
        run.setSandboxMode("configured");
        run.setSandboxImageDigest("pinned");
        run.setBudgetCapUsd(new BigDecimal("5.00"));
        run.setRequestedTasks(count);
        run = runRepository.save(run);
        var codeMap = objectMapper.readValue(repo.getCodeMapJson(), LanguageAdapter.CodeMapResult.class);
        List<ChallengeTask> tasks = taskGenerator.generateBatch(run, repo, codeMap, count,
                List.of("FEATURE", "BUG_FIX", "CODE_IMPROVEMENT"), 0.80, false);
        System.out.println("Run id=" + run.getId() + " generated=" + tasks.size());
        return tasks.isEmpty() ? 1 : 0;
    }

    @Command(name = "solve", mixinStandardHelpOptions = true, description = "Generate reference solution patch for a task")
    public int solve(@Option(names = {"-t", "--task-id"}, required = true) UUID taskId) {
        ChallengeTask task = taskRepository.findById(taskId).orElseThrow();
        PipelineRun run = runRepository.findById(task.getRunId()).orElseThrow();
        RepositoryEntity repo = repoRepository.findById(run.getRepositoryId()).orElseThrow();
        LanguageAdapter adapter = adapterRegistry.resolveForRepo(Path.of(repo.getLocalClonePath()));
        SolutionEntity sol = solutionAgent.solveTask(run, repo, task, adapter, 3);
        System.out.println("Solved task=" + taskId + " passed=" + sol.isPassed() + " attempts=" + sol.getAttemptsUsed());
        return sol.isPassed() ? 0 : 1;
    }

    @Command(name = "test", mixinStandardHelpOptions = true, description = "Generate independent public and hidden tests for a task")
    public int test(@Option(names = {"-t", "--task-id"}, required = true) UUID taskId) throws Exception {
        ChallengeTask task = taskRepository.findById(taskId).orElseThrow();
        PipelineRun run = runRepository.findById(task.getRunId()).orElseThrow();
        RepositoryEntity repo = repoRepository.findById(run.getRepositoryId()).orElseThrow();
        var codeMap = objectMapper.readValue(repo.getCodeMapJson(), LanguageAdapter.CodeMapResult.class);
        TestSuiteEntity suite = testGenerator.generateTests(run, repo, task, codeMap);
        System.out.println("Generated test suite=" + (suite != null ? suite.getId() : "null"));
        return suite != null ? 0 : 1;
    }

    @Command(name = "validate", mixinStandardHelpOptions = true, description = "Run baseline, reference, regression, determinism, and mutation gates")
    public int validate(@Option(names = {"-t", "--task-id"}, required = true) UUID taskId) {
        ChallengeTask task = taskRepository.findById(taskId).orElseThrow();
        PipelineRun run = runRepository.findById(task.getRunId()).orElseThrow();
        RepositoryEntity repo = repoRepository.findById(run.getRepositoryId()).orElseThrow();
        SolutionEntity sol = solutionRepository.findByTaskId(taskId).orElseThrow();
        TestSuiteEntity suite = testSuiteRepository.findByTaskId(taskId).orElseThrow();
        LanguageAdapter adapter = adapterRegistry.resolveForRepo(Path.of(repo.getLocalClonePath()));
        ValidationReportEntity report = validationService.validateTask(run.getId(), repo, task, sol, suite, adapter, 70.0);
        System.out.println("Validation overallPassed=" + report.isOverallPassed() + " mutationScore=" + report.getMutationScore());
        return report.isOverallPassed() ? 0 : 1;
    }

    @Command(name = "publish", mixinStandardHelpOptions = true, description = "Publish a validated task as a self-contained challenge package")
    public int publish(@Option(names = {"-t", "--task-id"}, required = true) UUID taskId) {
        ChallengePackageEntity pkg = packageService.publishTask(taskId, "cli");
        System.out.println("Published package dir=" + pkg.getPackageDir() + " sha256=" + pkg.getManifestSha256());
        return 0;
    }

    @Command(name = "run-all", mixinStandardHelpOptions = true, description = "Run end-to-end ingest -> analyze -> generate -> solve -> test -> validate -> publish")
    public int runAll(
            @Option(names = {"-u", "--url"}, required = true) String url,
            @Option(names = {"-n", "--count"}, defaultValue = "4") int count,
            @Option(names = {"--budget"}, defaultValue = "5.00") BigDecimal budget
    ) {
        RepositoryEntity repo = ingestionService.ingestGit(url, null, null, "cli");
        repo = orchestrator.analyzeRepository(repo.getId(), "cli");
        if (!"ANALYZED".equals(repo.getStatus())) {
            System.err.println("Repository rejected: " + repo.getRejectionReason());
            return 1;
        }
        PipelineRun run = orchestrator.runPipelineSync(repo.getId(),
                new PipelineOrchestratorService.RunConfig(count, List.of("FEATURE", "BUG_FIX", "CODE_IMPROVEMENT"),
                        budget, 3, 70.0, 0.80, false),
                "cli", null);
        System.out.println("Run completed id=" + run.getId() + " status=" + run.getStatus() + " cost=$" + run.getTotalCostUsd());
        return "COMPLETED".equals(run.getStatus()) ? 0 : 1;
    }

    @Command(name = "benchmark", mixinStandardHelpOptions = true, description = "Run repeatability or cross-repo benchmark")
    public int benchmark(
            @Option(names = {"-r", "--repo-id"}, required = true, split = ",") List<UUID> repoIds,
            @Option(names = {"--repeats"}, defaultValue = "3") int repeats,
            @Option(names = {"-n", "--count"}, defaultValue = "3") int count
    ) {
        BenchmarkSuite suite = benchmarkService.runBenchmark("CLI Benchmark", repoIds, repeats,
                new PipelineOrchestratorService.RunConfig(count, List.of("FEATURE", "BUG_FIX", "CODE_IMPROVEMENT"),
                        new BigDecimal("10.00"), 3, 70.0, 0.80, false),
                "cli");
        System.out.println("Benchmark id=" + suite.getId() + " yield=" + suite.getYieldRate() + "% dupRate=" + suite.getDuplicateRate() + "%");
        return suite.getTotalPublished() > 0 ? 0 : 1;
    }

    @Command(name = "reproduce", mixinStandardHelpOptions = true, description = "Re-execute validation on a published challenge package")
    public int reproduce(@Option(names = {"-t", "--task-id"}, required = true) UUID taskId) {
        ValidationReportEntity report = packageService.reproduce(taskId, "cli");
        System.out.println("Reproduce task=" + taskId + " overallPassed=" + report.isOverallPassed()
                + " baselineFailed=" + report.isBaselineFailed()
                + " referencePassed=" + report.isReferencePassed()
                + " regressionPassed=" + report.isRegressionPassed());
        return report.isOverallPassed() ? 0 : 1;
    }

    @Command(name = "sync-users", mixinStandardHelpOptions = true, description = "Deliberately sync seeded ADMIN and AUTHOR passwords from environment config")
    public int syncUsers() {
        int updated = userInitializer.syncConfiguredUsers("cli:sync-users");
        System.out.println("Synchronized seeded user accounts updated=" + updated);
        return 0;
    }
}
