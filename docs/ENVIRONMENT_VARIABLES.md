# DevForge — Environment Variables Reference

Never commit `.env` or real secrets. Copy `.env.example` to `.env` for local or Docker Compose deployments. Backend secrets must **never** be prefixed with `VITE_`.

| Variable | Required | Default (`default` / `local`) | Consuming Config / Service | Description |
| --- | --- | --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | No (Yes: `prod` in Prod) | empty (`default` = PostgreSQL) | Spring Boot | Active profile: `local` (H2), `prod` (strict Postgres, no secret defaults), `test` |
| `SERVER_PORT` | No | `8080` | `application.yml` (`server.port`) | HTTP port for orchestrator API |
| `DEVFORGE_DB_URL` | Yes (Prod/Postgres) | `jdbc:postgresql://localhost:5432/devforge` | `spring.datasource.url` | PostgreSQL JDBC URL (overridden by `application-local.yml` to file H2) |
| `DEVFORGE_DB_USER` | Yes (Prod/Postgres) | `devforge` | `spring.datasource.username` | Database username |
| `DEVFORGE_DB_PASSWORD` | Yes (Prod/Postgres) | `devforge` | `spring.datasource.password` | Database password |
| `DEVFORGE_DB_NAME` | Compose only | `devforge` | `docker-compose.yml` | Postgres container initial DB name (`POSTGRES_DB`) |
| `DEVFORGE_DB_POOL_MAX` | No | `10` | `spring.datasource.hikari.maximum-pool-size` | HikariCP max pool size |
| `DEVFORGE_DB_POOL_MIN_IDLE` | No | `2` | `spring.datasource.hikari.minimum-idle` | HikariCP min idle connections |
| `DEVFORGE_DB_CONN_TIMEOUT_MS` | No | `30000` | `spring.datasource.hikari.connection-timeout` | HikariCP connection wait timeout (ms) |
| `DEVFORGE_DB_IDLE_TIMEOUT_MS` | No | `600000` | `spring.datasource.hikari.idle-timeout` | HikariCP idle connection timeout (ms) |
| `DEVFORGE_DB_MAX_LIFETIME_MS` | No | `1800000` | `spring.datasource.hikari.max-lifetime` | HikariCP connection max lifetime (ms) |
| `DEVFORGE_JWT_SECRET` | **Yes (Prod)** | Dev fallback (`local`/default only) | `JwtService` (`devforge.security.jwt-secret`) | >=32-byte HMAC-SHA256 JWT signing key |
| `DEVFORGE_JWT_TTL_SECONDS` | No | `28800` | `JwtService` (`devforge.security.jwt-expiration-seconds`) | JWT token TTL in seconds (8 hours) |
| `DEVFORGE_ADMIN_USER` | No | `admin` | `UserInitializer` | Seeded `ADMIN` username |
| `DEVFORGE_ADMIN_PASSWORD` | **Yes (Prod)** | `admin123!` (`local`/default only) | `UserInitializer` | Seeded `ADMIN` password (BCrypt-hashed at startup) |
| `DEVFORGE_AUTHOR_USER` | No | `author` | `UserInitializer` | Seeded `AUTHOR` username |
| `DEVFORGE_AUTHOR_PASSWORD` | **Yes (Prod)** | `author123!` (`local`/default only) | `UserInitializer` | Seeded `AUTHOR` password (BCrypt-hashed at startup) |
| `DEVFORGE_CORS_ALLOWED_ORIGINS` | No | `http://localhost:*,http://127.0.0.1:*` | `SecurityConfig` (`devforge.security.cors-allowed-origins`) | Comma-separated allowed CORS origin patterns |
| `AI_PROVIDER` | No | `xai` | `SpringAiLlmGateway` (`devforge.ai.provider`) | Active LLM provider: `xai` (default), `gemini`, `mock` (`DEVFORGE_LLM_PROVIDER` also supported) |
| `DEVFORGE_ALLOWED_PROVIDERS` | No | `xai,gemini,mock` | `SpringAiLlmGateway` (`devforge.ai.allowed-providers`) | Approved provider allowlist (`AI-009`) |
| `XAI_BASE_URL` | Yes (`xai`) | `https://api.x.ai/v1` | `SpringAiLlmGateway` (`devforge.ai.xai-base-url`) | xAI OpenAI-compatible Chat Completions base URL |
| `XAI_API_KEY` | **Yes (`xai`)** | empty | `SpringAiLlmGateway` (`devforge.ai.xai-api-key`) | xAI Bearer API key (`Authorization: Bearer <XAI_API_KEY>`) |
| `XAI_MODEL` | **Yes (`xai`)** | empty | `SpringAiLlmGateway` (`devforge.ai.xai-model`) | Model ID verified for your xAI API account (`DEVFORGE_LLM_MODEL` fallback for Gemini) |
| `DEVFORGE_LLM_TIMEOUT_SECONDS` | No | `60` | `SpringAiLlmGateway` (`devforge.ai.timeout-seconds`) | REST client read timeout for xAI/Gemini calls (seconds) |
| `GEMINI_API_KEY` | When `provider=gemini` | empty | `SpringAiLlmGateway` (`devforge.ai.gemini-api-key`) | Google Gemini API key (sent via `x-goog-api-key` header) |
| `DEVFORGE_GEMINI_BASE_URL` | No | `https://generativelanguage.googleapis.com` | `SpringAiLlmGateway` | Gemini REST API base URL |
| `GITHUB_TOKEN` | Private GitHub repos | empty | `RepoIngestionService` (`devforge.git.github-token`) | GitHub fine-grained PAT (`Contents: Read-only`) |
| `DEVFORGE_GIT_CREDENTIAL_HOSTS` | No | `github.com,api.github.com` | `RepoIngestionService` | Hosts allowed to receive `GITHUB_TOKEN` during JGit clone |
| `DEVFORGE_GIT_CLONE_TIMEOUT_SECONDS` | No | `60` | `RepoIngestionService` | JGit remote clone timeout (seconds) |
| `DEVFORGE_ALLOW_LOCAL_FIXTURES` | No | `true` (`false` in `prod`) | `GitUrlValidator` | Allow local directory ingestion within `fixtures-root` |
| `DEVFORGE_FIXTURES_ROOT` | No | `../fixtures` | `GitUrlValidator` | Root folder constraint for local repository fixtures |
| `DEVFORGE_PYTHON_WORKER_URL` | Python repos / remote sim | `http://localhost:8090` | `PythonWorkerAdapter` | FastAPI Python worker base URL |
| `DEVFORGE_PYTHON_WORKER_TIMEOUT_SECONDS` | No | `60` | `PythonWorkerAdapter` | HTTP read timeout for Python worker calls (seconds) |
| `DEVFORGE_SANDBOX_MODE` | No | `process` (`docker` in Compose/`prod`) | `SandboxService` | `docker` (containerized) or `process` (host fallback) |
| `DEVFORGE_JAVA_SANDBOX_IMAGE` | No | `devforge-sandbox-java21:1.0.0` | `DockerSandboxRunner` | Java 21 + Maven sandbox container image |
| `DEVFORGE_PYTHON_SANDBOX_IMAGE` | No | `devforge-sandbox-python312:1.0.0` | `DockerSandboxRunner` | Python 3.12 + pytest sandbox container image |
| `DEVFORGE_SANDBOX_TIMEOUT_SECONDS` | No | `600` | `DockerSandboxRunner` / `ProcessSandboxRunner` | Sandbox command wall-time limit (seconds) |
| `DEVFORGE_STORAGE_DIR` | No | `./data/artifacts` | `ChallengePackageService` | Root directory for generated challenge bundles & ZIPs |
| `DEVFORGE_WORKSPACES_DIR` | No | `./data/workspaces` | `RepoIngestionService`, `SolutionAgentService`, `ValidationService` | Ephemeral repository clone/solve/validate directory |
| `DEVFORGE_MAVEN_CACHE_DIR` | No | empty | `DockerSandboxRunner` | Host `.m2/repository` path mounted into Docker sandboxes |
| `DEVFORGE_MAVEN_BIN` | No | empty (auto-detects wrapper/PATH) | `SandboxService` | Explicit path to `mvn` or `mvn.cmd` |
| `DEVFORGE_BYTEBUDDY_AGENT` | No | empty (auto-detects `~/.m2`) | `SandboxService` | Explicit path to `byte-buddy-agent` JAR (needed on JDK 25) |
