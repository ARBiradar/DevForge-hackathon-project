package com.devforge.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "benchmark_suites")
public class BenchmarkSuite {
    @Id
    private UUID id = UUID.randomUUID();

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String mode;

    @Column(name = "repeat_count", nullable = false)
    private int repeatCount = 1;

    @Column(name = "total_runs", nullable = false)
    private int totalRuns;

    @Column(name = "total_generated", nullable = false)
    private int totalGenerated;

    @Column(name = "total_published", nullable = false)
    private int totalPublished;

    @Column(name = "yield_rate", nullable = false)
    private double yieldRate;

    @Column(name = "duplicate_rate", nullable = false)
    private double duplicateRate;

    @Column(name = "summary_json")
    private String summaryJson;

    @Column(name = "owner_username", nullable = false)
    private String ownerUsername = "admin";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getMode() { return mode; }
    public void setMode(String mode) { this.mode = mode; }
    public int getRepeatCount() { return repeatCount; }
    public void setRepeatCount(int repeatCount) { this.repeatCount = repeatCount; }
    public int getTotalRuns() { return totalRuns; }
    public void setTotalRuns(int totalRuns) { this.totalRuns = totalRuns; }
    public int getTotalGenerated() { return totalGenerated; }
    public void setTotalGenerated(int totalGenerated) { this.totalGenerated = totalGenerated; }
    public int getTotalPublished() { return totalPublished; }
    public void setTotalPublished(int totalPublished) { this.totalPublished = totalPublished; }
    public double getYieldRate() { return yieldRate; }
    public void setYieldRate(double yieldRate) { this.yieldRate = yieldRate; }
    public double getDuplicateRate() { return duplicateRate; }
    public void setDuplicateRate(double duplicateRate) { this.duplicateRate = duplicateRate; }
    public String getSummaryJson() { return summaryJson; }
    public void setSummaryJson(String summaryJson) { this.summaryJson = summaryJson; }
    public String getOwnerUsername() { return ownerUsername; }
    public void setOwnerUsername(String ownerUsername) { this.ownerUsername = ownerUsername; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
