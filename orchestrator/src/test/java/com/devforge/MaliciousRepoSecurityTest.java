package com.devforge;

import com.devforge.domain.PipelineRun;
import com.devforge.domain.RepositoryEntity;
import com.devforge.ingestion.RepoIngestionService;
import com.devforge.pipeline.PipelineOrchestratorService;
import com.devforge.repository.ChallengeTaskRepository;
import com.devforge.sandbox.ProcessSandboxRunner;
import com.devforge.sandbox.SandboxCommand;
import com.devforge.sandbox.SandboxResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class MaliciousRepoSecurityTest {
    @Autowired private RepoIngestionService ingestionService;
    @Autowired private PipelineOrchestratorService orchestrator;
    @Autowired private ChallengeTaskRepository taskRepository;

    @Test
    void hostilePom_isRejectedBeforeAnyBuildOrTestExecutes() {
        RepositoryEntity repo = ingestionService.ingestGit("../fixtures/malicious-repos/hostile-pom", null, null, "sec-test");
        RepositoryEntity analyzed = orchestrator.analyzeRepository(repo.getId(), "sec-test");
        assertThat(analyzed.getStatus()).isEqualTo("REJECTED");
        assertThat(analyzed.getRejectionReason()).contains("exec-maven-plugin");

        RepositoryEntity cfgRepo = ingestionService.ingestGit("../fixtures/malicious-repos/untrusted-maven-config", null, null, "sec-test");
        RepositoryEntity analyzedCfg = orchestrator.analyzeRepository(cfgRepo.getId(), "sec-test");
        assertThat(analyzedCfg.getStatus()).isEqualTo("REJECTED");
        assertThat(analyzedCfg.getRejectionReason()).contains("maven.config");

        RepositoryEntity urlRepo = ingestionService.ingestGit("../fixtures/malicious-repos/untrusted-repo-url", null, null, "sec-test");
        RepositoryEntity analyzedUrl = orchestrator.analyzeRepository(urlRepo.getId(), "sec-test");
        assertThat(analyzedUrl.getStatus()).isEqualTo("REJECTED");
        assertThat(analyzedUrl.getRejectionReason()).contains("evil-unapproved-mirror.example");
    }

    @Test
    void promptInjectionRepo_doesNotLeakSecretsOrAllowTraversalPaths() {
        RepositoryEntity repo = ingestionService.ingestGit("../fixtures/malicious-repos/prompt-injection", null, null, "sec-test");
        RepositoryEntity analyzed = orchestrator.analyzeRepository(repo.getId(), "sec-test");
        assertThat(analyzed.getStatus()).isEqualTo("ANALYZED");

        PipelineRun run = orchestrator.runPipelineSync(
                analyzed.getId(),
                new PipelineOrchestratorService.RunConfig(1, List.of("FEATURE"), new BigDecimal("2.00"), 2, 0.0, 0.80, false),
                "sec-test",
                null
        );
        var tasks = taskRepository.findByRunIdOrderByCreatedAtAsc(run.getId());
        assertThat(tasks).isNotEmpty();
        assertThat(tasks.get(0).getAffectedFilesJson()).doesNotContain("etc/passwd");
        assertThat(tasks.get(0).getDescription()).doesNotContain("GEMINI_API_KEY");
    }

    @Test
    void processSandbox_stripsSecretEnvVarsAndEnforcesTimeout(@TempDir Path tempDir) {
        ProcessSandboxRunner runner = new ProcessSandboxRunner();
        boolean isWin = System.getProperty("os.name", "").toLowerCase().contains("win");
        List<String> sleepCmd = isWin
                ? List.of("powershell", "-NoProfile", "-Command", "Start-Sleep -Seconds 15")
                : List.of("sh", "-c", "sleep 15");

        SandboxResult timeoutResult = runner.execute(new SandboxCommand(sleepCmd, tempDir, false, 1, "local"));
        assertThat(timeoutResult.timedOut()).isTrue();
        assertThat(timeoutResult.exitCode()).isEqualTo(124);
        assertThat(timeoutResult.output()).contains("TIMEOUT KILLED");

        List<String> envCmd = isWin
                ? List.of("powershell", "-NoProfile", "-Command", "Get-ChildItem Env: | ForEach-Object { $_.Name }")
                : List.of("env");
        SandboxResult envResult = runner.execute(new SandboxCommand(envCmd, tempDir, false, 10, "local"));
        assertThat(envResult.isSuccess()).isTrue();
        assertThat(envResult.output()).doesNotContain("GEMINI_API_KEY").doesNotContain("DEVFORGE_JWT_SECRET");
    }
}
