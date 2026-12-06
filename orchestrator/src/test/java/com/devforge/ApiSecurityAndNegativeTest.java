package com.devforge;

import com.devforge.domain.AppUser;
import com.devforge.domain.ChallengePackageEntity;
import com.devforge.domain.ChallengeTask;
import com.devforge.domain.PipelineRun;
import com.devforge.domain.RepositoryEntity;
import com.devforge.domain.SolutionEntity;
import com.devforge.domain.TestSuiteEntity;
import com.devforge.repository.AppUserRepository;
import com.devforge.repository.ChallengePackageRepository;
import com.devforge.repository.ChallengeTaskRepository;
import com.devforge.repository.PipelineRunRepository;
import com.devforge.repository.RepositoryEntityRepository;
import com.devforge.repository.SolutionRepository;
import com.devforge.repository.TestSuiteRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ApiSecurityAndNegativeTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private RepositoryEntityRepository repoRepository;
    @Autowired private PipelineRunRepository runRepository;
    @Autowired private ChallengeTaskRepository taskRepository;
    @Autowired private ChallengePackageRepository packageRepository;
    @Autowired private SolutionRepository solutionRepository;
    @Autowired private TestSuiteRepository testSuiteRepository;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private String loginAs(String username, String password) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode node = objectMapper.readTree(body);
        return node.get("token").asText();
    }

    @Test
    void unauthenticatedRequests_return401() throws Exception {
        mockMvc.perform(get("/api/v1/repositories")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/metrics")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/repositories/ingest/git")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceUrl\":\"https://github.com/a/b\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void publicEndpoints_openApiAndHealth_accessibleWithoutAuth() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("devforge-orchestrator"))
                .andExpect(jsonPath("$.version").value("1.0.0"))
                .andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/openapi.yaml")).andExpect(status().isOk());
    }

    @Test
    void invalidLogin_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nonexistent-user\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());

        AppUser disabled = new AppUser();
        disabled.setUsername("disabled-user");
        disabled.setPasswordHash(passwordEncoder.encode("DisabledPass1!"));
        disabled.setRole("AUTHOR");
        disabled.setEnabled(false);
        appUserRepository.save(disabled);
        try {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"disabled-user\",\"password\":\"DisabledPass1!\"}"))
                    .andExpect(status().isUnauthorized());
        } finally {
            appUserRepository.delete(disabled);
        }
    }

    @Test
    void authorCannotDeleteRepository_adminCan() throws Exception {
        String authorToken = loginAs("author", "author123!");
        String adminToken = loginAs("admin", "admin123!");

        RepositoryEntity r = new RepositoryEntity();
        r.setName("temp-repo");
        r.setSourceUrl("https://github.com/example/temp");
        r.setSourceType("GIT");
        r.setCommitHash("1234567890abcdef");
        r.setStatus("INGESTED");
        r = repoRepository.save(r);

        mockMvc.perform(delete("/api/v1/repositories/" + r.getId())
                        .header("Authorization", "Bearer " + authorToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/repositories/" + r.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
    }

    @Test
    void ssrfUrlAndZipSlipUpload_areRejectedWith400() throws Exception {
        String token = loginAs("admin", "admin123!");

        mockMvc.perform(post("/api/v1/repositories/ingest/git")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceUrl\":\"http://169.254.169.254/latest/meta-data\"}"))
                .andExpect(status().isBadRequest());

        ByteArrayOutputStream slip = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(slip)) {
            zos.putNextEntry(new ZipEntry("../../outside.txt"));
            zos.write("bad".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        MockMultipartFile file = new MockMultipartFile("file", "evil.zip", "application/zip", slip.toByteArray());
        mockMvc.perform(multipart("/api/v1/repositories/ingest/zip")
                        .file(file)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    @Test
    void publishGate_blocksUnvalidatedTaskWith409() throws Exception {
        String token = loginAs("admin", "admin123!");
        RepositoryEntity repo = new RepositoryEntity();
        repo.setName("gate-repo");
        repo.setSourceUrl("https://github.com/example/gate");
        repo.setSourceType("GIT");
        repo.setCommitHash("abcdef");
        repo.setStatus("ANALYZED");
        repo = repoRepository.save(repo);

        PipelineRun run = new PipelineRun();
        run.setRepositoryId(repo.getId());
        run.setInitiatedBy("admin");
        run.setStatus("RUNNING");
        run.setCurrentStep("GENERATING");
        run.setLlmProvider("mock");
        run.setLlmModel("mock");
        run.setSandboxMode("process");
        run.setSandboxImageDigest("host");
        run.setBudgetCapUsd(new BigDecimal("5.00"));
        run.setRequestedTasks(1);
        run = runRepository.save(run);

        ChallengeTask task = new ChallengeTask();
        task.setRunId(run.getId());
        task.setExternalTaskId("UNVAL-1");
        task.setTaskType("FEATURE");
        task.setTitle("Unvalidated Task");
        task.setDescription("Desc");
        task.setRequirementsJson("[\"R1\"]");
        task.setAcceptanceCriteriaJson("[\"AC1\"]");
        task.setAffectedFilesJson("[\"A.java\"]");
        task.setDifficultyLabel("EASY");
        task.setState("GENERATED");
        task = taskRepository.save(task);

        mockMvc.perform(post("/api/v1/tasks/" + task.getId() + "/publish")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("FR-045")));
    }

    @Test
    void regression_malformedJsonInvalidUuidOutOfRangeParamsAndCompletedResume_def008_def011() throws Exception {
        String token = loginAs("admin", "admin123!");

        // Malformed JSON -> clean 400 JSON
        mockMvc.perform(post("/api/v1/repositories/ingest/git")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{bad-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());

        // Invalid UUID -> clean 400 JSON
        mockMvc.perform(get("/api/v1/tasks/not-a-uuid")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());

        // Out-of-range RunConfig parameters -> 400
        RepositoryEntity repo = new RepositoryEntity();
        repo.setName("val-repo");
        repo.setSourceUrl("https://github.com/example/val");
        repo.setSourceType("GIT");
        repo.setCommitHash("abcdef");
        repo.setStatus("ANALYZED");
        repo = repoRepository.save(repo);

        mockMvc.perform(post("/api/v1/repositories/" + repo.getId() + "/runs")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskCount\":2,\"budgetCapUsd\":-10.0,\"mutationThreshold\":150.0}"))
                .andExpect(status().isBadRequest());

        // Resume COMPLETED run -> 409 Conflict (DEF-008)
        PipelineRun completed = new PipelineRun();
        completed.setRepositoryId(repo.getId());
        completed.setInitiatedBy("admin");
        completed.setStatus("COMPLETED");
        completed.setCurrentStep("COMPLETED");
        completed.setLlmProvider("mock");
        completed.setLlmModel("mock");
        completed.setSandboxMode("process");
        completed.setSandboxImageDigest("host");
        completed.setBudgetCapUsd(new BigDecimal("5.00"));
        completed.setRequestedTasks(1);
        completed = runRepository.save(completed);

        mockMvc.perform(post("/api/v1/runs/" + completed.getId() + "/resume")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict());
    }

    @Test
    void securityHardening_disabledJwtRevoked_authorBlockedOnAdminOps_headersAndRateLimitEnforced() throws Exception {
        // 1. Disabled user active JWT immediately rejected (DF-SEC-004)
        AppUser user = new AppUser();
        user.setUsername("revokable-user");
        user.setPasswordHash(passwordEncoder.encode("RevokePass1!"));
        user.setRole("AUTHOR");
        user.setEnabled(true);
        user = appUserRepository.save(user);
        try {
            String activeToken = loginAs("revokable-user", "RevokePass1!");
            mockMvc.perform(get("/api/v1/repositories")
                            .header("Authorization", "Bearer " + activeToken))
                    .andExpect(status().isOk());

            user.setEnabled(false);
            appUserRepository.save(user);

            mockMvc.perform(get("/api/v1/repositories")
                            .header("Authorization", "Bearer " + activeToken))
                    .andExpect(status().isUnauthorized());
        } finally {
            appUserRepository.deleteById(user.getId());
        }

        // 2. AUTHOR forbidden on ADMIN-only approve & benchmarks endpoints (DF-SEC-003)
        String authorToken = loginAs("author", "author123!");
        mockMvc.perform(post("/api/v1/tasks/00000000-0000-0000-0000-000000000001/approve")
                        .header("Authorization", "Bearer " + authorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":true}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/benchmarks")
                        .header("Authorization", "Bearer " + authorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"unauth\",\"repositoryIds\":[\"00000000-0000-0000-0000-000000000001\"]}"))
                .andExpect(status().isForbidden());

        // 3. HTTP security headers present (DF-SEC-008)
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().exists("Content-Security-Policy"))
                .andExpect(header().exists("Referrer-Policy"));

        // 4. Repeated failed logins trigger HTTP 429 rate limiting (DF-SEC-007)
        for (int i = 0; i < 10; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"brute-force-probe\",\"password\":\"wrong\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"brute-force-probe\",\"password\":\"wrong\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void multiTenancy_twoAuthorsAndAdmin_idSubstitutionBlockedWith403() throws Exception {
        AppUser author2 = new AppUser();
        author2.setUsername("author2-sec");
        author2.setPasswordHash(passwordEncoder.encode("AuthorTwo1!"));
        author2.setRole("AUTHOR");
        author2.setEnabled(true);
        author2 = appUserRepository.save(author2);

        RepositoryEntity repoA = new RepositoryEntity();
        repoA.setName("author1-owned-repo");
        repoA.setSourceUrl("https://github.com/example/a1");
        repoA.setSourceType("GIT");
        repoA.setCommitHash("1111111");
        repoA.setStatus("ANALYZED");
        repoA.setOwnerUsername("author");
        repoA = repoRepository.save(repoA);

        RepositoryEntity repoB = new RepositoryEntity();
        repoB.setName("author2-owned-repo");
        repoB.setSourceUrl("https://github.com/example/a2");
        repoB.setSourceType("GIT");
        repoB.setCommitHash("2222222");
        repoB.setStatus("ANALYZED");
        repoB.setOwnerUsername("author2-sec");
        repoB = repoRepository.save(repoB);

        PipelineRun runA = new PipelineRun();
        runA.setRepositoryId(repoA.getId());
        runA.setInitiatedBy("author");
        runA.setStatus("FAILED");
        runA.setCurrentStep("FAILED");
        runA.setLlmProvider("mock");
        runA.setLlmModel("mock");
        runA.setSandboxMode("process");
        runA.setSandboxImageDigest("host");
        runA.setBudgetCapUsd(new BigDecimal("5.00"));
        runA.setRequestedTasks(1);
        runA = runRepository.save(runA);

        ChallengeTask taskA = new ChallengeTask();
        taskA.setRunId(runA.getId());
        taskA.setExternalTaskId("OWN-1");
        taskA.setTaskType("FEATURE");
        taskA.setTitle("Owned Task A");
        taskA.setDescription("Desc");
        taskA.setRequirementsJson("[\"R1\"]");
        taskA.setAcceptanceCriteriaJson("[\"AC1\"]");
        taskA.setAffectedFilesJson("[\"A.java\"]");
        taskA.setDifficultyLabel("EASY");
        taskA.setState("GENERATED");
        taskA = taskRepository.save(taskA);

        try {
            String tokAuthor1 = loginAs("author", "author123!");
            String tokAuthor2 = loginAs("author2-sec", "AuthorTwo1!");
            String tokAdmin = loginAs("admin", "admin123!");

            // Author2 listing omits Author1's repo/run/task
            mockMvc.perform(get("/api/v1/repositories").header("Authorization", "Bearer " + tokAuthor2))
                    .andExpect(status().isOk())
                    .andExpect(content().string(org.hamcrest.Matchers.containsString("author2-owned-repo")))
                    .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("author1-owned-repo"))));
            mockMvc.perform(get("/api/v1/runs").header("Authorization", "Bearer " + tokAuthor2))
                    .andExpect(status().isOk())
                    .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(runA.getId().toString()))));
            mockMvc.perform(get("/api/v1/tasks").header("Authorization", "Bearer " + tokAuthor2))
                    .andExpect(status().isOk())
                    .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(taskA.getId().toString()))));

            // Author2 BOLA / ID-substitution attempts -> 403 Forbidden
            mockMvc.perform(get("/api/v1/repositories/" + repoA.getId()).header("Authorization", "Bearer " + tokAuthor2))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/repositories/" + repoA.getId() + "/analyze").header("Authorization", "Bearer " + tokAuthor2))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/repositories/" + repoA.getId() + "/runs")
                            .header("Authorization", "Bearer " + tokAuthor2)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"taskCount\":1}"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/runs/" + runA.getId()).header("Authorization", "Bearer " + tokAuthor2))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/runs/" + runA.getId() + "/resume").header("Authorization", "Bearer " + tokAuthor2))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/tasks/" + taskA.getId()).header("Authorization", "Bearer " + tokAuthor2))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/tasks/" + taskA.getId() + "/publish").header("Authorization", "Bearer " + tokAuthor2))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/tasks/" + taskA.getId() + "/reproduce").header("Authorization", "Bearer " + tokAuthor2))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/tasks/" + taskA.getId() + "/export/full").header("Authorization", "Bearer " + tokAuthor2))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/tasks/" + taskA.getId() + "/export/public").header("Authorization", "Bearer " + tokAuthor2))
                    .andExpect(status().isForbidden());

            // Owner (author1) & Admin can read repoA/runA/taskA
            mockMvc.perform(get("/api/v1/repositories/" + repoA.getId()).header("Authorization", "Bearer " + tokAuthor1))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.localClonePath").doesNotExist());
            mockMvc.perform(get("/api/v1/tasks/" + taskA.getId()).header("Authorization", "Bearer " + tokAuthor1))
                    .andExpect(status().isOk());
            mockMvc.perform(get("/api/v1/repositories/" + repoA.getId()).header("Authorization", "Bearer " + tokAdmin))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.localClonePath").doesNotExist());
            mockMvc.perform(get("/api/v1/tasks/" + taskA.getId()).header("Authorization", "Bearer " + tokAdmin))
                    .andExpect(status().isOk());
        } finally {
            taskRepository.deleteById(taskA.getId());
            runRepository.deleteById(runA.getId());
            repoRepository.deleteById(repoA.getId());
            repoRepository.deleteById(repoB.getId());
            appUserRepository.deleteById(author2.getId());
        }
    }

    @Test
    void dtoExposure_noLocalClonePathHiddenTestsOrStackPathsLeaked() throws Exception {
        RepositoryEntity repo = new RepositoryEntity();
        repo.setName("dto-repo");
        repo.setSourceUrl("https://github.com/example/dto");
        repo.setSourceType("GIT");
        repo.setCommitHash("abc1234");
        repo.setLocalClonePath("/data/workspaces/secret-internal-path");
        repo.setStatus("ANALYZED");
        repo.setOwnerUsername("author");
        repo = repoRepository.save(repo);

        PipelineRun run = new PipelineRun();
        run.setRepositoryId(repo.getId());
        run.setInitiatedBy("author");
        run.setStatus("COMPLETED");
        run.setCurrentStep("COMPLETED");
        run.setLlmProvider("mock");
        run.setLlmModel("mock");
        run.setSandboxMode("process");
        run.setSandboxImageDigest("host");
        run.setBudgetCapUsd(new BigDecimal("5.00"));
        run.setRequestedTasks(1);
        run.setLogsText("Done in /data/workspaces/repos/secret");
        run = runRepository.save(run);

        ChallengeTask task = new ChallengeTask();
        task.setRunId(run.getId());
        task.setExternalTaskId("DTO-1");
        task.setTaskType("FEATURE");
        task.setTitle("DTO Task");
        task.setDescription("Desc");
        task.setRequirementsJson("[\"R1\"]");
        task.setAcceptanceCriteriaJson("[\"AC1\"]");
        task.setAffectedFilesJson("[\"A.java\"]");
        task.setDifficultyLabel("EASY");
        task.setState("PUBLISHED");
        task = taskRepository.save(task);

        SolutionEntity sol = new SolutionEntity();
        sol.setTaskId(task.getId());
        sol.setPatchDiff("SECRET-REFERENCE-PATCH-DIFF");
        sol.setPassed(true);
        sol = solutionRepository.save(sol);

        TestSuiteEntity ts = new TestSuiteEntity();
        ts.setTaskId(task.getId());
        ts.setPublicTestsJson("[{\"path\":\"PubTest.java\"}]");
        ts.setHiddenTestsJson("[{\"path\":\"HiddenSecretTest.java\",\"content\":\"SECRET_ASSERT\"}]");
        ts.setCriteriaMappingJson("{}");
        ts.setRunCommand("mvn -o test");
        ts.setDeterminismRuns(3);
        ts.setDeterministic(true);
        ts = testSuiteRepository.save(ts);

        ChallengePackageEntity pkg = new ChallengePackageEntity();
        pkg.setTaskId(task.getId());
        pkg.setPackageDir("/data/artifacts/packages/" + task.getId());
        pkg.setFullZipPath("/data/artifacts/packages/" + task.getId() + "/challenge-full.zip");
        pkg.setPublicZipPath("/data/artifacts/packages/" + task.getId() + "/challenge-public.zip");
        pkg.setManifestSha256("deadbeef");
        pkg = packageRepository.save(pkg);

        try {
            String authorTok = loginAs("author", "author123!");
            String adminTok = loginAs("admin", "admin123!");

            // Repository responses omit localClonePath
            mockMvc.perform(get("/api/v1/repositories/" + repo.getId()).header("Authorization", "Bearer " + authorTok))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.localClonePath").doesNotExist())
                    .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("secret-internal-path"))));

            // Run logs sanitize internal paths
            mockMvc.perform(get("/api/v1/runs/" + run.getId()).header("Authorization", "Bearer " + authorTok))
                    .andExpect(status().isOk())
                    .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("/data/workspaces/"))));

            // Default Task detail (even for ADMIN unless ?includeReview=true) & packageInfo never leak patchDiff, hiddenTestsJson, or packageDir
            mockMvc.perform(get("/api/v1/tasks/" + task.getId()).header("Authorization", "Bearer " + authorTok))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.solution.patchDiff").doesNotExist())
                    .andExpect(jsonPath("$.solution.hasReferencePatch").value(true))
                    .andExpect(jsonPath("$.testSuite.hiddenTestsJson").doesNotExist())
                    .andExpect(jsonPath("$.testSuite.hiddenTestCount").value(1))
                    .andExpect(jsonPath("$.packageInfo.packageDir").doesNotExist())
                    .andExpect(jsonPath("$.packageInfo.fullZipPath").doesNotExist())
                    .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("SECRET-REFERENCE-PATCH-DIFF"))))
                    .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("HiddenSecretTest"))));

            // Non-admin blocked from ?includeReview=true and /export/full -> 403
            mockMvc.perform(get("/api/v1/tasks/" + task.getId() + "?includeReview=true").header("Authorization", "Bearer " + authorTok))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/tasks/" + task.getId() + "/export/full").header("Authorization", "Bearer " + authorTok))
                    .andExpect(status().isForbidden());

            // Admin review mode receives sealed artifacts cleanly
            mockMvc.perform(get("/api/v1/tasks/" + task.getId() + "?includeReview=true").header("Authorization", "Bearer " + adminTok))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.solution.patchDiff").value("SECRET-REFERENCE-PATCH-DIFF"))
                    .andExpect(jsonPath("$.testSuite.hiddenTestsJson").value(org.hamcrest.Matchers.containsString("HiddenSecretTest")));
        } finally {
            packageRepository.deleteById(pkg.getId());
            testSuiteRepository.deleteById(ts.getId());
            solutionRepository.deleteById(sol.getId());
            taskRepository.deleteById(task.getId());
            runRepository.deleteById(run.getId());
            repoRepository.deleteById(repo.getId());
        }
    }

    @Test
    void cookieSessionCsrfAndLogoutRevocation_enforcedEndToEnd() throws Exception {
        // 1. SPA login sets HttpOnly cookie and omits raw token from JSON body
        var loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-DevForge-Client", "spa")
                        .header("X-Forwarded-Proto", "https")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"admin123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andReturn();

        jakarta.servlet.http.Cookie sessionCookie = loginRes.getResponse().getCookie("DEVFORGE_SESSION");
        org.assertj.core.api.Assertions.assertThat(sessionCookie).isNotNull();
        org.assertj.core.api.Assertions.assertThat(sessionCookie.isHttpOnly()).isTrue();
        org.assertj.core.api.Assertions.assertThat(sessionCookie.getSecure()).isTrue();

        // 2. Fetch CSRF cookie & validate cookie-based session endpoint
        var sessionRes = mockMvc.perform(get("/api/v1/auth/session").cookie(sessionCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"))
                .andReturn();
        jakarta.servlet.http.Cookie xsrfCookie = sessionRes.getResponse().getCookie("XSRF-TOKEN");
        org.assertj.core.api.Assertions.assertThat(xsrfCookie).isNotNull();

        // 3. Cookie mutation WITHOUT X-XSRF-TOKEN is rejected with 403
        mockMvc.perform(post("/api/v1/auth/logout").cookie(sessionCookie))
                .andExpect(status().isForbidden());

        // 4. Cookie logout WITH X-XSRF-TOKEN succeeds and revokes token jti
        mockMvc.perform(post("/api/v1/auth/logout")
                        .cookie(sessionCookie, xsrfCookie)
                        .header("X-XSRF-TOKEN", xsrfCookie.getValue()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("logged_out"));

        // 5. Reusing revoked session cookie OR Bearer JWT fails immediately with 401
        mockMvc.perform(get("/api/v1/auth/session").cookie(sessionCookie))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/repositories")
                        .header("Authorization", "Bearer " + sessionCookie.getValue()))
                .andExpect(status().isUnauthorized());
    }
}
