package com.devforge.pipeline;

import com.devforge.domain.BenchmarkSuite;
import com.devforge.domain.ChallengeTask;
import com.devforge.domain.PipelineRun;
import com.devforge.repository.BenchmarkSuiteRepository;
import com.devforge.repository.ChallengeTaskRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Executes N-repeat and cross-repo benchmark suites (FR-053, FR-054).
 */
@Service
public class BenchmarkService {
    private final PipelineOrchestratorService orchestrator;
    private final BenchmarkSuiteRepository benchmarkRepository;
    private final ChallengeTaskRepository taskRepository;
    private final ObjectMapper objectMapper;

    public BenchmarkService(
            PipelineOrchestratorService orchestrator,
            BenchmarkSuiteRepository benchmarkRepository,
            ChallengeTaskRepository taskRepository,
            ObjectMapper objectMapper
    ) {
        this.orchestrator = orchestrator;
        this.benchmarkRepository = benchmarkRepository;
        this.taskRepository = taskRepository;
        this.objectMapper = objectMapper;
    }

    public BenchmarkSuite runBenchmark(
            String name,
            List<UUID> repositoryIds,
            int repeatCount,
            PipelineOrchestratorService.RunConfig config,
            String actor
    ) {
        if (repositoryIds == null || repositoryIds.isEmpty()) {
            throw new IllegalArgumentException("At least one repositoryId is required for benchmark");
        }
        int repeats = Math.max(1, repeatCount);
        String mode = repositoryIds.size() > 1 ? "CROSS_REPO" : "REPEAT_CONSISTENCY";

        BenchmarkSuite suite = new BenchmarkSuite();
        suite.setName(name != null && !name.isBlank() ? name : "Benchmark " + mode);
        suite.setMode(mode);
        suite.setRepeatCount(repeats);
        suite.setOwnerUsername(actor != null && !actor.isBlank() ? actor.trim() : "admin");
        suite = benchmarkRepository.save(suite);

        int totalRuns = 0;
        int totalGenerated = 0;
        int totalPublished = 0;
        int totalDuplicates = 0;
        List<Map<String, Object>> runSummaries = new ArrayList<>();
        List<Double> perRunYields = new ArrayList<>();

        for (UUID repoId : repositoryIds) {
            for (int r = 1; r <= repeats; r++) {
                PipelineRun run = orchestrator.runPipelineSync(repoId, config, actor, suite.getId());
                totalRuns++;
                List<ChallengeTask> tasks = taskRepository.findByRunIdOrderByCreatedAtAsc(run.getId());
                int gen = tasks.size();
                int pub = (int) tasks.stream().filter(t -> "PUBLISHED".equals(t.getState())).count();
                int dup = (int) tasks.stream().filter(t -> t.getDuplicateOfTaskId() != null).count();
                double yield = gen == 0 ? 0.0 : (pub * 100.0 / gen);

                totalGenerated += gen;
                totalPublished += pub;
                totalDuplicates += dup;
                perRunYields.add(yield);
                runSummaries.add(Map.of(
                        "runId", run.getId(),
                        "repositoryId", repoId,
                        "iteration", r,
                        "generated", gen,
                        "published", pub,
                        "duplicates", dup,
                        "yieldPercent", Math.round(yield * 100.0) / 100.0,
                        "costUsd", run.getTotalCostUsd()
                ));
            }
        }

        double overallYield = totalGenerated == 0 ? 0.0 : Math.round((totalPublished * 10000.0 / totalGenerated)) / 100.0;
        double dupRate = totalGenerated == 0 ? 0.0 : Math.round((totalDuplicates * 10000.0 / totalGenerated)) / 100.0;
        double yieldVariance = computeVariance(perRunYields);

        suite.setTotalRuns(totalRuns);
        suite.setTotalGenerated(totalGenerated);
        suite.setTotalPublished(totalPublished);
        suite.setYieldRate(overallYield);
        suite.setDuplicateRate(dupRate);
        try {
            suite.setSummaryJson(objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(Map.of(
                    "yieldVariance", yieldVariance,
                    "runs", runSummaries
            )));
        } catch (Exception ignored) {
            suite.setSummaryJson("{}");
        }
        return benchmarkRepository.save(suite);
    }

    private static double computeVariance(List<Double> values) {
        if (values.size() < 2) return 0.0;
        double mean = values.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        double sumSq = values.stream().mapToDouble(v -> (v - mean) * (v - mean)).sum();
        return Math.round((sumSq / values.size()) * 100.0) / 100.0;
    }
}
