# DevForge AI — Security Test Evidence

**Assessment Date:** 2026-12-05  
**Environment:** Windows 11 (`D:\DevForge AI`), Docker Engine `29.10.1` (`docker compose` `v5.8.1`), Windows PostgreSQL `18.7` (`5432`), Docker PostgreSQL `16.4-alpine` (`5433`).  
All passwords, JWTs, API keys, and BCrypt hashes were masked/omitted during evidence collection.

---

## 1. Tools Used & Limitations

| Tool | Purpose | Executed? | Result / Limitation |
| --- | --- | --- | --- |
| Manual Source Audit (`read_file`, PowerShell search) | Complete code review of Java, React/TS, Python, SQL, Dockerfiles, Compose, Nginx | Yes | Inspected all controllers, services, domain entities, frontend src, worker modules, prompts, and configs. |
| Maven (`mvn.cmd` `3.9.9` + JDK `25.0.2`) | Backend compile, dependency inventory, JUnit/MockMvc security suites | Yes | 4 targeted suites (`33/33` passed); `JaCoCo` skipped (`-Djacoco.skip=true` for JDK 25); `EndToEndCrossRepoEvidenceTest` excluded from targeted post-fix run due to >3m local Maven subprocess runtime in sandbox. |
| Docker Compose (`29.10.1`) & `docker inspect` | Container build, mount inspection, DooD sandbox isolation, live security tests | Yes | Verified `orchestrator`, `python-worker`, `postgres`, `frontend`, and ephemeral `devforge-sandbox-java21:1.0.0` & `python312:1.0.0`. |
| `pytest` (inside `devforgeai-python-worker`) | Python worker functional & auth tests | Yes | `8 passed` (`httpx` installed ephemerally inside `--rm` test container since prod image omits `httpx`; fixtures copied to writable `/tmp` for mutation test). |
| `npm audit` / `npm test` (`vitest`) / `tsc` | Frontend CVE scan, TypeScript check, Vitest unit suite | Yes | `npm audit --omit=dev`: `0` vulnerabilities (`6` in devDependencies); `vitest`: `3/3` passed; `tsc --noEmit`: exit `0`. |
| `psql.exe` (`18.7`) | Database role, privilege, SSL, and audit-table verification | Yes | Audited both Windows PostgreSQL (`5432`) and Docker PostgreSQL (`5433`). |
| Redacted Secret Pattern Scan (PowerShell regex) | Secret leakage check across tracked files | Yes | `0` real secrets leaked (`7` hits exclusively synthetic dummy test tokens in JUnit files). |
| `semgrep`, `trivy`, `gitleaks`, `bandit`, `pip-audit`, `checkov`, `sonar-scanner`, `OWASP ZAP` | Automated SAST / container / IaC / DAST scanners | **No** | Binaries not installed on host (`Get-Command` -> `NOT_FOUND`). |

---

## 2. Files Inspected

- **Backend Java (`orchestrator/src/main`):** `DevForgeApplication.java`, `SecurityConfig.java`, `JwtAuthFilter.java`, `JwtService.java`, `UserInitializer.java`, `AuditService.java`, `SecretRedactor.java`, `AuthController.java`, `RepositoryController.java`, `RunController.java`, `TaskController.java`, `BenchmarkController.java`, `MetricsController.java`, `OpenApiController.java`, `GlobalExceptionHandler.java`, `DevForgeCliCommand.java`, `DevForgeProperties.java`, `DotenvEnvironmentPostProcessor.java`, `ConfigurationValidator.java`, `GitUrlValidator.java`, `SafeZipExtractor.java`, `PomPolicyScanner.java`, `RepoIngestionService.java`, `PromptSanitizer.java`, `PromptLoader.java`, `ContextRetrievalService.java`, `SpringAiLlmGateway.java`, `PipelineOrchestratorService.java`, `TaskGeneratorService.java`, `SolutionAgentService.java`, `TestGeneratorService.java`, `ValidationService.java`, `ChallengePackageService.java`, `BenchmarkService.java`, `JavaMavenAdapter.java`, `PythonWorkerAdapter.java`, `DockerSandboxRunner.java`, `ProcessSandboxRunner.java`, `SandboxProcessHelper.java`, `SandboxService.java`, `AppUser.java`, `RepositoryEntity.java`, `V1__init_schema.sql`, `application*.yml`, `pom.xml`, `prompts/*.md`.
- **Frontend (`frontend/`):** `src/App.tsx`, `src/api.ts`, `index.html`, `package.json`, `vite.config.ts`, `nginx.conf`, `Dockerfile`, `.dockerignore`.
- **Python Worker (`python-worker/`):** `app/main.py`, `app/analyzer.py`, `app/sandbox_adapter.py`, `app/schemas.py`, `app/similarity.py`, `tests/test_worker.py`, `Dockerfile`, `pyproject.toml`.
- **Infra / Docs:** `docker-compose.yml`, `.env.example`, `.gitignore`, `sandbox/java21-maven/Dockerfile`, `sandbox/python312-pytest/Dockerfile`, `docs/SECURITY.md`, `docs/THREAT_MODEL.md`.

---

## 3. Executed Tests & Observed Outcomes

### Pre-Remediation Baseline Probes (Live Stack)
- `GET http://127.0.0.1:3000/`: Returned `Server: nginx/1.27.5`, missing `Content-Security-Policy`, `X-Frame-Options`, `X-Content-Type-Options`.
- `POST http://127.0.0.1:8090/worker/v1/detect` (unauthenticated): Returned `HTTP 400` from handler (`_validate_path`), confirming missing worker auth.
- `POST /api/v1/benchmarks` & `/api/v1/tasks/.../approve` as `AUTHOR`: Returned `HTTP 400` / `HTTP 404` from controller logic instead of `403`.
- 7 rapid invalid logins (`POST /api/v1/auth/login`): Returned `401` × 7 (zero throttling).

### Post-Remediation Verification Tests (All Passed After Final Edits)
1. **Backend Unit & Security Suites (`mvn.cmd test "-Djacoco.skip=true" "-Dtest=ApiSecurityAndNegativeTest,ConfigDbAndApiIntegrationTest,MaliciousRepoSecurityTest,UnitAndSecurityTest"`):**
   - `ApiSecurityAndNegativeTest`: **8/8 passed** (includes `securityHardening_disabledJwtRevoked_authorBlockedOnAdminOps_headersAndRateLimitEnforced`)
   - `ConfigDbAndApiIntegrationTest`: **5/5 passed**
   - `MaliciousRepoSecurityTest`: **3/3 passed**
   - `UnitAndSecurityTest`: **17/17 passed** (includes `ssrfAndPomScanner_blockExtendedRangesMavenConfigAndExternalRepos`, `dockerSandboxRunner_usesConfinedVolumeSubpathAndRejectsEscapes`, updated `PromptSanitizer` checks)
   - **Total:** **33 tests run, 0 failures, 0 errors, 0 skipped**.
2. **Frontend Checks (`D:\DevForge AI\frontend`):**
   - `npm test`: `src/App.test.tsx` **3/3 passed**.
   - `npx tsc --noEmit`: Exit **0**.
   - `npm audit --omit=dev`: **0 vulnerabilities** (`npm audit`: 6 devDependency advisories in `vitest`/`vite`/`esbuild`/`tinypool`).
3. **Python Worker Suite (`devforgeai-python-worker` ephemeral container with writable `/tmp` test copy & `httpx`):**
   - `python -m pytest -q`: **8 passed** (including `test_worker_auth_enforced_when_secret_configured`).
4. **Live Stack Post-Remediation Checks (`docker compose up -d --build orchestrator python-worker frontend`):**
   - `GET http://127.0.0.1:8080/actuator/health`: `HTTP 200` `{"status":"UP","groups":["liveness","readiness"]}` + `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: strict-origin-when-cross-origin`, `Content-Security-Policy` present.
   - `GET http://127.0.0.1:3000/`: `HTTP 200`, `Server: nginx` (version hidden), `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Referrer-Policy: strict-origin-when-cross-origin`, `Content-Security-Policy` present, `Permissions-Policy` present.
   - `POST http://127.0.0.1:8090/worker/v1/detect` (unauthenticated): `HTTP 401`.
   - `AUTHOR` JWT on `POST /api/v1/tasks/.../approve`, `POST /api/v1/benchmarks`, `DELETE /api/v1/repositories/...`: All returned **`HTTP 403`**.
   - 11 rapid invalid logins (`live-rl-probe`): `401` × 10 followed by **`HTTP 429`** on attempt 11; Docker PostgreSQL `audit_events` recorded `AUTH_LOGIN_FAILED` (10), `AUTH_LOGIN_RATE_LIMITED` (1), `AUTH_LOGIN_SUCCESS` (2).
   - End-to-End Java Maven ZIP ingest + analyze: `status=ANALYZED`, `passed=1`, `failed=0`, `mode=DOCKER_CONTAINED`, `img=devforge-sandbox-java21:1.0.0`, cleaned up via `DELETE` (`HTTP 204`).
   - End-to-End Python pytest ZIP ingest + analyze (proving authenticated `X-DevForge-Worker-Token` `orchestrator` -> `python-worker` `detect`/`analyze` + `devforge-sandbox-python312:1.0.0` pytest): `status=ANALYZED`, `passed=1`, `failed=0`, `mode=DOCKER_CONTAINED`, cleaned up via `DELETE` (`HTTP 204`).
   - Windows PostgreSQL `18.7` (`5432`): Untouched (`postgresql-x64-18` `Running`, `win_pg_users=2`).
