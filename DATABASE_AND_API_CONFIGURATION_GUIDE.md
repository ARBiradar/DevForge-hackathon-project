# DevForge AI — Database and API Configuration Guide

This guide documents the exact file paths, configuration keys, environment variables, security boundaries, and verification procedures observed in the DevForge AI codebase.

---

## Section A: Database

### Database Types & Drivers
DevForge AI uses **PostgreSQL 16** (`org.postgresql.Driver`) for production and Docker Compose deployments, and **H2 2.3 in PostgreSQL compatibility mode** (`org.h2.Driver`, `MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE`) for local standalone development (`local` profile) and automated tests (`test` profile). Dependencies are declared in `orchestrator/pom.xml` (`postgresql`, `h2`, `flyway-core`, `flyway-database-postgresql`, `spring-boot-starter-data-jpa`).

### Installation, Host, Port & Database Creation (PostgreSQL)
1. **PostgreSQL 16+**: Run via Docker (`postgres:16.4-alpine` in `docker-compose.yml`) or local installation on host `localhost`, port `5432`.
2. **Create Database & User** (for non-Docker local PostgreSQL):
   ```sql
   CREATE USER devforge WITH PASSWORD '<strong_db_password>';
   CREATE DATABASE devforge OWNER devforge;
   ```
3. **Host & Port Defaults**:
   - Docker Compose (`docker-compose.yml`): hostname `postgres`, port `5432`, database `${DEVFORGE_DB_NAME:-devforge}`
   - Standalone default (`application.yml`): hostname `localhost`, port `5432`, database `devforge`

### Exact Configuration Files & Keys

| Setting | File Path | Configuration Key | Env Var | Format / Dummy Example | Purpose |
| --- | --- | --- | --- | --- | --- |
| JDBC URL | `orchestrator/src/main/resources/application.yml` | `spring.datasource.url` | `DEVFORGE_DB_URL` | `jdbc:postgresql://localhost:5432/devforge` | Primary PostgreSQL connection URL (with host, port, DB name) |
| DB Username | `orchestrator/src/main/resources/application.yml` | `spring.datasource.username` | `DEVFORGE_DB_USER` | `your_db_username` | Database authentication username |
| DB Password | `orchestrator/src/main/resources/application.yml` | `spring.datasource.password` | `DEVFORGE_DB_PASSWORD` | `your_db_password` | Database authentication password |
| JDBC Driver | `orchestrator/src/main/resources/application.yml` | `spring.datasource.driver-class-name` | N/A | `org.postgresql.Driver` | PostgreSQL JDBC driver (`org.h2.Driver` in `local`/`test`) |
| Pool Max Size | `orchestrator/src/main/resources/application.yml` | `spring.datasource.hikari.maximum-pool-size` | `DEVFORGE_DB_POOL_MAX` | `10` | Maximum active HikariCP connections |
| Pool Min Idle | `orchestrator/src/main/resources/application.yml` | `spring.datasource.hikari.minimum-idle` | `DEVFORGE_DB_POOL_MIN_IDLE` | `2` | Minimum idle HikariCP connections |
| Conn Timeout | `orchestrator/src/main/resources/application.yml` | `spring.datasource.hikari.connection-timeout` | `DEVFORGE_DB_CONN_TIMEOUT_MS` | `30000` | Max ms waiting for a pooled connection |
| Idle Timeout | `orchestrator/src/main/resources/application.yml` | `spring.datasource.hikari.idle-timeout` | `DEVFORGE_DB_IDLE_TIMEOUT_MS` | `600000` | Idle connection eviction timeout (ms) |
| Max Lifetime | `orchestrator/src/main/resources/application.yml` | `spring.datasource.hikari.max-lifetime` | `DEVFORGE_DB_MAX_LIFETIME_MS` | `1800000` | Maximum lifetime of a pooled connection (ms) |
| Local H2 URL | `orchestrator/src/main/resources/application-local.yml` | `spring.datasource.url` | N/A | `jdbc:h2:file:./data/devforgedb;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;AUTO_SERVER=TRUE` | File-backed H2 DB for local development |
| Prod DB Keys | `orchestrator/src/main/resources/application-prod.yml` | `spring.datasource.*` | `DEVFORGE_DB_URL`, `DEVFORGE_DB_USER`, `DEVFORGE_DB_PASSWORD` | No defaults | Forces explicit env vars in production |

### Migrations & Schema Verification
- **Migration Engine**: Flyway (`spring.flyway.enabled: true`, `spring.flyway.locations: classpath:db/migration`).
- **Schema File**: `orchestrator/src/main/resources/db/migration/V1__init_schema.sql` creates 12 tables (`app_users`, `repositories`, `benchmark_suites`, `pipeline_runs`, `challenge_tasks`, `solutions`, `test_suites`, `validation_reports`, `similarity_edges`, `llm_call_logs`, `challenge_packages`, `audit_events`) with `ON DELETE CASCADE` / `ON DELETE SET NULL` foreign keys.
- **ORM Check**: `spring.jpa.hibernate.ddl-auto: validate` verifies all 12 JPA entities in `com.devforge.domain` match the migrated schema at every startup.
- **Health Check**: `GET http://127.0.0.1:8080/actuator/health` verifies database connectivity (`management.health.db.enabled: true`; DB details appear when authenticated).

---

## Section B: API Integrations

### 1. Google Gemini REST API
- **Official Docs**: https://ai.google.dev/api/generate-content
- **Base URL & Endpoint**: `https://generativelanguage.googleapis.com` -> `POST /v1beta/models/{model}:generateContent`
- **Authentication**: API key obtained from Google AI Studio (`https://aistudio.google.com/apikey`), sent strictly in the `x-goog-api-key` HTTP header (never query strings).
- **Required Env Vars**: `DEVFORGE_LLM_PROVIDER=gemini`, `GEMINI_API_KEY=<your_key>`, `DEVFORGE_LLM_MODEL=gemini-2.5-flash` (optional: `DEVFORGE_GEMINI_BASE_URL`, `DEVFORGE_LLM_TIMEOUT_SECONDS`).
- **Java Class**: `com.devforge.ai.SpringAiLlmGateway` (`callGemini`).
- **Verification**: Switch `DEVFORGE_LLM_PROVIDER=gemini` with `GEMINI_API_KEY` set and trigger a run, or run `ConfigDbAndApiIntegrationTest#geminiApi_validHeaderAuthRateLimit429Auth401MalformedAndTimeout_behaveSafely`.

### 2. OpenAI / OpenAI-Compatible API (Spring AI)
- **Official Docs**: https://platform.openai.com/docs/api-reference/chat
- **Base URL**: Configurable via `OPENAI_BASE_URL` (default `https://api.openai.com`) -> Spring AI `spring-ai-openai-spring-boot-starter`.
- **Authentication**: Bearer API key from OpenAI Platform (`https://platform.openai.com/api-keys`).
- **Required Env Vars**: `DEVFORGE_LLM_PROVIDER=openai`, `OPENAI_API_KEY=<your_key>`, `DEVFORGE_LLM_MODEL=<model>`, `OPENAI_BASE_URL=https://api.openai.com`.
- **Java Class**: `com.devforge.ai.SpringAiLlmGateway` (`callOpenAi`), pre-guarded against blank/`disabled` keys.

### 3. GitHub / Remote Git Repository Ingestion
- **Official Docs**: https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/managing-your-personal-access-tokens
- **Protocol**: HTTPS Git clone via Eclipse JGit 7.1.0 (`Git.cloneRepository()`).
- **Authentication**: Public repositories require no token. Private GitHub repositories require a **Fine-Grained Personal Access Token** scoped ONLY to target repositories with **Repository permissions -> Contents: Read-only** (plus **Metadata: Read-only**, auto-included).
- **Required Env Vars**: `GITHUB_TOKEN=<your_pat>` (optional: `DEVFORGE_GIT_CREDENTIAL_HOSTS=github.com,api.github.com`, `DEVFORGE_GIT_CLONE_TIMEOUT_SECONDS=60`).
- **Java Classes**: `com.devforge.ingestion.GitUrlValidator` (SSRF + HTTPS enforcement; blocks embedded credentials in URLs) and `com.devforge.ingestion.RepoIngestionService` (attaches `UsernamePasswordCredentialsProvider("x-access-token", token)` only when target host is in `credentialHosts`).

### 4. Internal Python Worker (FastAPI)
- **Endpoints**: `GET /health`, `POST /worker/v1/detect`, `/worker/v1/analyze`, `/worker/v1/test`, `/worker/v1/similarity`, `/worker/v1/mutate`
- **Env Vars**: `DEVFORGE_PYTHON_WORKER_URL` (default `http://localhost:8090`, Docker: `http://python-worker:8090`), `DEVFORGE_PYTHON_WORKER_TIMEOUT_SECONDS` (default `60`).
- **Java Client**: `com.devforge.adapter.PythonWorkerAdapter`; **Server**: `python-worker/app/main.py`.

---

## Section C: Environment Configuration

See [`docs/ENVIRONMENT_VARIABLES.md`](docs/ENVIRONMENT_VARIABLES.md) and [`.env.example`](.env.example) for the full variable matrix, defaults, and placeholders. Key security rule: **never prefix backend database passwords, JWT secrets, Gemini/OpenAI API keys, or `GITHUB_TOKEN` with `VITE_`**.

---

## Section D: Frontend Configuration

- **API Base URL**: Configured in `frontend/src/api.ts` as relative path `const API_BASE = '/api/v1'`.
- **Development Proxy**: `frontend/vite.config.ts` proxies `/api` and `/actuator` to `http://localhost:8080`.
- **Production Proxy**: `frontend/nginx.conf` proxies `/api/` to `http://orchestrator:8080/api/` with `client_max_body_size 105M` (matching Spring Boot's `105MB` multipart ZIP upload cap).
- **CORS**: When the frontend is served from a separate origin instead of same-origin proxy, set `DEVFORGE_CORS_ALLOWED_ORIGINS` (mapped to `devforge.security.cors-allowed-origins` in `SecurityConfig.java`) to the exact frontend URL(s).
- **Authentication Flow**: `POST /api/v1/auth/login` returns `{ token, username, role }`. The React UI sends `Authorization: Bearer <token>` on all protected requests and clears session state automatically on `401`.

---

## Section E: Backend Configuration

- **Profiles**:
  - Default (`application.yml`): PostgreSQL + HikariCP + Docker/process configurable + OpenAI/Gemini/GitHub env bindings.
  - `local` (`application-local.yml`): File-backed H2 `./data/devforgedb`, `process` sandbox, `mock` LLM provider, local fixtures enabled.
  - `prod` (`application-prod.yml`): Requires `DEVFORGE_DB_URL`, `DEVFORGE_DB_USER`, `DEVFORGE_DB_PASSWORD`, `DEVFORGE_JWT_SECRET`, `DEVFORGE_ADMIN_PASSWORD`, `DEVFORGE_AUTHOR_PASSWORD` with **zero default values**; disables local fixtures; defaults sandbox to `docker`.
  - `test` (`orchestrator/src/test/resources/application-test.yml`): In-memory H2 in PostgreSQL mode.
- **Validation & Redaction**:
  - `JwtService` enforces a >=32-byte HMAC-SHA256 secret at startup.
  - `ConfigurationValidator` (`com.devforge.config`) rejects placeholder/default credentials in `prod` profile and logs warnings when `gemini`/`openai` provider is selected without a key.
  - `SecretRedactor` scrubs `Bearer` tokens, Gemini (`AIza...`), OpenAI (`sk-...`), GitHub (`ghp_...`, `github_pat_...`), and `password`/`secret`/`api_key`/`x-goog-api-key` key-value pairs before persistence or API error responses.

---

## Section F: Deployment

1. **Local Development (H2 + Vite + Orchestrator)**:
   ```powershell
   # Backend (orchestrator/)
   mvn -B -o spring-boot:run "-Dspring-boot.run.profiles=local"
   # Frontend (frontend/)
   npm run dev -- --host 127.0.0.1 --port 5173
   ```
2. **Docker Compose (PostgreSQL + Python Worker + Orchestrator + Nginx Frontend)**:
   ```bash
   cp .env.example .env
   # Populate strong DB password, JWT secret, admin/author passwords, and optional GEMINI_API_KEY / OPENAI_API_KEY / GITHUB_TOKEN
   docker compose build
   docker compose up -d
   ```
   Expose Nginx UI on `http://localhost:3000` and Orchestrator on `http://localhost:8080`.
3. **Production Verification**:
   - `GET /actuator/health` returns `{"status":"UP"}`.
   - `POST /api/v1/auth/login` returns a valid JWT for configured admin credentials.
   - `GET /api/v1/metrics` with `Authorization: Bearer <token>` returns `200 OK`.

---

## Section G: Troubleshooting

| Issue | Likely Cause | Resolution |
| --- | --- | --- |
| DB connection refused (`Connection to localhost:5432 refused`) | PostgreSQL not started or wrong `DEVFORGE_DB_URL` | Start Postgres container/service or run with `--spring.profiles.active=local` for H2 |
| Password authentication failed (`28P01`) | Mismatch between `POSTGRES_PASSWORD` and `DEVFORGE_DB_PASSWORD` | Align `.env` DB credentials (note Postgres volume retains initial password from first init) |
| Startup error `DEVFORGE_JWT_SECRET must not use a development...` | Running `prod` profile with placeholder/default secrets or <32-byte JWT secret | Generate strong random secrets (`>=32` bytes for JWT) in `.env` / secrets manager |
| Gemini API `401` / `403` / `GEMINI_API_KEY is not configured` | Missing or invalid `GEMINI_API_KEY` or `DEVFORGE_LLM_PROVIDER` mismatch | Export valid `GEMINI_API_KEY` from Google AI Studio or switch `DEVFORGE_LLM_PROVIDER=mock` |
| HTTP `401` on `/api/v1/*` | Missing, expired (`DEVFORGE_JWT_TTL_SECONDS`), or re-signed JWT | Re-authenticate via `POST /api/v1/auth/login` |
| HTTP `403` on `DELETE /api/v1/repositories/{id}` | Authenticated as `AUTHOR` instead of `ADMIN` | Sign in with `DEVFORGE_ADMIN_USER` (`ADMIN` role) |
| HTTP `404` on `/api/v1/.../{id}` | Non-existent entity UUID or export file removed on disk | Verify ID via `GET /api/v1/repositories` / `/runs` / `/tasks` |
| HTTP `500` unexpected error | Unhandled runtime error or DB outage | Check orchestrator logs; `GlobalExceptionHandler` masks stack traces |
| CORS blocked in browser | Frontend hosted on non-localhost origin not in `DEVFORGE_CORS_ALLOWED_ORIGINS` | Add exact origin URL to `DEVFORGE_CORS_ALLOWED_ORIGINS` |
| HTTP `429` or provider timeout | Upstream LLM rate limit or `DEVFORGE_LLM_TIMEOUT_SECONDS` exceeded | `SpringAiLlmGateway` retries 429/503/timeouts (`max-retries`); adjust `DEVFORGE_LLM_TIMEOUT_SECONDS` |
| Flyway migration failure | Existing incompatible schema or tampered checksum | Verify against clean DB matching `V1__init_schema.sql`; never edit committed `V1__init_schema.sql` |
