package com.devforge.pipeline;

import com.devforge.adapter.LanguageAdapter;
import com.devforge.ai.ContextRetrievalService;
import com.devforge.ai.LlmGateway;
import com.devforge.ai.LlmRequest;
import com.devforge.ai.LlmResponse;
import com.devforge.config.DevForgeProperties;
import com.devforge.domain.ChallengeTask;
import com.devforge.domain.PipelineRun;
import com.devforge.domain.RepositoryEntity;
import com.devforge.domain.SolutionEntity;
import com.devforge.ingestion.RepoIngestionService;
import com.devforge.repository.ChallengeTaskRepository;
import com.devforge.repository.SolutionRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.diff.DiffFormatter;
import org.eclipse.jgit.diff.RawTextComparator;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.treewalk.CanonicalTreeParser;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

/**
 * Generates reference solutions in isolated per-task git workspaces with bounded self-repair (FR-020..FR-025).
 */
@Service
public class SolutionAgentService {
    private final LlmGateway llmGateway;
    private final ContextRetrievalService contextService;
    private final SolutionRepository solutionRepository;
    private final ChallengeTaskRepository taskRepository;
    private final ObjectMapper objectMapper;
    private final DevForgeProperties properties;

    public SolutionAgentService(
            LlmGateway llmGateway,
            ContextRetrievalService contextService,
            SolutionRepository solutionRepository,
            ChallengeTaskRepository taskRepository,
            ObjectMapper objectMapper,
            DevForgeProperties properties
    ) {
        this.llmGateway = llmGateway;
        this.contextService = contextService;
        this.solutionRepository = solutionRepository;
        this.taskRepository = taskRepository;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public SolutionEntity solveTask(
            PipelineRun run,
            RepositoryEntity repo,
            ChallengeTask task,
            LanguageAdapter adapter,
            int maxAttempts
    ) {
        task.setState("SOLVING");
        taskRepository.save(task);

        Path sourceRepo = Path.of(repo.getLocalClonePath()).toAbsolutePath().normalize();
        Path taskWorkspace = Path.of(properties.getStorage().getWorkspacesDir(),
                "runs", run.getId().toString(), task.getExternalTaskId(), "solve").toAbsolutePath().normalize();

        List<String> attemptLogs = new ArrayList<>();
        String promptVersion = "solution-agent-v1.0.0";
        String patchDiff = "";
        boolean existingTestsUntouched = true;
        boolean passed = false;
        int attemptsUsed = 0;

        try {
            RepoIngestionService.deleteQuietly(taskWorkspace);
            copyGitWorkspace(sourceRepo, taskWorkspace);
            List<String> affected = objectMapper.readValue(task.getAffectedFilesJson(), new TypeReference<>() {});
            String focusedContext = contextService.buildFocusedFileContext(taskWorkspace, affected);
            String lastErrorLog = "";

            for (int attempt = 1; attempt <= Math.max(1, maxAttempts); attempt++) {
                attemptsUsed = attempt;
                resetWorkspaceToHead(taskWorkspace);

                String userPrompt = "Task: " + task.getTitle() + "\nDescription: " + task.getDescription()
                        + "\nRequirements: " + task.getRequirementsJson()
                        + "\nAcceptanceCriteria: " + task.getAcceptanceCriteriaJson()
                        + "\nAffectedFiles: " + task.getAffectedFilesJson()
                        + "\n" + focusedContext
                        + (lastErrorLog.isBlank() ? "" : "\nPrevious Build/Test Error Log:\n" + lastErrorLog);

                LlmResponse resp = llmGateway.generate(new LlmRequest(
                        run.getId(), task.getId(), "SOLUTION_AGENT", "solution-agent-v1.md",
                        "Implement the task cleanly without altering any existing test files.",
                        userPrompt, properties.getAi().getTemperature(), 4000
                ));
                promptVersion = resp.promptVersion();

                JsonNode root = objectMapper.readTree(QualityRubricEvaluator.extractJson(resp.content()));
                JsonNode filesNode = root.path("files");
                if (!filesNode.isObject() || filesNode.isEmpty()) {
                    lastErrorLog = "LLM returned empty files map";
                    attemptLogs.add("Attempt " + attempt + ": " + lastErrorLog);
                    continue;
                }

                boolean touchedTest = false;
                Iterator<Map.Entry<String, JsonNode>> fields = filesNode.fields();
                while (fields.hasNext()) {
                    Map.Entry<String, JsonNode> entry = fields.next();
                    String rel = entry.getKey().replace("\\", "/");
                    if (isProtectedPath(rel)) {
                        touchedTest = true;
                        break;
                    }
                    Path target = taskWorkspace.resolve(rel).normalize();
                    if (!target.startsWith(taskWorkspace) || Files.isSymbolicLink(target)) {
                        throw new IllegalArgumentException("Path traversal or symlink escape in solution output: " + rel);
                    }
                    Files.createDirectories(target.getParent());
                    Path realParent = target.getParent().toRealPath();
                    if (!realParent.startsWith(taskWorkspace.toRealPath())) {
                        throw new IllegalArgumentException("Symlink parent escape in solution output: " + rel);
                    }
                    Files.writeString(target, entry.getValue().asText());
                }

                if (touchedTest) {
                    existingTestsUntouched = false;
                    lastErrorLog = "Rejected: Solution attempted to modify pre-existing test files (FR-024)";
                    attemptLogs.add("Attempt " + attempt + ": " + lastErrorLog);
                    break;
                }

                LanguageAdapter.TestExecutionResult buildRes = adapter.build(taskWorkspace);
                attemptLogs.add("Attempt " + attempt + " build exit=" + buildRes.success() + " passed=" + buildRes.passedCount() + " failed=" + buildRes.failedCount());
                if (buildRes.success()) {
                    patchDiff = generateGitDiff(taskWorkspace);
                    if (!patchDiff.isBlank()) {
                        passed = true;
                        break;
                    }
                    lastErrorLog = "Solution produced empty git diff";
                } else {
                    lastErrorLog = truncate(buildRes.output(), 3000);
                }
            }
        } catch (Exception ex) {
            attemptLogs.add("Error: " + ex.getMessage());
        } finally {
            RepoIngestionService.deleteQuietly(taskWorkspace);
        }

        SolutionEntity sol = solutionRepository.findByTaskId(task.getId()).orElseGet(SolutionEntity::new);
        sol.setTaskId(task.getId());
        sol.setPatchDiff(patchDiff);
        sol.setAttemptsUsed(attemptsUsed);
        sol.setLintPassed(passed);
        sol.setExistingTestsUntouched(existingTestsUntouched);
        sol.setPassed(passed && existingTestsUntouched);
        sol.setPromptVersion(promptVersion);
        try {
            sol.setAttemptLogsJson(objectMapper.writeValueAsString(attemptLogs));
        } catch (Exception ignored) {
            sol.setAttemptLogsJson("[]");
        }
        SolutionEntity saved = solutionRepository.save(sol);

        if (!saved.isPassed()) {
            task.setState("REJECTED");
            task.setRejectionReason(!existingTestsUntouched
                    ? "Solution attempted to modify pre-existing test files (FR-024)"
                    : "Reference solution failed build/regression within " + attemptsUsed + " attempts");
            taskRepository.save(task);
        }
        return saved;
    }

    public static boolean isProtectedPath(String relPath) {
        if (relPath == null || relPath.isBlank()) {
            return true;
        }
        String norm = Path.of(relPath.replace("\\", "/")).normalize().toString().replace("\\", "/");
        if (norm.startsWith("../") || norm.equals("..") || norm.startsWith("/")) {
            return true;
        }
        String lower = norm.toLowerCase();
        if (lower.startsWith("src/test/") || lower.contains("/src/test/")
                || lower.startsWith("tests/") || lower.contains("/tests/")) {
            return true;
        }
        return lower.equals("pom.xml") || lower.endsWith("/pom.xml")
                || lower.startsWith(".mvn/") || lower.contains("/.mvn/")
                || lower.equals("mvnw") || lower.equals("mvnw.cmd")
                || lower.equals("pyproject.toml") || lower.equals("pytest.ini")
                || lower.equals("setup.py") || lower.equals("setup.cfg");
    }

    public static boolean isPreExistingTestPath(String relPath, Path workspace) {
        return isProtectedPath(relPath);
    }

    public static void copyGitWorkspace(Path src, Path dst) throws IOException {
        Files.walkFileTree(src, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (Files.isSymbolicLink(dir)) {
                    throw new IllegalArgumentException("Symbolic link directory prohibited in workspace: " + src.relativize(dir));
                }
                String name = dir.getFileName() != null ? dir.getFileName().toString() : "";
                if (name.equals("target") || name.equals("__pycache__") || name.equals(".pytest_cache")) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                Files.createDirectories(dst.resolve(src.relativize(dir)));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (Files.isSymbolicLink(file)) {
                    throw new IllegalArgumentException("Symbolic link file prohibited in workspace: " + src.relativize(file));
                }
                Files.copy(file, dst.resolve(src.relativize(file)), StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void resetWorkspaceToHead(Path workspace) throws Exception {
        try (Git git = Git.open(workspace.toFile())) {
            git.reset().setMode(org.eclipse.jgit.api.ResetCommand.ResetType.HARD).call();
            git.clean().setCleanDirectories(true).setForce(true).call();
        }
    }

    private String generateGitDiff(Path workspace) throws Exception {
        try (Git git = Git.open(workspace.toFile())) {
            git.add().addFilepattern(".").call();
            Repository repo = git.getRepository();
            var headId = repo.resolve("HEAD^{tree}");
            try (var reader = repo.newObjectReader(); var out = new ByteArrayOutputStream()) {
                CanonicalTreeParser oldTree = new CanonicalTreeParser();
                oldTree.reset(reader, headId);
                var dc = new org.eclipse.jgit.dircache.DirCacheIterator(repo.readDirCache());
                try (DiffFormatter df = new DiffFormatter(out)) {
                    df.setRepository(repo);
                    df.setDiffComparator(RawTextComparator.DEFAULT);
                    df.setDetectRenames(true);
                    df.format(oldTree, dc);
                    df.flush();
                }
                return out.toString(StandardCharsets.UTF_8);
            }
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(s.length() - max);
    }
}
