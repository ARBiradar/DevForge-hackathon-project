# DevForge AI `SECURITY-1.0` — Release Changelog

**Release Tag:** `SECURITY-1.0`  
**Date:** 2026-12-06  

---

## 1. Files Created & Modified

### Newly Created Files
- `docker-socket-proxy/Dockerfile`, `docker-socket-proxy/proxy.py`, `docker-socket-proxy/test_proxy.py`
- `postgres-config/01-least-privilege.sql`
- `orchestrator/src/main/resources/db/migration/V2__ownership.sql`
- `orchestrator/src/main/resources/db/migration/V3__session_revocation.sql`
- `orchestrator/src/main/java/com/devforge/api/dto/ApiDtos.java`
- `orchestrator/src/main/java/com/devforge/domain/RevokedToken.java`
- `orchestrator/src/main/java/com/devforge/repository/RevokedTokenRepository.java`
- `orchestrator/src/main/java/com/devforge/security/OwnershipAuthorizationService.java`
- `orchestrator/src/main/java/com/devforge/ingestion/SsrfSafeHttpConnectionFactory.java`
- `fixtures/malicious-repos/untrusted-maven-config/pom.xml`, `fixtures/malicious-repos/untrusted-maven-config/.mvn/maven.config`
- `fixtures/malicious-repos/untrusted-repo-url/pom.xml`
- `docs/security-release/*` (all 6 `SECURITY-1.0` deliverables)

### Modified Files
- Infrastructure & CI: `docker-compose.yml`, `.env.example`, `.github/workflows/ci.yml`
- Backend Build & Config: `orchestrator/Dockerfile`, `orchestrator/pom.xml`, `orchestrator/src/main/resources/application.yml`, `orchestrator/src/test/resources/application-test.yml`, `orchestrator/src/main/java/com/devforge/config/DevForgeProperties.java`
- Backend Security & Auth: `SecurityConfig.java`, `JwtAuthFilter.java`, `JwtService.java`, `AuthController.java`, `SecretRedactor.java`, `UserInitializer.java`
- Backend API & Pipeline Ownership/DTOs: `RepositoryController.java`, `RunController.java`, `TaskController.java`, `BenchmarkController.java`, `MetricsController.java`, `GlobalExceptionHandler.java`, `RepositoryEntity.java`, `BenchmarkSuite.java`, `RepositoryEntityRepository.java`, `PipelineRunRepository.java`, `ChallengeTaskRepository.java`, `BenchmarkSuiteRepository.java`, `RepoIngestionService.java`, `PipelineOrchestratorService.java`, `ChallengePackageService.java`, `BenchmarkService.java`
- Backend Ingestion & Sandbox: `GitUrlValidator.java`, `PomPolicyScanner.java`, `DockerSandboxRunner.java`, `SandboxService.java`
- Backend Tests: `ApiSecurityAndNegativeTest.java`, `EndToEndCrossRepoEvidenceTest.java`, `MaliciousRepoSecurityTest.java`, `UnitAndSecurityTest.java`
- Frontend: `frontend/Dockerfile`, `frontend/nginx.conf`, `frontend/package.json`, `frontend/package-lock.json`, `frontend/src/api.ts`, `frontend/src/App.tsx`, `frontend/src/App.test.tsx`, `frontend/src/test/setup.ts`

---

## 2. Database Migrations Added
- **`V2__ownership.sql`:** Adds `owner_username VARCHAR(100) NOT NULL DEFAULT 'admin'` and owner/created indexes to `repositories` and `benchmark_suites` (preserving pre-existing rows cleanly).
- **`V3__session_revocation.sql`:** Creates `revoked_tokens (jti, username, expires_at, revoked_at)` for immediate logout token invalidation.

---

## 3. Configuration & Environment Changes
- **Docker Compose:** Added `tls-init`, `db-role-init`, `volume-init`, and `docker-proxy` services; removed `/var/run/docker.sock` from `orchestrator`; switched `orchestrator` to UID `10001` with `DOCKER_HOST=tcp://docker-proxy:2375`; added HTTPS reverse proxy mapping `3443:443` with `3000:80` -> `301` HTTPS redirect.
- **New/Updated Env Vars (see `.env.example`):** `DEVFORGE_DB_APP_USER`, `DEVFORGE_DB_APP_PASSWORD`, `DEVFORGE_FLYWAY_USER`, `DEVFORGE_FLYWAY_PASSWORD`, `DEVFORGE_COOKIE_SECURE`, `DEVFORGE_SANDBOX_RUNTIME`, `DEVFORGE_SANDBOX_ALLOW_BUILD_NETWORK`.
- **Dependencies:** Upgraded frontend `vite` (`6.0.3` -> `6.4.6`), `vitest` (`2.1.8` -> `5.1.2`), `@vitejs/plugin-react` (`4.3.4` -> `4.7.0`), `@testing-library/jest-dom` (`6.6.3` -> `8.0.0`); upgraded backend `spring-ai` (`1.0.0-M6` -> `1.0.9` GA) and added `cyclonedx-maven-plugin:2.9.1`.

---

## 4. API Compatibility Changes (Documented Breaking Changes)
1. **Multi-Tenant Authorization Enforcement (`HTTP 403`):** `AUTHOR` users now receive `403` when accessing/mutating repositories, runs, or tasks owned by other users.
2. **Removed Fields from API DTOs:** `localClonePath` (repository DTOs), `packageDir`/`fullZipPath`/`publicZipPath` (package DTO), and default `patchDiff`/`hiddenTestsJson` (task detail DTO for non-review callers) are omitted.
3. **Restricted Review/Export Endpoints:** `GET /api/v1/tasks/{id}/export/full` and `?includeReview=true` now require `ROLE_ADMIN` (`AUTHOR` receives `403`, while owning `AUTHOR` retains `/export/public`).
4. **SPA Session & CSRF:** Browser login (`X-DevForge-Client: spa`) sets `HttpOnly` `DEVFORGE_SESSION` + `XSRF-TOKEN` cookies and omits `"token"` from the JSON body. Non-browser CLI/API clients continue authenticating via `POST /api/v1/auth/login` -> `Authorization: Bearer <token>`.
5. **New Auth Endpoints:** `GET /api/v1/auth/session`, `GET /api/v1/auth/csrf`, `POST /api/v1/auth/logout`.

---

## 5. Deployment & Rollback Instructions

### Safe Backup & Deployment
1. Back up Docker Postgres (`5433`) before deploying: `docker compose exec -T postgres pg_dump -U devforge -Fc devforge > pre_sec_1.0.dump`
2. Set strong unique secrets in `.env` (`DEVFORGE_JWT_SECRET`, `DEVFORGE_DB_PASSWORD`, `DEVFORGE_DB_APP_PASSWORD`, `DEVFORGE_WORKER_SECRET`, `DEVFORGE_ADMIN_PASSWORD`, `DEVFORGE_AUTHOR_PASSWORD`).
3. Build & start without removing volumes: `docker compose up -d --build` (never run `docker compose down -v`).
4. For production ingress, replace generated dev certs in `devforge_tls` with enterprise CA certificates, set `DEVFORGE_COOKIE_SECURE=true`, `SPRING_PROFILES_ACTIVE=prod`, remove direct `:8080` host port exposure, and configure `DEVFORGE_SANDBOX_RUNTIME=runsc` (or `kata`) on Linux hosts.

### Rollback Instructions
1. Stop updated containers cleanly **without `-v`**: `docker compose stop orchestrator frontend docker-proxy`
2. Restore pre-migration Docker Postgres backup if reverting `V2`/`V3`: `docker compose exec -T postgres pg_restore -U devforge --clean --if-exists -d devforge < pre_sec_1.0.dump`
3. Revert application source/config to pre-`SECURITY-1.0` revision and rebuild (`docker compose up -d --build`).
4. Windows PostgreSQL `18.7` (`5432`) remains independent and untouched throughout both deployment and rollback.
