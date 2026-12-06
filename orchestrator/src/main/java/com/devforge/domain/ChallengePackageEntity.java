package com.devforge.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "challenge_packages")
public class ChallengePackageEntity {
    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "task_id", nullable = false, unique = true)
    private UUID taskId;

    @Column(name = "package_dir", nullable = false)
    private String packageDir;

    @Column(name = "full_zip_path", nullable = false)
    private String fullZipPath;

    @Column(name = "public_zip_path", nullable = false)
    private String publicZipPath;

    @Column(name = "manifest_sha256", nullable = false)
    private String manifestSha256;

    @Column(name = "published_at", nullable = false)
    private Instant publishedAt = Instant.now();

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getTaskId() { return taskId; }
    public void setTaskId(UUID taskId) { this.taskId = taskId; }
    public String getPackageDir() { return packageDir; }
    public void setPackageDir(String packageDir) { this.packageDir = packageDir; }
    public String getFullZipPath() { return fullZipPath; }
    public void setFullZipPath(String fullZipPath) { this.fullZipPath = fullZipPath; }
    public String getPublicZipPath() { return publicZipPath; }
    public void setPublicZipPath(String publicZipPath) { this.publicZipPath = publicZipPath; }
    public String getManifestSha256() { return manifestSha256; }
    public void setManifestSha256(String manifestSha256) { this.manifestSha256 = manifestSha256; }
    public Instant getPublishedAt() { return publishedAt; }
    public void setPublishedAt(Instant publishedAt) { this.publishedAt = publishedAt; }
}
