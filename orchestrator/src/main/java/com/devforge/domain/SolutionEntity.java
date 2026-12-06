package com.devforge.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "solutions")
public class SolutionEntity {
    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "task_id", nullable = false, unique = true)
    private UUID taskId;

    @Column(name = "patch_diff")
    private String patchDiff;

    @Column(name = "attempts_used", nullable = false)
    private int attemptsUsed;

    @Column(name = "attempt_logs_json")
    private String attemptLogsJson;

    @Column(name = "lint_passed", nullable = false)
    private boolean lintPassed;

    @Column(name = "existing_tests_untouched", nullable = false)
    private boolean existingTestsUntouched = true;

    @Column(nullable = false)
    private boolean passed;

    @Column(name = "prompt_version")
    private String promptVersion;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getTaskId() { return taskId; }
    public void setTaskId(UUID taskId) { this.taskId = taskId; }
    public String getPatchDiff() { return patchDiff; }
    public void setPatchDiff(String patchDiff) { this.patchDiff = patchDiff; }
    public int getAttemptsUsed() { return attemptsUsed; }
    public void setAttemptsUsed(int attemptsUsed) { this.attemptsUsed = attemptsUsed; }
    public String getAttemptLogsJson() { return attemptLogsJson; }
    public void setAttemptLogsJson(String attemptLogsJson) { this.attemptLogsJson = attemptLogsJson; }
    public boolean isLintPassed() { return lintPassed; }
    public void setLintPassed(boolean lintPassed) { this.lintPassed = lintPassed; }
    public boolean isExistingTestsUntouched() { return existingTestsUntouched; }
    public void setExistingTestsUntouched(boolean existingTestsUntouched) { this.existingTestsUntouched = existingTestsUntouched; }
    public boolean isPassed() { return passed; }
    public void setPassed(boolean passed) { this.passed = passed; }
    public String getPromptVersion() { return promptVersion; }
    public void setPromptVersion(String promptVersion) { this.promptVersion = promptVersion; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
