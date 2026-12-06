# DevForge AI — Complete Environment Configuration Audit

**Audit Timestamp:** 2026-12-02  
**Workspace Root:** `D:\DevForge AI`  
**Security Rule Compliance:** Zero actual secret values printed or committed; `.env` check verified keys/existence/lengths without exposing credentials; non-destructive read-only host checks only; OCI deployment not started.

---

## Executive Summary

| Status | Count | Meaning in This Environment |
| --- | ---: | --- |
| **FAILED** | 3 | Unsupported native AI providers (`grok`, `openrouter`, `cloudflare`) + Docker Compose/container security & volume gaps + fallback/exposure risks without `.env` |
| **NOT CONFIGURED** | 5 | `D:\DevForge AI\.env` file does not exist on disk (only `.env.example`), leaving Postgres prod credentials, prod JWT/account secrets, Gemini/OpenAI keys, and `GITHUB_TOKEN` unset in host/process env |
| **BLOCKED** | 2 | PostgreSQL DB connection test (no credentials/database provisioned via `.env`), Python Worker (`127.0.0.1:8090` unreachable, no host Python runtime), and Docker Sandbox (`docker` CLI unavailable on host) |
| **PASSED** | 4 | Local H2/Flyway runtime wiring, local JWT/RBAC (`401`/`403`), host `ProcessSandboxRunner` + Java/Maven pipeline, CORS & Vite proxy, zero `VITE_*` frontend secrets |

> [!CAUTION]
> **Critical Pre-Flight Finding:** Empirical filesystem and environment inspection confirmed that **`D:\DevForge AI\.env` does not exist** (only `D:\DevForge AI\.env.example` exists), and none of `DEVFORGE_*`, `GEMINI_API_KEY`, `OPENAI_API_KEY`, `GROK_*`, `OPENROUTER_*`, `CLOUDFLARE_*`, or `GITHUB_TOKEN` are set in the active process environment. Additionally, Spring Boot standalone execution (`java -jar` / `mvn spring-boot:run`) does **not** auto-load `.env` files natively without `spring.config.import` or exporting variables into the shell (unlike `docker compose`).

---

## Detailed Audit Matrix (12 Validated Areas)

### 1. PostgreSQL Connectivity Configuration and Credentials
- **Config Wiring Status:** `PASSED` (`orchestrator/src/main/resources/application.yml`, `application-prod.yml`, `docker-compose.yml`, `orchestrator/pom.xml`, `orchestrator/src/main/resources/db/migration/V1__init_schema.sql`)
- **Live Env / Connection Status:** **`NOT CONFIGURED`** / **`BLOCKED`**
- **Evidence:**
  - `application.yml` configures `spring.datasource.url` (`${DEVFORGE_DB_URL:jdbc:postgresql://localhost:5432/devforge}`), `username` (`${DEVFORGE_DB_USER}`), `password` (`${DEVFORGE_DB_PASSWORD}`), `driver-class-name: org.postgresql.Driver`, and HikariCP pool bounds (`maximum-pool-size`, `minimum-idle`, `connection-timeout`).
  - `application-prod.yml` requires `DEVFORGE_DB_URL`, `DEVFORGE_DB_USER`, and `DEVFORGE_DB_PASSWORD` with **no default fallbacks**.
  - Host TCP port `5432` has an active `postgres` daemon listening (`PID 16144`, `0.0.0.0:5432` & `:::5432`), while `psql` CLI is absent from `PATH`. Because `.env` and `DEVFORGE_DB_*` env vars are unset, live PostgreSQL authentication/migration against `devforge` DB could not be executed cleanly without guessing credentials (`BLOCKED`).
  - Currently running backend daemon (`http://127.0.0.1:8080`) runs `--spring.profiles.active=local` (`application-local.yml`), using file-backed H2 (`./data/devforgedb` in `MODE=PostgreSQL`), **not** PostgreSQL.

### 2. JWT Secret, Token Expiry, and Authentication Settings
- **Local Dev Status:** **`PASSED`**
- **Production Status:** **`NOT CONFIGURED`**
- **Evidence:**
  - `JwtService.java` enforces `>= 32` UTF-8 bytes on `devforge.security.jwt-secret` (`DEVFORGE_JWT_SECRET`) and signs HS256 JWTs with `DEVFORGE_JWT_TTL_SECONDS` (default `28800` / 8 hours).
  - `SecurityConfig.java` enforces stateless Bearer authentication (`JwtAuthFilter`), permitting only `/api/v1/auth/login`, `/api/v1/openapi.yaml`, and `/actuator/health`, with JSON `401` entry point and JSON `403` `accessDeniedHandler`.
  - `ConfigurationValidator.java` rejects placeholder/template secrets when `prod` profile is active. Because `.env` / `DEVFORGE_JWT_SECRET` is unset, `prod` cannot boot with real keys yet (`NOT CONFIGURED`), while `local` dev fallback passes.

### 3. Admin and Author Account Initialization
- **Local Dev Status:** **`PASSED`**
- **Production Status:** **`NOT CONFIGURED`**
- **Evidence:**
  - `UserInitializer.java` seeds `ADMIN` (`DEVFORGE_ADMIN_USER`, `DEVFORGE_ADMIN_PASSWORD`) and `AUTHOR` (`DEVFORGE_AUTHOR_USER`, `DEVFORGE_AUTHOR_PASSWORD`) hashed via `BCryptPasswordEncoder` in `app_users`.
  - Live verification passed (`ADMIN` role login, `AUTHOR` role login, `403` on `AUTHOR` delete repository, `204` on `ADMIN` delete repository).
  - **Caveat:** `UserInitializer` runs `createIfMissing` only; rotating `DEVFORGE_ADMIN_PASSWORD` or `DEVFORGE_AUTHOR_PASSWORD` in `.env` after initial database seeding will not update existing `app_users` password hashes automatically. Default dev passwords must be replaced before any shared or `prod` deployment.

### 4. Gemini API Key and Actual Model Configuration
- **Protocol & Timeout Wiring:** **`PASSED`** (`SpringAiLlmGateway.java`, `application.yml`)
- **Live Key & API Status:** **`NOT CONFIGURED`** / **`BLOCKED`**
- **Evidence:**
  - `SpringAiLlmGateway.callGemini` sends `POST /v1beta/models/{model}:generateContent` to `devforge.ai.gemini-base-url` (`https://generativelanguage.googleapis.com`) using the `x-goog-api-key` HTTP header, 5s connect / `60s` read timeout (`DEVFORGE_LLM_TIMEOUT_SECONDS`), exponential backoff on `429`/`5xx`, and candidate JSON validation.
  - Default model in `application.yml`, `application-local.yml`, and `.env.example` is `gemini-2.5-flash` (`DEVFORGE_LLM_MODEL`), and `DEVFORGE_LLM_PROVIDER` defaults to `mock`.
  - `GEMINI_API_KEY` is unset on disk and in process environment (`NOT CONFIGURED`); live Gemini API inference is untested (`BLOCKED` pending key).
  - **Config Trap Noted:** Leaving `DEVFORGE_LLM_MODEL=gemini-2.5-flash` while switching `DEVFORGE_LLM_PROVIDER=openai` will cause model-not-found errors against OpenAI endpoints unless `DEVFORGE_LLM_MODEL` is overridden.

### 5. Grok API Compatibility and Authentication
- **Native Provider Status:** **`FAILED`** (**Unsupported Provider Identifier / Missing Adapter Config**)
- **OpenAI-Compatible Workaround Status:** **`NOT CONFIGURED`** / **Unverified**
- **Evidence:**
  - `DevForgeProperties.Ai.allowedProviders` (`application.yml`) only allows `mock`, `gemini`, `openai`.
  - `SpringAiLlmGateway.invokeProvider()` only implements `case "mock"`, `case "gemini"`, `case "openai"`. Setting `DEVFORGE_LLM_PROVIDER=grok` or `xai` immediately fails (`not in approved provider list (AI-009)`).
  - No `GROK_API_KEY` or `XAI_API_KEY` property exists in `application.yml`, `.env.example`, or `DevForgeProperties.java`.
  - If routing xAI Grok via OpenAI-compatibility (`DEVFORGE_LLM_PROVIDER=openai`, `OPENAI_BASE_URL=https://api.x.ai`, `OPENAI_API_KEY=<xai-key>`, `DEVFORGE_LLM_MODEL=grok-*`), actual request/response schema compatibility with Spring AI `1.0.0-M6` `OpenAiChatModel` is **unverified**.

### 6. GitHub Token Authentication and Repository Permissions
- **Code & Host Scoping Status:** **`PASSED`** (`RepoIngestionService.java`, `GitUrlValidator.java`)
- **Token Provisioning Status:** **`NOT CONFIGURED`**
- **Evidence:**
  - `RepoIngestionService.resolveCredentialsProvider` attaches JGit `UsernamePasswordCredentialsProvider("x-access-token", token)` using `GITHUB_TOKEN` (`devforge.git.github-token`) strictly when the repository host matches `devforge.git.credential-hosts` (`github.com`, `api.github.com`), with clone timeout `DEVFORGE_GIT_CLONE_TIMEOUT_SECONDS=60`.
  - `GitUrlValidator` rejects URL-embedded credentials and blocks private/loopback IPs (SSRF).
  - Minimum fine-grained PAT scope required: **Contents: Read-only** (+ auto-included **Metadata: Read-only**).
  - `GITHUB_TOKEN` is unset (`NOT CONFIGURED`); private GitHub repository cloning is untested.

### 7. OpenRouter and Cloudflare Configuration
- **OpenRouter Status:** **`FAILED`** (No native provider branch or `OPENROUTER_API_KEY` / attribution headers) — **`NOT CONFIGURED`** even as OpenAI-compat override (`OPENAI_BASE_URL=https://openrouter.ai/api`).
- **Cloudflare Status:** **`FAILED`** (Zero code, property, or `.env.example` support for Cloudflare Workers AI, Cloudflare AI Gateway, R2, or Tunnel credentials).
- **Evidence:**
  - Audited `SpringAiLlmGateway.java`, `DevForgeProperties.java`, `application.yml`, `docker-compose.yml`, and `.env.example`: neither OpenRouter nor Cloudflare has dedicated provider configuration, credential bindings, or verified client calls. Cloudflare Workers AI account-scoped paths (`/client/v4/accounts/<ACCOUNT_ID>/ai/v1`) also do not have dedicated path/auth configuration in `application.yml`.

### 8. Docker Networking and Localhost vs Service-Name Configuration
- **Status:** **`FAILED`** (Configuration Gaps Detected in `docker-compose.yml`)
- **Evidence:**
  - Internal Docker DNS service names are used correctly for Postgres (`postgres:5432`), Python Worker (`http://python-worker:8090`), and Frontend Nginx proxy (`http://orchestrator:8080/api/`).
  - **Defect / Gap 1 (`python-worker` root containment in Compose):** `python-worker` service in `docker-compose.yml` does **not** set `DEVFORGE_WORKSPACES_ROOT=/data/workspaces`. In `python-worker/app/main.py:26-30`, an empty `DEVFORGE_WORKSPACES_ROOT` disables path-containment validation (`p.is_relative_to(root)` is skipped).
  - **Defect / Gap 2 (`docker.sock` sibling container mount incompatibility):** `orchestrator` mounts a named volume (`devforge_workspaces:/data/workspaces`) while `DockerSandboxRunner.java:46` spawns sibling `docker run -v <workspaceDir>:/workspace:rw` via `/var/run/docker.sock`. Passing container path `/data/workspaces/...` inside a named Docker volume to the host Docker daemon will not share files with sibling sandbox containers unless configured with a host-aligned bind mount path.
  - **Gap 3 (Host runtime vs Compose):** On standalone Windows (`application.yml` / `application-local.yml`), `localhost` (`127.0.0.1`) is required instead of `postgres` / `python-worker` service names. Compose defaults `SPRING_PROFILES_ACTIVE` to empty (`default` profile), allowing template fallback secrets if `.env` is absent. Also `postgres` (`5432:5432`) and `python-worker` (`8090:8090`) bind to `0.0.0.0` rather than `127.0.0.1:`.

### 9. Python Worker Connectivity
- **Status:** **`BLOCKED`** (Host Worker Unavailable) / **`PASSED`** (Adapter Timeout & Fallback Behavior)
- **Evidence:**
  - TCP probe to `127.0.0.1:8090` returned `TcpTestSucceeded=False`; no Python binary is installed on host `PATH`.
  - `PythonWorkerAdapter` configures 5s connect timeout and `60s` read timeout (`DEVFORGE_PYTHON_WORKER_TIMEOUT_SECONDS`) + `SecretRedactor` error scrubbing and handles unavailable state cleanly (`isWorkerHealthy() == false` tested in `ConfigDbAndApiIntegrationTest`).
  - **Security Note:** `python-worker/app/main.py` has no shared API token middleware (`X-Worker-Token`), relying strictly on Docker private network isolation when deployed.

### 10. Sandbox & Maven Adapter Configuration
- **Local `process` Sandbox + Maven Adapter Status:** **`PASSED`**
- **`docker` Sandbox Mode Status:** **`BLOCKED`** on current Windows host (`docker` CLI absent)
- **Evidence:**
  - `SandboxService.java`, `ProcessSandboxRunner.java`, and `JavaMavenAdapter.java` resolved `mvn.cmd` (Maven wrapper `3.9.9`) + `byte-buddy-agent-1.15.11.jar` + host JDK 25 (`--release 21` target), stripped secret host env vars (`SAFE_ENV_KEYS`), enforced `PomPolicyScanner`, and passed all 3 Java/Maven reference repositories (`shop-service` 32 tests, `library-service` 30 tests, `task-tracker` 30 tests -> 10/10 published packages, 100% yield).
  - Host Maven requires `-Djacoco.skip=true` because JaCoCo `0.8.12` fails on Java 25 classfile major version `69` (Docker/CI uses JDK 21).

### 11. CORS Configuration
- **Status:** **`PASSED`**
- **Evidence:**
  - `SecurityConfig.corsConfigurationSource()` binds `devforge.security.cors-allowed-origins` (`DEVFORGE_CORS_ALLOWED_ORIGINS`), allowing `http://localhost:*,http://127.0.0.1:*` in `application.yml` and `http://localhost:3000` default in `application-prod.yml`, with `GET/POST/PUT/PATCH/DELETE/OPTIONS`, `Authorization`/`Content-Type` headers, and `allowCredentials(false)`.
  - Vite dev proxy (`frontend/vite.config.ts`) and Nginx (`frontend/nginx.conf`) serve `/api/*` same-origin cleanly. Direct cross-origin browser requests in production require `DEVFORGE_CORS_ALLOWED_ORIGINS` to match the frontend origin.

### 12. Secret Exposure Risks
- **Code & VCS Hygiene:** **`PASSED`** (`0` `VITE_*` secrets in `frontend/`; `.gitignore` excludes `.env`, `.env.*`, `*.pem`, `*.key`, `secrets/`; `SecretRedactor` masks Bearer, `AIza*`, `sk-*`, `ghp_*`, `github_pat_*`, and `x-goog-api-key` values; `D:\DevForge AI` has no `.git` history with leaked secrets).
- **Runtime Config Risks:** **`FAILED`** unless remediated before production:
  1. Missing `.env` causes default/Compose profiles to fall back to public repo placeholder secrets (`admin123!`, `author123!`, `devforge`, `devforge-local-development-jwt-secret...`) unless `SPRING_PROFILES_ACTIVE=prod` is explicitly active.
  2. `docker-compose.yml` publishes Postgres (`5432`) and Python Worker (`8090`) to `0.0.0.0` without loopback binding or worker auth token, and lacks `DEVFORGE_WORKSPACES_ROOT=/data/workspaces` on `python-worker`.
  3. Standalone JVM startup does not load `.env` automatically unless exported into the environment or imported via Spring `spring.config.import`.

---

## Exact Commands to Validate Configuration Locally

> Run all commands from `D:\DevForge AI`. Replace `<...>` placeholders safely via environment variables; never echo secret values in logs.

### 1. Verify `.env` Presence, Required Keys & Gitignore Protection (No Secret Printing)
```powershell
Test-Path "D:\DevForge AI\.env"
# Copy template if missing: Copy-Item "D:\DevForge AI\.env.example" "D:\DevForge AI\.env"
Get-Content "D:\DevForge AI\.env" | Where-Object { $_ -match "^[A-Z0-9_]+=" } | ForEach-Object { $p = $_.Split("=",2); [PSCustomObject]@{ Key=$p[0]; IsSet=($p[1].Trim().Length -gt 0); Length=$p[1].Trim().Length } } | Format-Table -AutoSize
```

### 2. Validate Orchestrator Database, Security & Mocked API Suite (H2 PostgreSQL Mode)
```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-25.0.2"
Set-Location "D:\DevForge AI\orchestrator"
& "C:\Users\user\.m2\wrapper\dists\apache-maven-3.9.9\8e74001100ff70d6af083c5511fcc5ec49282d7017cde82c3698eee8fdf86698\bin\mvn.cmd" -B -o test "-Djacoco.skip=true" "-Dtest=ConfigDbAndApiIntegrationTest,ApiSecurityAndNegativeTest,UnitAndSecurityTest"
```

### 3. Validate Production Fail-Fast Profile Against PostgreSQL (`prod`)
*(Run after creating/provisioning PostgreSQL user/DB and exporting env vars from `.env` in your PowerShell session — non-destructive startup & health check)*
```powershell
# Load .env into current PowerShell process without printing values
Get-Content "D:\DevForge AI\.env" | Where-Object { $_ -match "^[A-Z0-9_]+=" } | ForEach-Object { $p = $_.Split("=",2); [System.Environment]::SetEnvironmentVariable($p[0].Trim(), $p[1].Trim(), "Process") }
$env:SPRING_PROFILES_ACTIVE = "prod"
$env:DEVFORGE_SANDBOX_MODE = "process"
& "C:\Program Files\Java\jdk-25.0.2\bin\java.exe" -jar "D:\DevForge AI\orchestrator\target\devforge-orchestrator-1.0.0.jar"
```

### 4. Verify Running Local Backend (`127.0.0.1:8080`) & Frontend (`127.0.0.1:5173`) Health & RBAC
```powershell
Invoke-RestMethod -Uri "http://127.0.0.1:8080/actuator/health" -Method Get
$login = Invoke-RestMethod -Uri "http://127.0.0.1:8080/api/v1/auth/login" -Method Post -ContentType "application/json" -Body '{"username":"admin","password":"<ADMIN_PASSWORD>"}'
Invoke-RestMethod -Uri "http://127.0.0.1:8080/actuator/health" -Headers @{ Authorization = "Bearer $($login.token)" }
curl.exe -s -o NUL -w "%{http_code}" "http://127.0.0.1:5173/"
```

### 5. Verify Frontend Unit Tests & TypeScript Production Build
```powershell
Set-Location "D:\DevForge AI\frontend"
npm test
npm run build
```

### 6. Verify Live Gemini API Key Directly (Optional, Out-of-Band Pre-Check Before Enabling `DEVFORGE_LLM_PROVIDER=gemini`)
```powershell
# Reads GEMINI_API_KEY from current shell environment without hardcoding
curl.exe -s -w "`nHTTP_STATUS:%{http_code}`n" -X POST "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent" `
  -H "x-goog-api-key: $env:GEMINI_API_KEY" `
  -H "Content-Type: application/json" `
  -d '{"contents":[{"parts":[{"text":"Reply with JSON: {\"status\":\"ok\"}"}]}]}'
```
