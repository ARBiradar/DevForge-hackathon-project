package com.devforge.ingestion;

import com.devforge.config.DevForgeProperties;
import com.devforge.domain.RepositoryEntity;
import com.devforge.repository.RepositoryEntityRepository;
import com.devforge.security.AuditService;
import com.devforge.security.SecretRedactor;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.TransportHttp;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class RepoIngestionService {
    private final GitUrlValidator urlValidator;
    private final SafeZipExtractor zipExtractor;
    private final LicenseDetector licenseDetector;
    private final DevForgeProperties properties;
    private final RepositoryEntityRepository repoRepository;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public RepoIngestionService(
            GitUrlValidator urlValidator,
            SafeZipExtractor zipExtractor,
            LicenseDetector licenseDetector,
            DevForgeProperties properties,
            RepositoryEntityRepository repoRepository,
            AuditService auditService,
            ObjectMapper objectMapper) {
        this.urlValidator = urlValidator;
        this.zipExtractor = zipExtractor;
        this.licenseDetector = licenseDetector;
        this.properties = properties;
        this.repoRepository = repoRepository;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public RepositoryEntity ingestGit(String sourceUrl, String branch, String commitHash, String actor) {
        GitUrlValidator.ValidatedSource validated = urlValidator.validate(sourceUrl);
        UUID id = UUID.randomUUID();
        Path workspace = Path.of(properties.getStorage().getWorkspacesDir(), "repos", id.toString()).toAbsolutePath()
                .normalize();
        try {
            Files.createDirectories(workspace);
            String pinnedCommit;
            if (validated.localFixture()) {
                copyDirectory(validated.localPath(), workspace);
                rejectSymlinksAndUnsafeGit(workspace);
                pinnedCommit = initOrReadGitCommit(workspace, commitHash);
            } else {
                urlValidator.validateHostResolvesPublic(java.net.URI.create(validated.normalizedUrl()).getHost());
                SsrfSafeHttpConnectionFactory ssrfConnFactory = new SsrfSafeHttpConnectionFactory(urlValidator);
                var cloneCmd = Git.cloneRepository()
                        .setURI(validated.normalizedUrl())
                        .setCloneSubmodules(false)
                        .setTimeout(Math.max(5, properties.getGit().getCloneTimeoutSeconds()))
                        .setTransportConfigCallback(transport -> {
                            if (transport instanceof TransportHttp th) {
                                th.setHttpConnectionFactory(ssrfConnFactory);
                            }
                        })
                        .setDirectory(workspace.toFile());
                CredentialsProvider creds = resolveCredentialsProvider(validated.normalizedUrl());
                if (creds != null) {
                    cloneCmd.setCredentialsProvider(creds);
                }
                if (branch != null && !branch.isBlank()) {
                    cloneCmd.setBranch(branch);
                }
                try (Git git = cloneCmd.call()) {
                    if (commitHash != null && !commitHash.isBlank()) {
                        git.checkout().setName(commitHash.trim()).call();
                    }
                    ObjectId head = git.getRepository().resolve("HEAD");
                    pinnedCommit = head != null ? head.getName() : "unknown";
                }
                rejectSymlinksAndUnsafeGit(workspace);
            }
            return finalizeIngestion(id, deriveName(sourceUrl), validated.normalizedUrl(), "GIT", branch, pinnedCommit,
                    workspace, actor);
        } catch (IllegalArgumentException ex) {
            deleteQuietly(workspace);
            throw ex;
        } catch (Exception ex) {
            deleteQuietly(workspace);
            throw new IllegalStateException("Failed to clone/ingest repository: " + SecretRedactor.redact(ex.getMessage()), ex);
        }
    }

    public CredentialsProvider resolveCredentialsProvider(String normalizedUrl) {
        String token = properties.getGit().getGithubToken();
        if (token == null || token.isBlank() || normalizedUrl == null) {
            return null;
        }
        try {
            String host = java.net.URI.create(normalizedUrl).getHost();
            if (host != null && properties.getGit().getCredentialHosts().stream()
                    .anyMatch(h -> h.equalsIgnoreCase(host))) {
                return new UsernamePasswordCredentialsProvider("x-access-token", token.trim());
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    @Transactional
    public RepositoryEntity ingestZip(MultipartFile file, String actor) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("ZIP file must not be empty");
        }
        UUID id = UUID.randomUUID();
        Path workspace = Path.of(properties.getStorage().getWorkspacesDir(), "repos", id.toString()).toAbsolutePath()
                .normalize();
        try {
            zipExtractor.extract(file.getInputStream(), workspace, properties.getGit().getMaxZipSizeBytes(),
                    file.getSize());
            Path effectiveRoot = unwrapSingleTopDirectory(workspace);
            rejectSymlinksAndUnsafeGit(effectiveRoot);
            String commit = initOrReadGitCommit(effectiveRoot, null);
            String name = file.getOriginalFilename() != null ? file.getOriginalFilename().replaceAll("\\.zip$", "")
                    : "zip-upload";
            return finalizeIngestion(id, name, "zip://" + name, "ZIP", "main", commit, effectiveRoot, actor);
        } catch (IllegalArgumentException ex) {
            deleteQuietly(workspace);
            throw ex;
        } catch (Exception ex) {
            deleteQuietly(workspace);
            throw new IllegalStateException("Failed to extract ZIP repository: " + ex.getMessage(), ex);
        }
    }

    private RepositoryEntity finalizeIngestion(
            UUID id,
            String name,
            String sourceUrl,
            String sourceType,
            String branch,
            String commitHash,
            Path workspace,
            String actor) throws IOException {
        RepoStats stats = computeStats(workspace);
        LicenseDetector.LicenseInfo license = licenseDetector.detect(workspace);

        RepositoryEntity entity = new RepositoryEntity();
        entity.setId(id);
        entity.setName(name);
        entity.setSourceUrl(sourceUrl);
        entity.setSourceType(sourceType);
        entity.setBranch(branch != null && !branch.isBlank() ? branch : "main");
        entity.setCommitHash(commitHash);
        entity.setLocalClonePath(workspace.toString());
        entity.setOwnerUsername(actor != null && !actor.isBlank() ? actor.trim() : "admin");
        entity.setLicenseSpdx(license.spdx());
        entity.setLicenseWarning(license.warning());
        entity.setSizeBytes(stats.sizeBytes());
        entity.setLineCount(stats.lineCount());

        if (stats.sizeBytes() > properties.getGit().getMaxRepoSizeBytes()) {
            entity.setStatus("REJECTED");
            entity.setRejectionReason("Repository size exceeds 200 MB limit (" + stats.sizeBytes() + " bytes)");
        } else {
            entity.setStatus("INGESTED");
        }

        RepositoryEntity saved = repoRepository.save(entity);
        String auditDetails = objectMapper.writeValueAsString(java.util.Map.of(
                "sourceType", sourceType,
                "commit", commitHash));
        auditService.record(actor, "REPO_INGESTED", "REPOSITORY", saved.getId().toString(), auditDetails);
        return saved;
    }

    private String initOrReadGitCommit(Path dir, String requestedCommit) throws Exception {
        if (Files.isDirectory(dir.resolve(".git"))) {
            try (Git git = Git.open(dir.toFile())) {
                if (requestedCommit != null && !requestedCommit.isBlank()) {
                    git.checkout().setName(requestedCommit.trim()).call();
                }
                ObjectId head = git.getRepository().resolve("HEAD");
                if (head != null) {
                    return head.getName();
                }
            }
        }
        try (Git git = Git.init().setDirectory(dir.toFile()).call()) {
            git.add().addFilepattern(".").call();
            RevCommit commit = git.commit()
                    .setMessage("DevForge pinned baseline")
                    .setAuthor("DevForge", "devforge@local")
                    .call();
            return commit.getId().getName();
        }
    }

    private Path unwrapSingleTopDirectory(Path workspace) throws IOException {
        try (var stream = Files.list(workspace)) {
            var entries = stream.toList();
            if (entries.size() == 1 && Files.isDirectory(entries.get(0))) {
                return entries.get(0);
            }
        }
        return workspace;
    }

    private record RepoStats(long sizeBytes, int lineCount) {
    }

    private RepoStats computeStats(Path root) throws IOException {
        final long[] bytes = { 0L };
        final int[] lines = { 0 };
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                String name = dir.getFileName() != null ? dir.getFileName().toString() : "";
                if (name.equals(".git") || name.equals("target") || name.equals("node_modules")
                        || name.equals("__pycache__")) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                bytes[0] += attrs.size();
                String fn = file.getFileName().toString();
                if (fn.endsWith(".java") || fn.endsWith(".py") || fn.endsWith(".xml") || fn.endsWith(".yml")) {
                    try {
                        lines[0] += Files.readAllLines(file).size();
                    } catch (IOException ignored) {
                    }
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return new RepoStats(bytes[0], lines[0]);
    }

    private static void rejectSymlinksAndUnsafeGit(Path root) throws IOException {
        if (Files.exists(root.resolve(".gitmodules"))) {
            throw new IllegalArgumentException("Git submodules (.gitmodules) are prohibited in untrusted repositories");
        }
        Path hooksDir = root.resolve(".git/hooks");
        if (Files.isDirectory(hooksDir)) {
            deleteQuietly(hooksDir);
        }
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (Files.isSymbolicLink(dir)) {
                    throw new IllegalArgumentException("Symbolic link directory prohibited in repository: " + root.relativize(dir));
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (Files.isSymbolicLink(file)) {
                    throw new IllegalArgumentException("Symbolic link prohibited in repository: " + root.relativize(file));
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void copyDirectory(Path src, Path dst) throws IOException {
        Files.walkFileTree(src, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (Files.isSymbolicLink(dir)) {
                    throw new IllegalArgumentException("Symbolic link directory prohibited in fixture: " + src.relativize(dir));
                }
                String name = dir.getFileName() != null ? dir.getFileName().toString() : "";
                if (name.equals("target") || name.equals(".git")) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                Files.createDirectories(dst.resolve(src.relativize(dir)));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (Files.isSymbolicLink(file)) {
                    throw new IllegalArgumentException("Symbolic link file prohibited in fixture: " + src.relativize(file));
                }
                Files.copy(file, dst.resolve(src.relativize(file)), StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    public static void deleteQuietly(Path path) {
        if (path == null || !Files.exists(path)) {
            return;
        }
        try {
            Files.walkFileTree(path, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    Files.deleteIfExists(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                    Files.deleteIfExists(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ignored) {
        }
    }

    private static String deriveName(String sourceUrl) {
        String clean = sourceUrl.replace("\\", "/").replaceAll("/+$", "");
        int idx = clean.lastIndexOf('/');
        String last = idx >= 0 ? clean.substring(idx + 1) : clean;
        return last.replaceAll("\\.git$", "");
    }

    public static String sha256Hex(String content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(content.getBytes());
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            return "";
        }
    }
}
