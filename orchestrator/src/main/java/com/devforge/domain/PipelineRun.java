package com.devforge.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "pipeline_runs")
public class PipelineRun {
    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "repository_id", nullable = false)
    private UUID repositoryId;

    @Column(name = "benchmark_suite_id")
    private UUID benchmarkSuiteId;

    @Column(name = "initiated_by", nullable = false)
    private String initiatedBy;

    @Column(nullable = false)
    private String status;

    @Column(name = "current_step", nullable = false)
    private String currentStep;

    @Column(name = "llm_provider", nullable = false)
    private String llmProvider;

    @Column(name = "llm_model", nullable = false)
    private String llmModel;

    @Column(name = "sandbox_mode", nullable = false)
    private String sandboxMode;

    @Column(name = "sandbox_image_digest", nullable = false)
    private String sandboxImageDigest;

    @Column(name = "worker_schema_version")
    private String workerSchemaVersion;

    @Column(name = "budget_cap_usd", nullable = false, precision = 10, scale = 4)
    private BigDecimal budgetCapUsd;

    @Column(name = "total_cost_usd", nullable = false, precision = 10, scale = 4)
    private BigDecimal totalCostUsd = BigDecimal.ZERO;

    @Column(name = "requested_tasks", nullable = false)
    private int requestedTasks;

    @Column(name = "config_json")
    private String configJson;

    @Column(name = "logs_text")
    private String logsText = "";

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt = Instant.now();

    @Column(name = "completed_at")
    private Instant completedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getRepositoryId() { return repositoryId; }
    public void setRepositoryId(UUID repositoryId) { this.repositoryId = repositoryId; }
    public UUID getBenchmarkSuiteId() { return benchmarkSuiteId; }
    public void setBenchmarkSuiteId(UUID benchmarkSuiteId) { this.benchmarkSuiteId = benchmarkSuiteId; }
    public String getInitiatedBy() { return initiatedBy; }
    public void setInitiatedBy(String initiatedBy) { this.initiatedBy = initiatedBy; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getCurrentStep() { return currentStep; }
    public void setCurrentStep(String currentStep) { this.currentStep = currentStep; }
    public String getLlmProvider() { return llmProvider; }
    public void setLlmProvider(String llmProvider) { this.llmProvider = llmProvider; }
    public String getLlmModel() { return llmModel; }
    public void setLlmModel(String llmModel) { this.llmModel = llmModel; }
    public String getSandboxMode() { return sandboxMode; }
    public void setSandboxMode(String sandboxMode) { this.sandboxMode = sandboxMode; }
    public String getSandboxImageDigest() { return sandboxImageDigest; }
    public void setSandboxImageDigest(String sandboxImageDigest) { this.sandboxImageDigest = sandboxImageDigest; }
    public String getWorkerSchemaVersion() { return workerSchemaVersion; }
    public void setWorkerSchemaVersion(String workerSchemaVersion) { this.workerSchemaVersion = workerSchemaVersion; }
    public BigDecimal getBudgetCapUsd() { return budgetCapUsd; }
    public void setBudgetCapUsd(BigDecimal budgetCapUsd) { this.budgetCapUsd = budgetCapUsd; }
    public BigDecimal getTotalCostUsd() { return totalCostUsd; }
    public void setTotalCostUsd(BigDecimal totalCostUsd) { this.totalCostUsd = totalCostUsd; }
    public int getRequestedTasks() { return requestedTasks; }
    public void setRequestedTasks(int requestedTasks) { this.requestedTasks = requestedTasks; }
    public String getConfigJson() { return configJson; }
    public void setConfigJson(String configJson) { this.configJson = configJson; }
    public String getLogsText() { return logsText; }
    public void setLogsText(String logsText) { this.logsText = logsText; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
}
