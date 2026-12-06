package com.devforge;

import com.devforge.adapter.PythonWorkerAdapter;
import com.devforge.ai.*;
import com.devforge.config.ConfigurationValidator;
import com.devforge.config.DatabaseConfigEnvironmentPostProcessor;
import com.devforge.config.DevForgeProperties;
import com.devforge.domain.PipelineRun;
import com.devforge.domain.RepositoryEntity;
import com.devforge.ingestion.RepoIngestionService;
import com.devforge.repository.*;
import com.devforge.security.AuditService;
import com.devforge.security.SecretRedactor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Verifies database connectivity, Flyway migrations, transaction rollback, connection pool limits,
 * external LLM/Python/GitHub integrations, secret redaction, and production config guardrails.
 */
@SpringBootTest
@ActiveProfiles("test")
class ConfigDbAndApiIntegrationTest {
    @Autowired private DataSource dataSource;
    @Autowired private RepositoryEntityRepository repoRepository;
    @Autowired private PipelineRunRepository runRepository;
    @Autowired private PlatformTransactionManager transactionManager;

    @Test
    void database_validPoolCrudRelationshipsAndTransactionRollback() throws Exception {
        assertThat(dataSource).isInstanceOf(HikariDataSource.class);
        HikariDataSource hikari = (HikariDataSource) dataSource;
        try (Connection conn = hikari.getConnection()) {
            assertThat(conn.isValid(2)).isTrue();
        }

        // Verify CRUD + Transaction rollback preserves atomicity
        UUID repoId = UUID.randomUUID();
        RepositoryEntity repo = new RepositoryEntity();
        repo.setId(repoId);
        repo.setName("cfg-audit-repo");
        repo.setSourceUrl("https://github.com/example/cfg-audit");
        repo.setSourceType("GIT");
        repo.setCommitHash("abcdef123456");
        repo.setStatus("INGESTED");
        repoRepository.saveAndFlush(repo);

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            PipelineRun run = new PipelineRun();
            run.setRepositoryId(repoId);
            run.setInitiatedBy("admin");
            run.setStatus("RUNNING");
            run.setCurrentStep("GENERATE");
            run.setLlmProvider("mock");
            run.setLlmModel("gemini-2.5-flash");
            run.setSandboxMode("LOCAL_PROCESS_UNCONTAINED");
            run.setSandboxImageDigest("host");
            run.setBudgetCapUsd(new BigDecimal("2.00"));
            run.setRequestedTasks(1);
            runRepository.saveAndFlush(run);
            throw new IllegalStateException("Simulated mid-transaction failure");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(runRepository.findByRepositoryIdOrderByStartedAtDesc(repoId)).isEmpty();
        repoRepository.deleteById(repoId);
    }

    @Test
    void database_invalidUrlCredentialsUnavailableAndPoolExhaustion_failCleanly(@TempDir Path tempDir) {
        // 1. Invalid JDBC URL
        HikariConfig badUrl = new HikariConfig();
        badUrl.setJdbcUrl("jdbc:invalid://127.0.0.1:1/nope");
        badUrl.setConnectionTimeout(500);
        assertThatThrownBy(() -> {
            try (HikariDataSource ds = new HikariDataSource(badUrl)) {
                ds.getConnection();
            }
        }).isInstanceOf(Exception.class);

        // 2. Database unavailable / unreachable TCP port
        HikariConfig unreachable = new HikariConfig();
        unreachable.setJdbcUrl("jdbc:postgresql://127.0.0.1:1/devforge?connectTimeout=1");
        unreachable.setUsername("devforge");
        unreachable.setPassword("wrong");
        unreachable.setConnectionTimeout(1000);
        unreachable.setInitializationFailTimeout(1);
        assertThatThrownBy(() -> {
            try (HikariDataSource ds = new HikariDataSource(unreachable)) {
                ds.getConnection();
            }
        }).isInstanceOf(Exception.class);

        // 3. Invalid username/password on real H2 file DB + Flyway migration check + pool exhaustion
        String url = "jdbc:h2:file:" + tempDir.resolve("testdb").toString().replace("\\", "/")
                + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE";
        HikariConfig validCfg = new HikariConfig();
        validCfg.setJdbcUrl(url);
        validCfg.setUsername("sa");
        validCfg.setPassword("correct-secret");
        validCfg.setMaximumPoolSize(2);
        validCfg.setConnectionTimeout(2000);

        try (HikariDataSource ds = new HikariDataSource(validCfg)) {
            Flyway fw = Flyway.configure().dataSource(ds).locations("classpath:db/migration").load();
            fw.migrate();

            HikariConfig badAuth = new HikariConfig();
            badAuth.setJdbcUrl(url);
            badAuth.setUsername("wrong-user");
            badAuth.setPassword("wrong-pass");
            badAuth.setConnectionTimeout(500);
            badAuth.setInitializationFailTimeout(1);
            assertThatThrownBy(() -> {
                try (HikariDataSource badDs = new HikariDataSource(badAuth)) {
                    badDs.getConnection();
                }
            }).isInstanceOf(Exception.class);
        }

        // Pool exhaustion (max=1, held open -> second request times out)
        HikariConfig exhaustedCfg = new HikariConfig();
        exhaustedCfg.setJdbcUrl(url);
        exhaustedCfg.setUsername("sa");
        exhaustedCfg.setPassword("correct-secret");
        exhaustedCfg.setMaximumPoolSize(1);
        exhaustedCfg.setConnectionTimeout(400);
        try (HikariDataSource singleDs = new HikariDataSource(exhaustedCfg)) {
            assertThatThrownBy(() -> {
                try (Connection held = singleDs.getConnection()) {
                    assertThat(held.isValid(1)).isTrue();
                    singleDs.getConnection();
                }
            }).isInstanceOf(SQLException.class);
        }
    }

    @Test
    void geminiApi_validHeaderAuthRateLimit429Auth401MalformedAndTimeout_behaveSafely() throws Exception {
        AtomicInteger callCount = new AtomicInteger();
        AtomicReference<String> observedHeader = new AtomicReference<>();
        AtomicReference<String> observedQuery = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1beta/models/", ex -> {
            observedHeader.set(ex.getRequestHeaders().getFirst("x-goog-api-key"));
            observedQuery.set(ex.getRequestURI().getRawQuery());
            int n = callCount.incrementAndGet();
            String key = ex.getRequestHeaders().getFirst("x-goog-api-key");
            byte[] payload;
            int status;
            if ("bad-key".equals(key)) {
                status = 401;
                payload = "{\"error\":{\"message\":\"API key not valid\"}}".getBytes(StandardCharsets.UTF_8);
            } else if ("malformed-key".equals(key)) {
                status = 200;
                payload = "{\"candidates\":[]}".getBytes(StandardCharsets.UTF_8);
            } else if ("slow-key".equals(key)) {
                try {
                    Thread.sleep(6000);
                } catch (InterruptedException ignored) {
                }
                status = 200;
                payload = "{}".getBytes(StandardCharsets.UTF_8);
            } else if (n == 1) {
                status = 429;
                payload = "{\"error\":{\"message\":\"Rate limit exceeded\"}}".getBytes(StandardCharsets.UTF_8);
            } else {
                status = 200;
                payload = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"{\\\"ok\\\":true}\"}]}}]}".getBytes(StandardCharsets.UTF_8);
            }
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, payload.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(payload);
            }
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            PipelineRunRepository runRepo = mock(PipelineRunRepository.class);
            LlmCallLogRepository logRepo = mock(LlmCallLogRepository.class);
            UUID runId = UUID.randomUUID();
            PipelineRun run = new PipelineRun();
            run.setId(runId);
            run.setBudgetCapUsd(new BigDecimal("1.00"));
            run.setTotalCostUsd(BigDecimal.ZERO);
            when(runRepo.findById(runId)).thenReturn(Optional.of(run));
            when(runRepo.addSpendAtomically(any(), any())).thenReturn(1);

            // 1. Valid Gemini key + 429 -> 200 retry + x-goog-api-key header (never query param)
            DevForgeProperties props = baseAiProps("gemini", baseUrl, "AIzaValidDummyKey1234567890", 10);
            SpringAiLlmGateway gw = new SpringAiLlmGateway(
                    props, new PromptLoader(), new RunBudgetService(runRepo), logRepo,
                    new MockLlmEngine(new ObjectMapper()), mock(org.springframework.beans.factory.ObjectProvider.class), new ObjectMapper()
            );
            LlmResponse ok = gw.generate(new LlmRequest(runId, null, "QUALITY_RUBRIC", "quality-rubric-v1.md", "", "hi", 0.1, 100));
            assertThat(ok.content()).isEqualTo("{\"ok\":true}");
            assertThat(observedHeader.get()).isEqualTo("AIzaValidDummyKey1234567890");
            assertThat(observedQuery.get()).isNull();

            // 2. Missing Gemini API key -> fail-fast
            DevForgeProperties missingProps = baseAiProps("gemini", baseUrl, "", 10);
            SpringAiLlmGateway missingGw = new SpringAiLlmGateway(
                    missingProps, new PromptLoader(), new RunBudgetService(runRepo), logRepo,
                    new MockLlmEngine(new ObjectMapper()), mock(org.springframework.beans.factory.ObjectProvider.class), new ObjectMapper()
            );
            assertThatThrownBy(() -> missingGw.generate(new LlmRequest(runId, null, "QUALITY_RUBRIC", "quality-rubric-v1.md", "", "hi", 0.1, 100)))
                    .hasMessageContaining("GEMINI_API_KEY");

            // 3. Invalid Gemini key (401) -> non-retryable failure without key leakage
            DevForgeProperties badProps = baseAiProps("gemini", baseUrl, "bad-key", 10);
            SpringAiLlmGateway badGw = new SpringAiLlmGateway(
                    badProps, new PromptLoader(), new RunBudgetService(runRepo), logRepo,
                    new MockLlmEngine(new ObjectMapper()), mock(org.springframework.beans.factory.ObjectProvider.class), new ObjectMapper()
            );
            assertThatThrownBy(() -> badGw.generate(new LlmRequest(runId, null, "QUALITY_RUBRIC", "quality-rubric-v1.md", "", "hi", 0.1, 100)))
                    .isInstanceOf(IllegalStateException.class);

            // 4. Malformed Gemini response -> clean exception
            DevForgeProperties malProps = baseAiProps("gemini", baseUrl, "malformed-key", 10);
            SpringAiLlmGateway malGw = new SpringAiLlmGateway(
                    malProps, new PromptLoader(), new RunBudgetService(runRepo), logRepo,
                    new MockLlmEngine(new ObjectMapper()), mock(org.springframework.beans.factory.ObjectProvider.class), new ObjectMapper()
            );
            assertThatThrownBy(() -> malGw.generate(new LlmRequest(runId, null, "QUALITY_RUBRIC", "quality-rubric-v1.md", "", "hi", 0.1, 100)))
                    .hasMessageContaining("malformed or empty candidates");

            // 5. Gemini API read timeout exceeded -> fails cleanly
            DevForgeProperties timeoutProps = baseAiProps("gemini", baseUrl, "slow-key", 1);
            timeoutProps.getAi().setMaxRetries(1);
            SpringAiLlmGateway timeoutGw = new SpringAiLlmGateway(
                    timeoutProps, new PromptLoader(), new RunBudgetService(runRepo), logRepo,
                    new MockLlmEngine(new ObjectMapper()), new ObjectMapper()
            );
            assertThatThrownBy(() -> timeoutGw.generate(new LlmRequest(runId, null, "QUALITY_RUBRIC", "quality-rubric-v1.md", "", "hi", 0.1, 100)))
                    .isInstanceOf(IllegalStateException.class);

            // 6. OpenAI provider is removed/disallowed & default provider is xai
            DevForgeProperties defaults = new DevForgeProperties();
            assertThat(defaults.getAi().getProvider()).isEqualTo("xai");
            assertThat(defaults.getAi().getXaiBaseUrl()).isEqualTo("https://api.x.ai/v1");
            assertThat(defaults.getAi().getAllowedProviders()).containsExactly("xai", "gemini", "mock");

            DevForgeProperties oaiProps = baseAiProps("openai", baseUrl, "", 10);
            SpringAiLlmGateway oaiGw = new SpringAiLlmGateway(
                    oaiProps, new PromptLoader(), new RunBudgetService(runRepo), logRepo,
                    new MockLlmEngine(new ObjectMapper()), new ObjectMapper()
            );
            assertThatThrownBy(() -> oaiGw.generate(new LlmRequest(runId, null, "QUALITY_RUBRIC", "quality-rubric-v1.md", "", "hi", 0.1, 100)))
                    .hasMessageContaining("not in approved provider list");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void xaiProvider_bearerAuthModel429Retry401AndMissingConfigGuards_behaveSafely() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<String> observedAuth = new AtomicReference<>();
        AtomicReference<String> observedBody = new AtomicReference<>();
        AtomicReference<String> observedPath = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", ex -> {
            observedAuth.set(ex.getRequestHeaders().getFirst("Authorization"));
            observedPath.set(ex.getRequestURI().getPath());
            observedBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            int n = calls.incrementAndGet();
            String auth = ex.getRequestHeaders().getFirst("Authorization");
            byte[] payload;
            int status;
            if ("Bearer xai-invalid-secret-1234567890".equals(auth)) {
                status = 401;
                payload = "{\"error\":{\"message\":\"Invalid API key provided: xai-invalid-secret-1234567890\"}}".getBytes(StandardCharsets.UTF_8);
            } else if (n == 1) {
                status = 429;
                payload = "{\"error\":{\"message\":\"Rate limit exceeded\"}}".getBytes(StandardCharsets.UTF_8);
            } else {
                status = 200;
                payload = "{\"choices\":[{\"message\":{\"content\":\"{\\\"ok\\\":true}\"}}]}".getBytes(StandardCharsets.UTF_8);
            }
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, payload.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(payload);
            }
        });
        server.start();
        try {
            String xaiBase = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
            PipelineRunRepository runRepo = mock(PipelineRunRepository.class);
            LlmCallLogRepository logRepo = mock(LlmCallLogRepository.class);
            UUID runId = UUID.randomUUID();
            PipelineRun run = new PipelineRun();
            run.setId(runId);
            run.setBudgetCapUsd(new BigDecimal("1.00"));
            run.setTotalCostUsd(BigDecimal.ZERO);
            when(runRepo.findById(runId)).thenReturn(Optional.of(run));
            when(runRepo.addSpendAtomically(any(), any())).thenReturn(1);

            // 1. Valid xAI key + configurable XAI_MODEL + 429 -> 200 retry + Bearer auth
            DevForgeProperties props = new DevForgeProperties();
            props.getAi().setProvider("xai");
            props.getAi().setXaiBaseUrl(xaiBase);
            props.getAi().setXaiApiKey("xai-valid-dummy-secret-1234567890");
            props.getAi().setXaiModel("configured-xai-model");
            props.getAi().setMaxRetries(2);
            props.getAi().setTimeoutSeconds(10);

            SpringAiLlmGateway gw = new SpringAiLlmGateway(
                    props, new PromptLoader(), new RunBudgetService(runRepo), logRepo,
                    new MockLlmEngine(new ObjectMapper()), new ObjectMapper()
            );
            LlmResponse ok = gw.generate(new LlmRequest(runId, null, "QUALITY_RUBRIC", "quality-rubric-v1.md", "", "hi", 0.1, 100));
            assertThat(ok.content()).isEqualTo("{\"ok\":true}");
            assertThat(ok.provider()).isEqualTo("xai");
            assertThat(ok.model()).isEqualTo("configured-xai-model");
            assertThat(observedPath.get()).isEqualTo("/v1/chat/completions");
            assertThat(observedAuth.get()).isEqualTo("Bearer xai-valid-dummy-secret-1234567890");
            assertThat(observedBody.get()).contains("\"model\":\"configured-xai-model\"");

            // 2. Missing XAI_API_KEY -> fail-fast configuration error (no fallback)
            DevForgeProperties missingKeyProps = new DevForgeProperties();
            missingKeyProps.getAi().setProvider("xai");
            missingKeyProps.getAi().setXaiBaseUrl(xaiBase);
            missingKeyProps.getAi().setXaiModel("configured-xai-model");
            SpringAiLlmGateway missingKeyGw = new SpringAiLlmGateway(
                    missingKeyProps, new PromptLoader(), new RunBudgetService(runRepo), logRepo,
                    new MockLlmEngine(new ObjectMapper()), new ObjectMapper()
            );
            assertThatThrownBy(() -> missingKeyGw.generate(new LlmRequest(runId, null, "QUALITY_RUBRIC", "quality-rubric-v1.md", "", "hi", 0.1, 100)))
                    .hasMessageContaining("XAI_API_KEY");

            // 3. Missing XAI_MODEL -> fail-fast configuration error (no hardcoded model)
            DevForgeProperties missingModelProps = new DevForgeProperties();
            missingModelProps.getAi().setProvider("xai");
            missingModelProps.getAi().setXaiBaseUrl(xaiBase);
            missingModelProps.getAi().setXaiApiKey("xai-valid-dummy-secret-1234567890");
            SpringAiLlmGateway missingModelGw = new SpringAiLlmGateway(
                    missingModelProps, new PromptLoader(), new RunBudgetService(runRepo), logRepo,
                    new MockLlmEngine(new ObjectMapper()), new ObjectMapper()
            );
            assertThatThrownBy(() -> missingModelGw.generate(new LlmRequest(runId, null, "QUALITY_RUBRIC", "quality-rubric-v1.md", "", "hi", 0.1, 100)))
                    .hasMessageContaining("XAI_MODEL");

            // 4. Invalid xAI key -> 401 auth failure without leaking key
            DevForgeProperties badKeyProps = new DevForgeProperties();
            badKeyProps.getAi().setProvider("xai");
            badKeyProps.getAi().setXaiBaseUrl(xaiBase);
            badKeyProps.getAi().setXaiApiKey("xai-invalid-secret-1234567890");
            badKeyProps.getAi().setXaiModel("configured-xai-model");
            badKeyProps.getAi().setMaxRetries(2);
            SpringAiLlmGateway badKeyGw = new SpringAiLlmGateway(
                    badKeyProps, new PromptLoader(), new RunBudgetService(runRepo), logRepo,
                    new MockLlmEngine(new ObjectMapper()), new ObjectMapper()
            );
            assertThatThrownBy(() -> badKeyGw.generate(new LlmRequest(runId, null, "QUALITY_RUBRIC", "quality-rubric-v1.md", "", "hi", 0.1, 100)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("authentication failed (HTTP 401)")
                    .hasMessageNotContaining("xai-invalid-secret-1234567890");

            // 5. Reject api.openai.com in XAI_BASE_URL
            DevForgeProperties oaiBaseProps = new DevForgeProperties();
            oaiBaseProps.getAi().setProvider("xai");
            oaiBaseProps.getAi().setXaiBaseUrl("https://api.openai.com/v1");
            oaiBaseProps.getAi().setXaiApiKey("xai-valid-dummy-secret-1234567890");
            oaiBaseProps.getAi().setXaiModel("configured-xai-model");
            SpringAiLlmGateway oaiBaseGw = new SpringAiLlmGateway(
                    oaiBaseProps, new PromptLoader(), new RunBudgetService(runRepo), logRepo,
                    new MockLlmEngine(new ObjectMapper()), new ObjectMapper()
            );
            assertThatThrownBy(() -> oaiBaseGw.generate(new LlmRequest(runId, null, "QUALITY_RUBRIC", "quality-rubric-v1.md", "", "hi", 0.1, 100)))
                    .hasMessageContaining("OpenAI endpoints are disabled");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void databaseConfigValidator_rejectsMissingUrlBlankUserAndBlankFlywayUserWithoutLeakingPassword() {
        var missingUrl = new org.springframework.mock.env.MockEnvironment()
                .withProperty("spring.datasource.username", "devforge")
                .withProperty("spring.datasource.password", "super-secret-pw");
        assertThatThrownBy(() -> DatabaseConfigEnvironmentPostProcessor.validate(missingUrl))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DEVFORGE_DB_URL")
                .hasMessageNotContaining("super-secret-pw");

        var blankUser = new org.springframework.mock.env.MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://localhost:5432/devforge")
                .withProperty("spring.datasource.username", "")
                .withProperty("spring.datasource.password", "super-secret-pw");
        assertThatThrownBy(() -> DatabaseConfigEnvironmentPostProcessor.validate(blankUser))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DEVFORGE_DB_USER")
                .hasMessageNotContaining("super-secret-pw");

        var blankFlywayUser = new org.springframework.mock.env.MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://localhost:5432/devforge")
                .withProperty("spring.datasource.username", "devforge")
                .withProperty("spring.datasource.password", "super-secret-pw")
                .withProperty("spring.flyway.user", "");
        assertThatThrownBy(() -> DatabaseConfigEnvironmentPostProcessor.validate(blankFlywayUser))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DEVFORGE_FLYWAY_USER")
                .hasMessageNotContaining("super-secret-pw");

        var validEnv = new org.springframework.mock.env.MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://localhost:5432/devforge")
                .withProperty("spring.datasource.username", "devforge")
                .withProperty("spring.datasource.password", "super-secret-pw")
                .withProperty("spring.flyway.user", "devforge");
        assertThatCode(() -> DatabaseConfigEnvironmentPostProcessor.validate(validEnv)).doesNotThrowAnyException();
    }

    @Test
    void githubTokenScope_pythonWorkerTimeout_secretRedaction_andProdConfigValidation() {
        // 1. GitHub token strictly scoped to approved git credential hosts
        DevForgeProperties props = new DevForgeProperties();
        props.getGit().setGithubToken("github_pat_dummy_token_value_12345");
        RepoIngestionService ingestion = new RepoIngestionService(
                null, null, null, props, null, mock(AuditService.class), new ObjectMapper()
        );
        assertThat(ingestion.resolveCredentialsProvider("https://github.com/org/private-repo.git")).isNotNull();
        assertThat(ingestion.resolveCredentialsProvider("https://evil.example.org/org/repo.git")).isNull();

        // 2. Python worker health returns false cleanly when unavailable
        props.getPythonWorker().setBaseUrl("http://127.0.0.1:19999");
        props.getPythonWorker().setTimeoutSeconds(5);
        PythonWorkerAdapter worker = new PythonWorkerAdapter(props, new ObjectMapper());
        assertThat(worker.isWorkerHealthy()).isFalse();

        // 3. SecretRedactor strips Gemini, OpenAI, Groq, xAI, OpenRouter, GitHub PAT, and header values
        String leaked = "Authorization: Bearer abc.def.ghi x-goog-api-key=AIza12345678901234567890 "
                + "ghp_123456789012345678901234567890 sk-12345678901234567890 gsk_12345678901234567890 xai-12345678901234567890";
        String redacted = SecretRedactor.redact(leaked);
        assertThat(redacted).doesNotContain("AIza12345678901234567890");
        assertThat(redacted).doesNotContain("ghp_1234567890");
        assertThat(redacted).doesNotContain("sk-1234567890");
        assertThat(redacted).doesNotContain("gsk_1234567890");
        assertThat(redacted).doesNotContain("xai-1234567890");

        // 4. Production profile validator rejects placeholders & default admin passwords
        DevForgeProperties prodProps = new DevForgeProperties();
        prodProps.getSecurity().setJwtSecret("devforge-local-development-jwt-secret-key-change-in-prod-2026!");
        prodProps.getSecurity().setAdminPassword("admin123!");
        prodProps.getSecurity().setAuthorPassword("author123!");
        assertThatThrownBy(() -> ConfigurationValidator.validateProductionSecrets(prodProps))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void dotenvParsingAndDeliberatePasswordRotation_behaveSafely(@TempDir Path tempDir) throws Exception {
        Path envFile = tempDir.resolve(".env");
        java.nio.file.Files.writeString(envFile, """
                # comment
                DEVFORGE_DB_NAME=devforge
                export DEVFORGE_LLM_PROVIDER="gemini"
                EMPTY_KEY=
                QUOTED='hello_world'
                """);
        var parsed = com.devforge.config.DotenvEnvironmentPostProcessor.parseDotenv(envFile);
        assertThat(parsed).containsEntry("DEVFORGE_DB_NAME", "devforge");
        assertThat(parsed).containsEntry("DEVFORGE_LLM_PROVIDER", "gemini");
        assertThat(parsed).containsEntry("EMPTY_KEY", "");
        assertThat(parsed).containsEntry("QUOTED", "hello_world");

        // Verify UserInitializer does NOT overwrite existing password unless deliberately invoked
        AppUserRepository userRepo = mock(AppUserRepository.class);
        var encoder = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();
        com.devforge.domain.AppUser existingAdmin = new com.devforge.domain.AppUser();
        existingAdmin.setUsername("admin");
        existingAdmin.setRole("ADMIN");
        existingAdmin.setEnabled(true);
        existingAdmin.setPasswordHash(encoder.encode("old-pass-123"));
        when(userRepo.findByUsername("admin")).thenReturn(Optional.of(existingAdmin));
        when(userRepo.findByUsername("author")).thenReturn(Optional.empty());
        when(userRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        DevForgeProperties secProps = new DevForgeProperties();
        secProps.getSecurity().setAdminUsername("admin");
        secProps.getSecurity().setAdminPassword("new-rotated-pass-456");
        secProps.getSecurity().setAuthorUsername("author");
        secProps.getSecurity().setAuthorPassword("author-pass");
        secProps.getSecurity().setSyncSeedPasswords(false);

        AuditService audit = mock(AuditService.class);
        var init = new com.devforge.security.UserInitializer(userRepo, encoder, secProps, audit);
        init.seedUsers();
        assertThat(encoder.matches("old-pass-123", existingAdmin.getPasswordHash())).isTrue();

        int rotated = init.syncConfiguredUsers("cli:sync-users");
        assertThat(rotated).isGreaterThanOrEqualTo(1);
        assertThat(encoder.matches("new-rotated-pass-456", existingAdmin.getPasswordHash())).isTrue();
    }

    private static DevForgeProperties baseAiProps(String provider, String geminiUrl, String geminiKey, int timeoutSeconds) {
        DevForgeProperties p = new DevForgeProperties();
        p.getAi().setProvider(provider);
        p.getAi().setAllowedProviders(List.of("xai", "gemini", "mock"));
        p.getAi().setGeminiBaseUrl(geminiUrl);
        p.getAi().setGeminiApiKey(geminiKey);
        p.getAi().setModel("gemini-2.5-flash");
        p.getAi().setTimeoutSeconds(timeoutSeconds);
        p.getAi().setMaxRetries(2);
        return p;
    }
}
