package com.devforge.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "repositories")
public class RepositoryEntity {
    @Id
    private UUID id = UUID.randomUUID();

    @Column(nullable = false)
    private String name;

    @Column(name = "source_url", nullable = false)
    private String sourceUrl;

    @Column(name = "source_type", nullable = false)
    private String sourceType;

    @Column(name = "commit_hash", nullable = false)
    private String commitHash;

    private String branch;

    @Column(name = "local_clone_path")
    private String localClonePath;

    private String language;
    private String framework;

    @Column(name = "build_tool")
    private String buildTool;

    @Column(name = "runtime_version")
    private String runtimeVersion;

    @Column(name = "license_spdx")
    private String licenseSpdx;

    @Column(name = "license_warning", nullable = false)
    private boolean licenseWarning;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "line_count", nullable = false)
    private int lineCount;

    @Column(nullable = false)
    private String status;

    @Column(name = "rejection_reason")
    private String rejectionReason;

    @Column(name = "baseline_passed", nullable = false)
    private int baselinePassed;

    @Column(name = "baseline_failed", nullable = false)
    private int baselineFailed;

    @Column(name = "coverage_percent", nullable = false)
    private double coveragePercent;

    @Column(name = "code_map_json")
    private String codeMapJson;

    @Column(name = "analysis_json")
    private String analysisJson;

    @Column(name = "owner_username", nullable = false)
    private String ownerUsername = "admin";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getSourceUrl() { return sourceUrl; }
    public void setSourceUrl(String sourceUrl) { this.sourceUrl = sourceUrl; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String sourceType) { this.sourceType = sourceType; }
    public String getCommitHash() { return commitHash; }
    public void setCommitHash(String commitHash) { this.commitHash = commitHash; }
    public String getBranch() { return branch; }
    public void setBranch(String branch) { this.branch = branch; }
    public String getLocalClonePath() { return localClonePath; }
    public void setLocalClonePath(String localClonePath) { this.localClonePath = localClonePath; }
    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }
    public String getFramework() { return framework; }
    public void setFramework(String framework) { this.framework = framework; }
    public String getBuildTool() { return buildTool; }
    public void setBuildTool(String buildTool) { this.buildTool = buildTool; }
    public String getRuntimeVersion() { return runtimeVersion; }
    public void setRuntimeVersion(String runtimeVersion) { this.runtimeVersion = runtimeVersion; }
    public String getLicenseSpdx() { return licenseSpdx; }
    public void setLicenseSpdx(String licenseSpdx) { this.licenseSpdx = licenseSpdx; }
    public boolean isLicenseWarning() { return licenseWarning; }
    public void setLicenseWarning(boolean licenseWarning) { this.licenseWarning = licenseWarning; }
    public long getSizeBytes() { return sizeBytes; }
    public void setSizeBytes(long sizeBytes) { this.sizeBytes = sizeBytes; }
    public int getLineCount() { return lineCount; }
    public void setLineCount(int lineCount) { this.lineCount = lineCount; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }
    public int getBaselinePassed() { return baselinePassed; }
    public void setBaselinePassed(int baselinePassed) { this.baselinePassed = baselinePassed; }
    public int getBaselineFailed() { return baselineFailed; }
    public void setBaselineFailed(int baselineFailed) { this.baselineFailed = baselineFailed; }
    public double getCoveragePercent() { return coveragePercent; }
    public void setCoveragePercent(double coveragePercent) { this.coveragePercent = coveragePercent; }
    public String getCodeMapJson() { return codeMapJson; }
    public void setCodeMapJson(String codeMapJson) { this.codeMapJson = codeMapJson; }
    public String getAnalysisJson() { return analysisJson; }
    public void setAnalysisJson(String analysisJson) { this.analysisJson = analysisJson; }
    public String getOwnerUsername() { return ownerUsername; }
    public void setOwnerUsername(String ownerUsername) { this.ownerUsername = ownerUsername; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
