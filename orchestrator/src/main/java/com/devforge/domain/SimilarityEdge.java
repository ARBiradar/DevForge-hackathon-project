package com.devforge.domain;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "similarity_edges")
public class SimilarityEdge {
    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "run_id", nullable = false)
    private UUID runId;

    @Column(name = "task_a_id", nullable = false)
    private String taskAId;

    @Column(name = "task_b_id", nullable = false)
    private String taskBId;

    @Column(name = "cosine_score", nullable = false)
    private double cosineScore;

    @Column(name = "structural_score", nullable = false)
    private double structuralScore;

    @Column(name = "combined_score", nullable = false)
    private double combinedScore;

    @Column(name = "is_duplicate", nullable = false)
    private boolean isDuplicate;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getRunId() { return runId; }
    public void setRunId(UUID runId) { this.runId = runId; }
    public String getTaskAId() { return taskAId; }
    public void setTaskAId(String taskAId) { this.taskAId = taskAId; }
    public String getTaskBId() { return taskBId; }
    public void setTaskBId(String taskBId) { this.taskBId = taskBId; }
    public double getCosineScore() { return cosineScore; }
    public void setCosineScore(double cosineScore) { this.cosineScore = cosineScore; }
    public double getStructuralScore() { return structuralScore; }
    public void setStructuralScore(double structuralScore) { this.structuralScore = structuralScore; }
    public double getCombinedScore() { return combinedScore; }
    public void setCombinedScore(double combinedScore) { this.combinedScore = combinedScore; }
    public boolean isDuplicate() { return isDuplicate; }
    public void setDuplicate(boolean duplicate) { isDuplicate = duplicate; }
}
