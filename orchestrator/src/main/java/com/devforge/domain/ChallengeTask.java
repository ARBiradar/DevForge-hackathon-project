package com.devforge.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "challenge_tasks")
public class ChallengeTask {
    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "run_id", nullable = false)
    private UUID runId;

    @Column(name = "external_task_id", nullable = false)
    private String externalTaskId;

    @Column(name = "task_type", nullable = false)
    private String taskType;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String description;

    @Column(name = "requirements_json", nullable = false)
    private String requirementsJson;

    @Column(name = "acceptance_criteria_json", nullable = false)
    private String acceptanceCriteriaJson;

    @Column(name = "affected_files_json", nullable = false)
    private String affectedFilesJson;

    @Column(name = "hints_json")
    private String hintsJson;

    @Column(name = "difficulty_label", nullable = false)
    private String difficultyLabel;

    @Column(name = "difficulty_score", nullable = false)
    private int difficultyScore;

    @Column(name = "difficulty_components_json")
    private String difficultyComponentsJson;

    @Column(name = "quality_score", nullable = false)
    private double qualityScore;

    @Column(name = "max_similarity_score", nullable = false)
    private double maxSimilarityScore;

    @Column(name = "duplicate_of_task_id")
    private String duplicateOfTaskId;

    @Column(nullable = false)
    private String state;

    @Column(name = "rejection_reason")
    private String rejectionReason;

    @Column(name = "prompt_version")
    private String promptVersion;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getRunId() { return runId; }
    public void setRunId(UUID runId) { this.runId = runId; }
    public String getExternalTaskId() { return externalTaskId; }
    public void setExternalTaskId(String externalTaskId) { this.externalTaskId = externalTaskId; }
    public String getTaskType() { return taskType; }
    public void setTaskType(String taskType) { this.taskType = taskType; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getRequirementsJson() { return requirementsJson; }
    public void setRequirementsJson(String requirementsJson) { this.requirementsJson = requirementsJson; }
    public String getAcceptanceCriteriaJson() { return acceptanceCriteriaJson; }
    public void setAcceptanceCriteriaJson(String acceptanceCriteriaJson) { this.acceptanceCriteriaJson = acceptanceCriteriaJson; }
    public String getAffectedFilesJson() { return affectedFilesJson; }
    public void setAffectedFilesJson(String affectedFilesJson) { this.affectedFilesJson = affectedFilesJson; }
    public String getHintsJson() { return hintsJson; }
    public void setHintsJson(String hintsJson) { this.hintsJson = hintsJson; }
    public String getDifficultyLabel() { return difficultyLabel; }
    public void setDifficultyLabel(String difficultyLabel) { this.difficultyLabel = difficultyLabel; }
    public int getDifficultyScore() { return difficultyScore; }
    public void setDifficultyScore(int difficultyScore) { this.difficultyScore = difficultyScore; }
    public String getDifficultyComponentsJson() { return difficultyComponentsJson; }
    public void setDifficultyComponentsJson(String difficultyComponentsJson) { this.difficultyComponentsJson = difficultyComponentsJson; }
    public double getQualityScore() { return qualityScore; }
    public void setQualityScore(double qualityScore) { this.qualityScore = qualityScore; }
    public double getMaxSimilarityScore() { return maxSimilarityScore; }
    public void setMaxSimilarityScore(double maxSimilarityScore) { this.maxSimilarityScore = maxSimilarityScore; }
    public String getDuplicateOfTaskId() { return duplicateOfTaskId; }
    public void setDuplicateOfTaskId(String duplicateOfTaskId) { this.duplicateOfTaskId = duplicateOfTaskId; }
    public String getState() { return state; }
    public void setState(String state) { this.state = state; }
    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }
    public String getPromptVersion() { return promptVersion; }
    public void setPromptVersion(String promptVersion) { this.promptVersion = promptVersion; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
