package com.devforge.api;

import com.devforge.domain.*;
import com.devforge.repository.*;
import com.devforge.security.OwnershipAuthorizationService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/**
 * Computes real platform metrics strictly from stored database records (FR-074).
 */
@RestController
@RequestMapping("/api/v1/metrics")
public class MetricsController {
    private final RepositoryEntityRepository repoRepository;
    private final PipelineRunRepository runRepository;
    private final ChallengeTaskRepository taskRepository;
    private final SolutionRepository solutionRepository;
    private final ValidationReportRepository reportRepository;
    private final BenchmarkSuiteRepository benchmarkRepository;
    private final OwnershipAuthorizationService authz;

    public MetricsController(
            RepositoryEntityRepository repoRepository,
            PipelineRunRepository runRepository,
            ChallengeTaskRepository taskRepository,
            SolutionRepository solutionRepository,
            ValidationReportRepository reportRepository,
            BenchmarkSuiteRepository benchmarkRepository,
            OwnershipAuthorizationService authz
    ) {
        this.repoRepository = repoRepository;
        this.runRepository = runRepository;
        this.taskRepository = taskRepository;
        this.solutionRepository = solutionRepository;
        this.reportRepository = reportRepository;
        this.benchmarkRepository = benchmarkRepository;
        this.authz = authz;
    }

    @GetMapping
    public Map<String, Object> aggregate(Authentication auth) {
        boolean isAdmin = authz.isAdmin(auth);
        String actor = authz.currentUsername(auth);
        List<RepositoryEntity> repos = isAdmin
                ? repoRepository.findAll()
                : repoRepository.findByOwnerUsernameOrderByCreatedAtDesc(actor);
        Set<UUID> repoIds = repos.stream().map(RepositoryEntity::getId).collect(java.util.stream.Collectors.toSet());
        List<PipelineRun> runs = isAdmin
                ? runRepository.findAll()
                : (repoIds.isEmpty() ? List.of() : runRepository.findByRepositoryIdInOrderByStartedAtDesc(repoIds));
        Set<UUID> runIds = runs.stream().map(PipelineRun::getId).collect(java.util.stream.Collectors.toSet());
        List<ChallengeTask> tasks = isAdmin
                ? taskRepository.findAll()
                : (runIds.isEmpty() ? List.of() : taskRepository.findByRunIdInOrderByCreatedAtDesc(runIds));
        Set<UUID> taskIds = tasks.stream().map(ChallengeTask::getId).collect(java.util.stream.Collectors.toSet());
        List<SolutionEntity> solutions = isAdmin
                ? solutionRepository.findAll()
                : (taskIds.isEmpty() ? List.of() : solutionRepository.findAll().stream()
                        .filter(s -> taskIds.contains(s.getTaskId())).toList());
        List<ValidationReportEntity> reports = isAdmin
                ? reportRepository.findAll()
                : (taskIds.isEmpty() ? List.of() : reportRepository.findAll().stream()
                        .filter(r -> taskIds.contains(r.getTaskId())).toList());
        long benchmarkCount = isAdmin
                ? benchmarkRepository.count()
                : benchmarkRepository.findByOwnerUsernameOrderByCreatedAtDesc(actor).size();

        long totalTasks = tasks.size();
        long publishedTasks = tasks.stream().filter(t -> "PUBLISHED".equals(t.getState())).count();
        long rejectedTasks = tasks.stream().filter(t -> "REJECTED".equals(t.getState())).count();
        long duplicateTasks = tasks.stream().filter(t -> t.getDuplicateOfTaskId() != null).count();
        long initialBuildSuccess = solutions.stream()
                .filter(s -> s.isPassed() && s.getAttemptsUsed() == 1)
                .count();
        long finalSolutionSuccess = solutions.stream().filter(SolutionEntity::isPassed).count();
        long regressionPassCount = reports.stream().filter(ValidationReportEntity::isRegressionPassed).count();

        double validationYield = totalTasks == 0 ? 0.0 : round2(publishedTasks * 100.0 / totalTasks);
        double duplicateRate = totalTasks == 0 ? 0.0 : round2(duplicateTasks * 100.0 / totalTasks);
        double initialBuildRate = totalTasks == 0 ? 0.0 : round2(initialBuildSuccess * 100.0 / totalTasks);
        double finalSolutionRate = totalTasks == 0 ? 0.0 : round2(finalSolutionSuccess * 100.0 / totalTasks);
        double avgMutationScore = reports.isEmpty() ? 0.0
                : round2(reports.stream().mapToDouble(ValidationReportEntity::getMutationScore).average().orElse(0.0));
        double avgDurationMs = reports.isEmpty() ? 0.0
                : round2(reports.stream().mapToLong(ValidationReportEntity::getDurationMs).average().orElse(0.0));

        BigDecimal totalSpend = runs.stream()
                .map(PipelineRun::getTotalCostUsd)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal avgCostPerPublished = publishedTasks == 0 ? BigDecimal.ZERO
                : totalSpend.divide(BigDecimal.valueOf(publishedTasks), 4, RoundingMode.HALF_UP);

        Map<String, Long> typeDist = new LinkedHashMap<>();
        Map<String, Long> diffDist = new LinkedHashMap<>();
        Map<String, Long> rejectionReasons = new LinkedHashMap<>();
        for (ChallengeTask t : tasks) {
            typeDist.merge(t.getTaskType(), 1L, Long::sum);
            diffDist.merge(t.getDifficultyLabel(), 1L, Long::sum);
            if ("REJECTED".equals(t.getState()) && t.getRejectionReason() != null) {
                rejectionReasons.merge(t.getRejectionReason(), 1L, Long::sum);
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totalRepositories", repos.size());
        out.put("totalRuns", runs.size());
        out.put("totalTasks", totalTasks);
        out.put("publishedTasks", publishedTasks);
        out.put("rejectedTasks", rejectedTasks);
        out.put("duplicateTasks", duplicateTasks);
        out.put("initialBuildSuccessCount", initialBuildSuccess);
        out.put("initialBuildRatePercent", initialBuildRate);
        out.put("finalSolutionSuccessCount", finalSolutionSuccess);
        out.put("finalSolutionRatePercent", finalSolutionRate);
        out.put("validationYieldPercent", validationYield);
        out.put("duplicateRatePercent", duplicateRate);
        out.put("regressionPassedReports", regressionPassCount);
        out.put("totalValidationReports", reports.size());
        out.put("averageMutationScore", avgMutationScore);
        out.put("averageValidationDurationMs", avgDurationMs);
        out.put("totalLlmSpendUsd", totalSpend);
        out.put("averageCostPerPublishedTaskUsd", avgCostPerPublished);
        out.put("typeDistribution", typeDist);
        out.put("difficultyDistribution", diffDist);
        out.put("rejectionReasonCounts", rejectionReasons);
        out.put("benchmarkSuitesCount", benchmarkCount);
        return out;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
