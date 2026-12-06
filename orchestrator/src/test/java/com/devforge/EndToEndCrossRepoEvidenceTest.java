package com.devforge;

import com.devforge.cli.DevForgeCliCommand;
import com.devforge.domain.*;
import com.devforge.ingestion.RepoIngestionService;
import com.devforge.pipeline.BenchmarkService;
import com.devforge.pipeline.ChallengePackageService;
import com.devforge.pipeline.PipelineOrchestratorService;
import com.devforge.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import picocli.CommandLine;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class EndToEndCrossRepoEvidenceTest {
        @Autowired
        private RepoIngestionService ingestionService;
        @Autowired
        private PipelineOrchestratorService orchestrator;
        @Autowired
        private ChallengePackageService packageService;
        @Autowired
        private BenchmarkService benchmarkService;
        @Autowired
        private ChallengeTaskRepository taskRepository;
        @Autowired
        private ChallengePackageRepository packageRepository;
        @Autowired
        private ValidationReportRepository reportRepository;
        @Autowired
        private PipelineRunRepository runRepository;
        @Autowired
        private DevForgeCliCommand cliCommand;
        @Autowired
        private ObjectMapper objectMapper;

        @Test
        void fullPipeline_acrossThreeReferenceRepos_producesValidatedPackagesAndRepeatableEvidence() throws Exception {
                List<String> repoPaths = List.of(
                                "../fixtures/reference-repos/shop-service",
                                "../fixtures/reference-repos/library-service",
                                "../fixtures/reference-repos/task-tracker");
                List<Integer> taskCounts = List.of(4, 3, 3);

                List<UUID> analyzedRepoIds = new ArrayList<>();
                List<ChallengeTask> allPublished = new ArrayList<>();
                Map<String, Object> repoEvidence = new LinkedHashMap<>();

                for (int i = 0; i < repoPaths.size(); i++) {
                        RepositoryEntity repo = ingestionService.ingestGit(repoPaths.get(i), null, null, "e2e-runner");
                        repo = orchestrator.analyzeRepository(repo.getId(), "e2e-runner");
                        assertThat(repo.getStatus()).isEqualTo("ANALYZED");
                        assertThat(repo.getBaselinePassed()).isGreaterThanOrEqualTo(30);
                        assertThat(repo.getBaselineFailed()).isZero();
                        analyzedRepoIds.add(repo.getId());

                        PipelineRun run = orchestrator.runPipelineSync(
                                        repo.getId(),
                                        new PipelineOrchestratorService.RunConfig(
                                                        taskCounts.get(i),
                                                        List.of("FEATURE", "BUG_FIX", "CODE_IMPROVEMENT"),
                                                        new BigDecimal("5.00"),
                                                        3,
                                                        60.0,
                                                        0.85,
                                                        false),
                                        "e2e-runner",
                                        null);
                        PipelineRun refreshedRun = runRepository.findById(run.getId()).orElseThrow();
                        assertThat(refreshedRun.getStatus()).isEqualTo("COMPLETED");
                        assertThat(refreshedRun.getTotalCostUsd()).isGreaterThan(BigDecimal.ZERO);
                        assertThat(refreshedRun.getTotalCostUsd()).isLessThan(new BigDecimal("1.00"));

                        List<ChallengeTask> runTasks = taskRepository.findByRunIdOrderByCreatedAtAsc(run.getId());
                        List<ChallengeTask> published = runTasks.stream().filter(t -> "PUBLISHED".equals(t.getState()))
                                        .toList();
                        assertThat(published.size())
                                        .withFailMessage("Repo %s published=%d/%d. Tasks: %s",
                                                        repo.getName(), published.size(), runTasks.size(),
                                                        runTasks.stream()
                                                                        .map(t -> t.getExternalTaskId() + "="
                                                                                        + t.getState() + "("
                                                                                        + t.getRejectionReason()
                                                                                        + ")")
                                                                        .toList())
                                        .isGreaterThanOrEqualTo(3);
                        allPublished.addAll(published);

                        for (ChallengeTask t : published) {
                                ValidationReportEntity rep = reportRepository
                                                .findTopByTaskIdOrderByCreatedAtDesc(t.getId())
                                                .orElseThrow();
                                assertThat(rep.isBaselineFailed()).isTrue();
                                assertThat(rep.isReferencePassed()).isTrue();
                                assertThat(rep.isRegressionPassed()).isTrue();
                                assertThat(rep.isDeterministicPassed()).isTrue();
                                assertThat(rep.isTrivialSolutionFailed()).isTrue();
                                assertThat(rep.isOverallPassed()).isTrue();

                                ChallengePackageEntity pkg = packageRepository.findByTaskId(t.getId()).orElseThrow();
                                assertThat(Files.isRegularFile(Path.of(pkg.getPackageDir(), "task.json"))).isTrue();
                                assertThat(Files.isRegularFile(Path.of(pkg.getPackageDir(), "requirements.md")))
                                                .isTrue();
                                assertThat(Files.isRegularFile(
                                                Path.of(pkg.getPackageDir(), "reference-solution.patch"))).isTrue();
                                assertThat(Files.isRegularFile(Path.of(pkg.getPackageDir(), "metadata.json"))).isTrue();
                                assertThat(Files.isRegularFile(Path.of(pkg.getFullZipPath()))).isTrue();
                                assertThat(Files.isRegularFile(Path.of(pkg.getPublicZipPath()))).isTrue();

                                // Verify public-only export never leaks hidden tests or solution patch (FR-062)
                                try (ZipInputStream zis = new ZipInputStream(
                                                Files.newInputStream(Path.of(pkg.getPublicZipPath())))) {
                                        ZipEntry ze;
                                        List<String> names = new ArrayList<>();
                                        while ((ze = zis.getNextEntry()) != null) {
                                                names.add(ze.getName());
                                                zis.closeEntry();
                                        }
                                        assertThat(names).anyMatch(n -> n.equals("requirements.md"));
                                        assertThat(names).anyMatch(n -> n.equals("pom.xml"));
                                        assertThat(names).noneMatch(n -> n.toLowerCase().contains("hidden")
                                                        || n.endsWith(".patch"));
                                }
                        }

                        repoEvidence.put(repo.getName(), Map.of(
                                        "baselinePassed", repo.getBaselinePassed(),
                                        "generated", runTasks.size(),
                                        "published", published.size(),
                                        "yieldPercent",
                                        Math.round(published.size() * 10000.0 / runTasks.size()) / 100.0,
                                        "costUsd", run.getTotalCostUsd()));
                }

                // Criterion A9: At least 9 validated challenge packages across 3 Java/Spring
                // Boot repositories
                assertThat(allPublished.size()).isGreaterThanOrEqualTo(9);

                // Verify 3 consecutive reproduce reruns produce identical pass results
                // (NFR-005, A9)
                ChallengeTask sampleTask = allPublished.get(0);
                for (int r = 1; r <= 3; r++) {
                        ValidationReportEntity repro = packageService.reproduce(sampleTask.getId(), "e2e-runner");
                        assertThat(repro.isOverallPassed()).isTrue();
                        assertThat(repro.isBaselineFailed()).isTrue();
                        assertThat(repro.isReferencePassed()).isTrue();
                        assertThat(repro.isRegressionPassed()).isTrue();
                }

                // Repeatability benchmark (3x on shop-service, FR-053)
                BenchmarkSuite repeatBench = benchmarkService.runBenchmark(
                                "Shop Repeatability 3x",
                                List.of(analyzedRepoIds.get(0)),
                                3,
                                new PipelineOrchestratorService.RunConfig(2, List.of("FEATURE", "BUG_FIX"),
                                                new BigDecimal("5.00"), 3, 60.0, 0.85, false),
                                "e2e-runner");
                assertThat(repeatBench.getTotalRuns()).isEqualTo(3);
                assertThat(repeatBench.getYieldRate()).isGreaterThanOrEqualTo(80.0);

                // CLI --help verification across all 10 subcommands (FR-070)
                CommandLine cmd = new CommandLine(cliCommand);
                for (String sub : List.of("ingest", "analyze", "generate", "solve", "test", "validate", "publish",
                                "run-all",
                                "benchmark", "reproduce")) {
                        int exit = cmd.execute(sub, "--help");
                        assertThat(exit).isZero();
                }

                // Save empirical evidence snapshot to target/evidence-report.json
                Path out = Path.of("target/evidence-report.json");
                Files.createDirectories(out.getParent());
                Files.writeString(out, objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(Map.of(
                                "totalPublishedAcrossThreeRepos", allPublished.size(),
                                "perRepository", repoEvidence,
                                "repeatabilityBenchmark", Map.of(
                                                "id", repeatBench.getId(),
                                                "totalRuns", repeatBench.getTotalRuns(),
                                                "yieldRate", repeatBench.getYieldRate(),
                                                "duplicateRate", repeatBench.getDuplicateRate(),
                                                "summaryJson", repeatBench.getSummaryJson()))));
        }
}
