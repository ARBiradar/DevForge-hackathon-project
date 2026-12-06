package com.devforge.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "test_suites")
public class TestSuiteEntity {
    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "task_id", nullable = false, unique = true)
    private UUID taskId;

    @Column(name = "public_tests_json", nullable = false)
    private String publicTestsJson;

    @Column(name = "hidden_tests_json", nullable = false)
    private String hiddenTestsJson;

    @Column(name = "criteria_mapping_json", nullable = false)
    private String criteriaMappingJson;

    @Column(name = "run_command", nullable = false)
    private String runCommand;

    @Column(name = "determinism_runs", nullable = false)
    private int determinismRuns;

    @Column(nullable = false)
    private boolean deterministic;

    @Column(name = "prompt_version")
    private String promptVersion;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getTaskId() { return taskId; }
    public void setTaskId(UUID taskId) { this.taskId = taskId; }
    public String getPublicTestsJson() { return publicTestsJson; }
    public void setPublicTestsJson(String publicTestsJson) { this.publicTestsJson = publicTestsJson; }
    public String getHiddenTestsJson() { return hiddenTestsJson; }
    public void setHiddenTestsJson(String hiddenTestsJson) { this.hiddenTestsJson = hiddenTestsJson; }
    public String getCriteriaMappingJson() { return criteriaMappingJson; }
    public void setCriteriaMappingJson(String criteriaMappingJson) { this.criteriaMappingJson = criteriaMappingJson; }
    public String getRunCommand() { return runCommand; }
    public void setRunCommand(String runCommand) { this.runCommand = runCommand; }
    public int getDeterminismRuns() { return determinismRuns; }
    public void setDeterminismRuns(int determinismRuns) { this.determinismRuns = determinismRuns; }
    public boolean isDeterministic() { return deterministic; }
    public void setDeterministic(boolean deterministic) { this.deterministic = deterministic; }
    public String getPromptVersion() { return promptVersion; }
    public void setPromptVersion(String promptVersion) { this.promptVersion = promptVersion; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
