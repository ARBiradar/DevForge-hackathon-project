package com.devforge.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "validation_reports")
public class ValidationReportEntity {
    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "task_id", nullable = false)
    private UUID taskId;

    @Column(name = "baseline_failed", nullable = false)
    private boolean baselineFailed;

    @Column(name = "reference_passed", nullable = false)
    private boolean referencePassed;

    @Column(name = "regression_passed", nullable = false)
    private boolean regressionPassed;

    @Column(name = "deterministic_passed", nullable = false)
    private boolean deterministicPassed;

    @Column(name = "trivial_solution_failed", nullable = false)
    private boolean trivialSolutionFailed;

    @Column(name = "mutation_score", nullable = false)
    private double mutationScore;

    @Column(name = "mutation_passed", nullable = false)
    private boolean mutationPassed;

    @Column(name = "overall_passed", nullable = false)
    private boolean overallPassed;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "sandbox_mode", nullable = false)
    private String sandboxMode;

    @Column(name = "sandbox_image_digest", nullable = false)
    private String sandboxImageDigest;

    @Column(name = "report_json", nullable = false)
    private String reportJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getTaskId() { return taskId; }
    public void setTaskId(UUID taskId) { this.taskId = taskId; }
    public boolean isBaselineFailed() { return baselineFailed; }
    public void setBaselineFailed(boolean baselineFailed) { this.baselineFailed = baselineFailed; }
    public boolean isReferencePassed() { return referencePassed; }
    public void setReferencePassed(boolean referencePassed) { this.referencePassed = referencePassed; }
    public boolean isRegressionPassed() { return regressionPassed; }
    public void setRegressionPassed(boolean regressionPassed) { this.regressionPassed = regressionPassed; }
    public boolean isDeterministicPassed() { return deterministicPassed; }
    public void setDeterministicPassed(boolean deterministicPassed) { this.deterministicPassed = deterministicPassed; }
    public boolean isTrivialSolutionFailed() { return trivialSolutionFailed; }
    public void setTrivialSolutionFailed(boolean trivialSolutionFailed) { this.trivialSolutionFailed = trivialSolutionFailed; }
    public double getMutationScore() { return mutationScore; }
    public void setMutationScore(double mutationScore) { this.mutationScore = mutationScore; }
    public boolean isMutationPassed() { return mutationPassed; }
    public void setMutationPassed(boolean mutationPassed) { this.mutationPassed = mutationPassed; }
    public boolean isOverallPassed() { return overallPassed; }
    public void setOverallPassed(boolean overallPassed) { this.overallPassed = overallPassed; }
    public long getDurationMs() { return durationMs; }
    public void setDurationMs(long durationMs) { this.durationMs = durationMs; }
    public String getSandboxMode() { return sandboxMode; }
    public void setSandboxMode(String sandboxMode) { this.sandboxMode = sandboxMode; }
    public String getSandboxImageDigest() { return sandboxImageDigest; }
    public void setSandboxImageDigest(String sandboxImageDigest) { this.sandboxImageDigest = sandboxImageDigest; }
    public String getReportJson() { return reportJson; }
    public void setReportJson(String reportJson) { this.reportJson = reportJson; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
