package com.devforge.pipeline;

import com.devforge.adapter.LanguageAdapter;
import com.devforge.config.DevForgeProperties;
import com.devforge.domain.*;
import com.devforge.ingestion.RepoIngestionService;
import com.devforge.repository.ChallengeTaskRepository;
import com.devforge.repository.TestSuiteRepository;
import com.devforge.repository.ValidationReportRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.jgit.api.Git;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Executes empirical validation gates in an isolated workspace:
 * Baseline-Fail (FR-040), Reference-Pass (FR-041), Regression-Pass (FR-042),
 * Triple-Run Determinism (FR-033), Trivial-Solution Rejection (FR-044), Mutation Score (FR-043).
 */
@Service
public class ValidationService {
    private final ValidationReportRepository reportRepository;
    private final ChallengeTaskRepository taskRepository;
    private final TestSuiteRepository testSuiteRepository;
    private final ObjectMapper objectMapper;
    private final DevForgeProperties properties;

    public ValidationService(
            ValidationReportRepository reportRepository,
            ChallengeTaskRepository taskRepository,
            TestSuiteRepository testSuiteRepository,
            ObjectMapper objectMapper,
            DevForgeProperties properties
    ) {
        this.reportRepository = reportRepository;
        this.taskRepository = taskRepository;
        this.testSuiteRepository = testSuiteRepository;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public ValidationReportEntity validateTask(
            UUID runId,
            RepositoryEntity repo,
            ChallengeTask task,
            SolutionEntity solution,
            TestSuiteEntity testSuite,
            LanguageAdapter adapter,
            double mutationThreshold
    ) {
        task.setState("VALIDATING");
        taskRepository.save(task);

        long start = System.currentTimeMillis();
        Path sourceRepo = Path.of(repo.getLocalClonePath()).toAbsolutePath().normalize();
        Path valWorkspace = Path.of(properties.getStorage().getWorkspacesDir(),
                "runs", runId.toString(), task.getExternalTaskId(), "validate-" + UUID.randomUUID().toString().substring(0, 8))
                .toAbsolutePath().normalize();

        boolean baselineFailed = false;
        boolean referencePassed = false;
        boolean regressionPassed = false;
        boolean deterministicPassed = false;
        boolean trivialSolutionFailed = false;
        double mutationScore = 0.0;
        boolean mutationPassed = false;
        String failureReason = null;
        String sandboxMode = "UNKNOWN";
        String imageDigest = "UNKNOWN";
        Map<String, Object> details = new LinkedHashMap<>();

        try {
            SolutionAgentService.copyGitWorkspace(sourceRepo, valWorkspace);
            List<TestGeneratorService.GeneratedTestFile> publicTests = objectMapper.readValue(
                    testSuite.getPublicTestsJson(), new TypeReference<>() {});
            List<TestGeneratorService.GeneratedTestFile> hiddenTests = objectMapper.readValue(
                    testSuite.getHiddenTestsJson(), new TypeReference<>() {});
            List<String> affectedFiles = objectMapper.readValue(
                    task.getAffectedFilesJson(), new TypeReference<>() {});
            List<String> generatedTestPaths = new ArrayList<>();
            publicTests.forEach(t -> generatedTestPaths.add(t.path()));
            hiddenTests.forEach(t -> generatedTestPaths.add(t.path()));

            // 1. Baseline Check (FR-040): new task tests MUST fail on unmodified repository
            writeGeneratedTests(valWorkspace, publicTests, hiddenTests);
            LanguageAdapter.TestExecutionResult baselineRes = adapter.runFilteredTests(valWorkspace, generatedTestPaths);
            sandboxMode = baselineRes.sandboxMode();
            imageDigest = baselineRes.imageDigest();
            baselineFailed = !baselineRes.success();
            details.put("baselineCheck", Map.of("failedAsExpected", baselineFailed, "passedCount", baselineRes.passedCount(), "failedCount", baselineRes.failedCount()));

            if (!baselineFailed) {
                failureReason = "Baseline check failed: generated tests passed on unmodified repo (task does not require work)";
            } else {
                // 2. Trivial-solution check (FR-044): no-op stub modification must still fail generated tests
                applyCommentStub(valWorkspace, affectedFiles);
                LanguageAdapter.TestExecutionResult trivialRes = adapter.runFilteredTests(valWorkspace, generatedTestPaths);
                trivialSolutionFailed = !trivialRes.success();
                details.put("trivialSolutionCheck", Map.of("rejectedStub", trivialSolutionFailed));

                // 3. Reset to clean pinned state, apply reference patch via git apply, write tests (FR-020, FR-041, FR-042)
                resetClean(valWorkspace);
                applyGitPatch(valWorkspace, solution.getPatchDiff());
                writeGeneratedTests(valWorkspace, publicTests, hiddenTests);

                LanguageAdapter.TestExecutionResult refRun1 = adapter.runTests(valWorkspace);
                referencePassed = refRun1.success() && refRun1.failedCount() == 0;
                regressionPassed = refRun1.success() && refRun1.passedCount() >= repo.getBaselinePassed() && refRun1.failedCount() == 0;
                details.put("referenceCheck", Map.of("passed", referencePassed, "passedCount", refRun1.passedCount(), "failedCount", refRun1.failedCount()));
                details.put("regressionCheck", Map.of("passed", regressionPassed, "baselineExpected", repo.getBaselinePassed(), "actualPassed", refRun1.passedCount()));

                if (!referencePassed || !regressionPassed) {
                    failureReason = "Reference or regression test check failed (passed=" + refRun1.passedCount() + ", failed=" + refRun1.failedCount() + ")";
                } else {
                    // 4. Determinism 3x check (FR-033, NFR-005) on generated task test suite
                    LanguageAdapter.TestExecutionResult det1 = adapter.runFilteredTests(valWorkspace, generatedTestPaths);
                    LanguageAdapter.TestExecutionResult det2 = adapter.runFilteredTests(valWorkspace, generatedTestPaths);
                    LanguageAdapter.TestExecutionResult det3 = adapter.runFilteredTests(valWorkspace, generatedTestPaths);
                    deterministicPassed = det1.success() && det2.success() && det3.success()
                            && det1.passedCount() == det2.passedCount() && det2.passedCount() == det3.passedCount()
                            && det1.failedCount() == 0 && det2.failedCount() == 0 && det3.failedCount() == 0;
                    testSuite.setDeterminismRuns(3);
                    testSuite.setDeterministic(deterministicPassed);
                    testSuiteRepository.save(testSuite);
                    details.put("determinismCheck", Map.of("runs", 3, "identical", deterministicPassed,
                            "counts", List.of(det1.passedCount(), det2.passedCount(), det3.passedCount())));

                    if (!deterministicPassed) {
                        failureReason = "Flaky tests detected across 3 consecutive runs";
                    } else {
                        // 5. Mutation testing (FR-043)
                        LanguageAdapter.MutationResult mut = adapter.runMutationTests(valWorkspace, affectedFiles, generatedTestPaths);
                        mutationScore = mut.mutationScore();
                        mutationPassed = mut.totalMutants() == 0 || mutationScore >= mutationThreshold;
                        details.put("mutationCheck", Map.of(
                                "tool", mut.toolUsed(),
                                "totalMutants", mut.totalMutants(),
                                "killedMutants", mut.killedMutants(),
                                "mutationScore", mutationScore,
                                "threshold", mutationThreshold,
                                "passed", mutationPassed
                        ));
                        if (!mutationPassed) {
                            failureReason = String.format("Mutation score %.2f%% below required threshold %.2f%% (FR-043)",
                                    mutationScore, mutationThreshold);
                        }
                    }
                }
            }
        } catch (Exception ex) {
            failureReason = "Validation error: " + ex.getMessage();
            details.put("error", ex.getMessage());
        } finally {
            RepoIngestionService.deleteQuietly(valWorkspace);
        }

        boolean overallPassed = baselineFailed && referencePassed && regressionPassed
                && deterministicPassed && trivialSolutionFailed && mutationPassed && solution.isExistingTestsUntouched();

        long durationMs = System.currentTimeMillis() - start;
        details.put("overallPassed", overallPassed);
        details.put("durationMs", durationMs);
        details.put("sandboxMode", sandboxMode);
        details.put("sandboxImageDigest", imageDigest);

        ValidationReportEntity report = new ValidationReportEntity();
        report.setTaskId(task.getId());
        report.setBaselineFailed(baselineFailed);
        report.setReferencePassed(referencePassed);
        report.setRegressionPassed(regressionPassed);
        report.setDeterministicPassed(deterministicPassed);
        report.setTrivialSolutionFailed(trivialSolutionFailed);
        report.setMutationScore(mutationScore);
        report.setMutationPassed(mutationPassed);
        report.setOverallPassed(overallPassed);
        report.setDurationMs(durationMs);
        report.setSandboxMode(sandboxMode);
        report.setSandboxImageDigest(imageDigest);
        try {
            report.setReportJson(objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(details));
        } catch (Exception ex) {
            report.setReportJson("{}");
        }
        ValidationReportEntity saved = reportRepository.save(report);

        if (!overallPassed) {
            task.setState("REJECTED");
            task.setRejectionReason(failureReason != null ? failureReason : "One or more validation gates failed");
            taskRepository.save(task);
        }
        return saved;
    }

    private void writeGeneratedTests(
            Path workspace,
            List<TestGeneratorService.GeneratedTestFile> publicTests,
            List<TestGeneratorService.GeneratedTestFile> hiddenTests
    ) throws Exception {
        for (TestGeneratorService.GeneratedTestFile tf : publicTests) {
            writeSafe(workspace, tf.path(), tf.content());
        }
        for (TestGeneratorService.GeneratedTestFile tf : hiddenTests) {
            writeSafe(workspace, tf.path(), tf.content());
        }
    }

    private void writeSafe(Path workspace, String rel, String content) throws Exception {
        Path normRoot = workspace.toAbsolutePath().normalize();
        Path p = normRoot.resolve(rel).normalize();
        if (!p.startsWith(normRoot) || Files.isSymbolicLink(p)) {
            throw new IllegalArgumentException("Unsafe test file path: " + rel);
        }
        Files.createDirectories(p.getParent());
        if (!p.getParent().toRealPath().startsWith(normRoot.toRealPath())) {
            throw new IllegalArgumentException("Symlink parent escape in test file path: " + rel);
        }
        Files.writeString(p, content);
    }

    private void applyCommentStub(Path workspace, List<String> affectedFiles) throws Exception {
        for (String rel : affectedFiles) {
            Path p = workspace.resolve(rel).normalize();
            if (p.startsWith(workspace.normalize()) && Files.isRegularFile(p)) {
                String existing = Files.readString(p);
                String comment = rel.endsWith(".py") ? "\n# trivial stub change\n" : "\n// trivial stub change\n";
                Files.writeString(p, existing + comment);
            }
        }
    }

    private void resetClean(Path workspace) throws Exception {
        try (Git git = Git.open(workspace.toFile())) {
            git.reset().setMode(org.eclipse.jgit.api.ResetCommand.ResetType.HARD).call();
            git.clean().setCleanDirectories(true).setForce(true).call();
        }
    }

    private void applyGitPatch(Path workspace, String patchDiff) throws Exception {
        if (patchDiff == null || patchDiff.isBlank()) {
            throw new IllegalStateException("Empty reference solution patch");
        }
        try (Git git = Git.open(workspace.toFile());
             var in = new ByteArrayInputStream(patchDiff.getBytes(StandardCharsets.UTF_8))) {
            git.apply().setPatch(in).call();
        }
    }
}
