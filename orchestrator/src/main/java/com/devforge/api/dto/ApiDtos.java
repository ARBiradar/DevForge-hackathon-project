package com.devforge.api.dto;

import com.devforge.domain.*;
import com.devforge.security.SecretRedactor;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Explicit API response DTOs ensuring internal filesystem paths (localClonePath, packageDir, zip paths),
 * hidden tests, and reference patches are never exposed accidentally (DF-SEC-010 / SEC-401..SEC-403).
 */
public final class ApiDtos {
    private ApiDtos() {}

    public record RepositorySummaryDto(
            UUID id,
            String name,
            String sourceUrl,
            String commitHash,
            String language,
            String framework,
            String licenseSpdx,
            boolean licenseWarning,
            String status,
            String rejectionReason,
            int baselinePassed,
            int baselineFailed,
            double coveragePercent,
            int lineCount,
            Map<String, Long> taskCountsByState,
            String ownerUsername,
            Instant createdAt
    ) {
        public static RepositorySummaryDto from(RepositoryEntity r, Map<String, Long> taskCountsByState) {
            return new RepositorySummaryDto(
                    r.getId(),
                    r.getName(),
                    r.getSourceUrl(),
                    r.getCommitHash(),
                    r.getLanguage(),
                    r.getFramework(),
                    r.getLicenseSpdx(),
                    r.isLicenseWarning(),
                    r.getStatus(),
                    SecretRedactor.sanitizeForClient(r.getRejectionReason()),
                    r.getBaselinePassed(),
                    r.getBaselineFailed(),
                    r.getCoveragePercent(),
                    r.getLineCount(),
                    taskCountsByState,
                    r.getOwnerUsername(),
                    r.getCreatedAt()
            );
        }
    }

    public record RepositoryDetailDto(
            UUID id,
            String name,
            String sourceUrl,
            String sourceType,
            String commitHash,
            String branch,
            String language,
            String framework,
            String buildTool,
            String runtimeVersion,
            String licenseSpdx,
            boolean licenseWarning,
            long sizeBytes,
            int lineCount,
            String status,
            String rejectionReason,
            int baselinePassed,
            int baselineFailed,
            double coveragePercent,
            String codeMapJson,
            String analysisJson,
            String ownerUsername,
            Instant createdAt
    ) {
        public static RepositoryDetailDto from(RepositoryEntity r) {
            return new RepositoryDetailDto(
                    r.getId(),
                    r.getName(),
                    r.getSourceUrl(),
                    r.getSourceType(),
                    r.getCommitHash(),
                    r.getBranch(),
                    r.getLanguage(),
                    r.getFramework(),
                    r.getBuildTool(),
                    r.getRuntimeVersion(),
                    r.getLicenseSpdx(),
                    r.isLicenseWarning(),
                    r.getSizeBytes(),
                    r.getLineCount(),
                    r.getStatus(),
                    SecretRedactor.sanitizeForClient(r.getRejectionReason()),
                    r.getBaselinePassed(),
                    r.getBaselineFailed(),
                    r.getCoveragePercent(),
                    r.getCodeMapJson(),
                    SecretRedactor.sanitizeForClient(r.getAnalysisJson()),
                    r.getOwnerUsername(),
                    r.getCreatedAt()
            );
        }
    }

    public record PipelineRunDto(
            UUID id,
            UUID repositoryId,
            UUID benchmarkSuiteId,
            String initiatedBy,
            String status,
            String currentStep,
            String llmProvider,
            String llmModel,
            String sandboxMode,
            String sandboxImageDigest,
            String workerSchemaVersion,
            BigDecimal budgetCapUsd,
            BigDecimal totalCostUsd,
            int requestedTasks,
            String logsText,
            String errorMessage,
            Instant startedAt,
            Instant completedAt
    ) {
        public static PipelineRunDto from(PipelineRun r) {
            return new PipelineRunDto(
                    r.getId(),
                    r.getRepositoryId(),
                    r.getBenchmarkSuiteId(),
                    r.getInitiatedBy(),
                    r.getStatus(),
                    r.getCurrentStep(),
                    r.getLlmProvider(),
                    r.getLlmModel(),
                    r.getSandboxMode(),
                    r.getSandboxImageDigest(),
                    r.getWorkerSchemaVersion(),
                    r.getBudgetCapUsd(),
                    r.getTotalCostUsd(),
                    r.getRequestedTasks(),
                    SecretRedactor.sanitizeForClient(r.getLogsText()),
                    SecretRedactor.sanitizeForClient(r.getErrorMessage()),
                    r.getStartedAt(),
                    r.getCompletedAt()
            );
        }
    }

    public record ChallengeTaskDto(
            UUID id,
            UUID runId,
            String externalTaskId,
            String taskType,
            String title,
            String description,
            String requirementsJson,
            String acceptanceCriteriaJson,
            String affectedFilesJson,
            String hintsJson,
            String difficultyLabel,
            int difficultyScore,
            String difficultyComponentsJson,
            double qualityScore,
            double maxSimilarityScore,
            String duplicateOfTaskId,
            String state,
            String rejectionReason,
            String promptVersion,
            Instant createdAt
    ) {
        public static ChallengeTaskDto from(ChallengeTask t) {
            return new ChallengeTaskDto(
                    t.getId(),
                    t.getRunId(),
                    t.getExternalTaskId(),
                    t.getTaskType(),
                    t.getTitle(),
                    t.getDescription(),
                    t.getRequirementsJson(),
                    t.getAcceptanceCriteriaJson(),
                    t.getAffectedFilesJson(),
                    t.getHintsJson(),
                    t.getDifficultyLabel(),
                    t.getDifficultyScore(),
                    t.getDifficultyComponentsJson(),
                    t.getQualityScore(),
                    t.getMaxSimilarityScore(),
                    t.getDuplicateOfTaskId(),
                    t.getState(),
                    SecretRedactor.sanitizeForClient(t.getRejectionReason()),
                    t.getPromptVersion(),
                    t.getCreatedAt()
            );
        }
    }

    public record SolutionDto(
            UUID id,
            UUID taskId,
            String patchDiff,
            boolean hasReferencePatch,
            int attemptsUsed,
            boolean lintPassed,
            boolean existingTestsUntouched,
            boolean passed,
            String promptVersion,
            Instant createdAt
    ) {
        public static SolutionDto from(SolutionEntity s, boolean includeReferencePatch) {
            if (s == null) return null;
            return new SolutionDto(
                    s.getId(),
                    s.getTaskId(),
                    includeReferencePatch ? s.getPatchDiff() : null,
                    s.getPatchDiff() != null && !s.getPatchDiff().isBlank(),
                    s.getAttemptsUsed(),
                    s.isLintPassed(),
                    s.isExistingTestsUntouched(),
                    s.isPassed(),
                    s.getPromptVersion(),
                    s.getCreatedAt()
            );
        }
    }

    public record TestSuiteDto(
            UUID id,
            UUID taskId,
            String publicTestsJson,
            String hiddenTestsJson,
            int hiddenTestCount,
            String criteriaMappingJson,
            String runCommand,
            int determinismRuns,
            boolean deterministic,
            String promptVersion,
            Instant createdAt
    ) {
        public static TestSuiteDto from(TestSuiteEntity ts, boolean includeHiddenTests, ObjectMapper mapper) {
            if (ts == null) return null;
            int hiddenCount = 0;
            try {
                List<Object> hidden = mapper.readValue(ts.getHiddenTestsJson(), new TypeReference<>() {});
                hiddenCount = hidden != null ? hidden.size() : 0;
            } catch (Exception ignored) {
            }
            return new TestSuiteDto(
                    ts.getId(),
                    ts.getTaskId(),
                    ts.getPublicTestsJson(),
                    includeHiddenTests ? ts.getHiddenTestsJson() : null,
                    hiddenCount,
                    ts.getCriteriaMappingJson(),
                    ts.getRunCommand(),
                    ts.getDeterminismRuns(),
                    ts.isDeterministic(),
                    ts.getPromptVersion(),
                    ts.getCreatedAt()
            );
        }
    }

    public record ValidationReportDto(
            UUID id,
            UUID taskId,
            boolean baselineFailed,
            boolean referencePassed,
            boolean regressionPassed,
            boolean deterministicPassed,
            boolean trivialSolutionFailed,
            double mutationScore,
            boolean mutationPassed,
            boolean overallPassed,
            long durationMs,
            String sandboxMode,
            String sandboxImageDigest,
            String reportJson,
            Instant createdAt
    ) {
        public static ValidationReportDto from(ValidationReportEntity r) {
            return new ValidationReportDto(
                    r.getId(),
                    r.getTaskId(),
                    r.isBaselineFailed(),
                    r.isReferencePassed(),
                    r.isRegressionPassed(),
                    r.isDeterministicPassed(),
                    r.isTrivialSolutionFailed(),
                    r.getMutationScore(),
                    r.isMutationPassed(),
                    r.isOverallPassed(),
                    r.getDurationMs(),
                    r.getSandboxMode(),
                    r.getSandboxImageDigest(),
                    SecretRedactor.sanitizeForClient(r.getReportJson()),
                    r.getCreatedAt()
            );
        }
    }

    public record ChallengePackageDto(
            UUID id,
            UUID taskId,
            String manifestSha256,
            Instant publishedAt
    ) {
        public static ChallengePackageDto from(ChallengePackageEntity p) {
            if (p == null) return null;
            return new ChallengePackageDto(
                    p.getId(),
                    p.getTaskId(),
                    p.getManifestSha256(),
                    p.getPublishedAt()
            );
        }
    }

    public record SimilarityEdgeDto(
            UUID id,
            UUID runId,
            String taskAId,
            String taskBId,
            double cosineScore,
            double structuralScore,
            double combinedScore,
            boolean duplicate
    ) {
        public static SimilarityEdgeDto from(SimilarityEdge e) {
            return new SimilarityEdgeDto(
                    e.getId(),
                    e.getRunId(),
                    e.getTaskAId(),
                    e.getTaskBId(),
                    e.getCosineScore(),
                    e.getStructuralScore(),
                    e.getCombinedScore(),
                    e.isDuplicate()
            );
        }
    }

    public record LlmCallLogDto(
            UUID id,
            UUID runId,
            UUID taskId,
            String agentRole,
            String promptVersion,
            String provider,
            String model,
            int promptTokens,
            int completionTokens,
            BigDecimal costUsd,
            long latencyMs,
            int contextChars,
            boolean success,
            String errorMessage,
            Instant createdAt
    ) {
        public static LlmCallLogDto from(LlmCallLog l) {
            return new LlmCallLogDto(
                    l.getId(),
                    l.getRunId(),
                    l.getTaskId(),
                    l.getAgentRole(),
                    l.getPromptVersion(),
                    l.getProvider(),
                    l.getModel(),
                    l.getPromptTokens(),
                    l.getCompletionTokens(),
                    l.getCostUsd(),
                    l.getLatencyMs(),
                    l.getContextChars(),
                    l.isSuccess(),
                    SecretRedactor.sanitizeForClient(l.getErrorMessage()),
                    l.getCreatedAt()
            );
        }
    }

    public record BenchmarkSuiteDto(
            UUID id,
            String name,
            String mode,
            int repeatCount,
            int totalRuns,
            int totalGenerated,
            int totalPublished,
            double yieldRate,
            double duplicateRate,
            String summaryJson,
            String ownerUsername,
            Instant createdAt
    ) {
        public static BenchmarkSuiteDto from(BenchmarkSuite b) {
            return new BenchmarkSuiteDto(
                    b.getId(),
                    b.getName(),
                    b.getMode(),
                    b.getRepeatCount(),
                    b.getTotalRuns(),
                    b.getTotalGenerated(),
                    b.getTotalPublished(),
                    b.getYieldRate(),
                    b.getDuplicateRate(),
                    SecretRedactor.sanitizeForClient(b.getSummaryJson()),
                    b.getOwnerUsername(),
                    b.getCreatedAt()
            );
        }
    }
}
