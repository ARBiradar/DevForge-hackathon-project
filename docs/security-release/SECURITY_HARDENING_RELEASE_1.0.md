# DevForge AI — `SECURITY-1.0` Security Hardening Release

**Release Tag:** `SECURITY-1.0`  
**Release Date:** 2026-12-06  
**Scope:** Complete remediation of outstanding `2026-12-05` Enterprise Security Audit findings (`DF-SEC-002`, `DF-SEC-005` residual, `DF-SEC-009`..`DF-SEC-014`) across workstreams `SEC-101`..`SEC-606`, regression validation, and evidence reporting.

---

## 1. Executive Release Summary

DevForge AI `SECURITY-1.0` hardens the platform across six coordinated engineering workstreams while preserving existing application workflows, Java/Python sandbox execution, Docker named volumes, and the standalone Windows PostgreSQL `18.7` (`5432`) instance.

Key delivered controls:
- **Docker Sandbox Isolation (`SEC-101`..`SEC-106`):** Removed raw `/var/run/docker.sock` access from `orchestrator`, introduced a filtering Python HTTP proxy (`docker-proxy` on internal network `docker_proxy_net`), switched `orchestrator` to non-root UID/GID `10001:10001`, and added configurable OCI runtime selection (`runc`, `runsc`, `kata`). *Host limitation noted:* Docker Desktop on Windows exposes only `runc` (`io.containerd.runc.v2`) and `nvidia`; `runsc`/`kata` require Linux host support.
- **Multi-Tenant Authorization (`SEC-201`..`SEC-208`):** Added Flyway migration `V2__ownership.sql` (`owner_username` on `repositories` and `benchmark_suites`), `OwnershipAuthorizationService`, controller/service enforcement across repositories, runs, tasks, exports, metrics, and benchmarks, and role-aware React UI guards.
- **Least-Privilege DB, Transport TLS, `HttpOnly` Cookies, CSRF & Revocation (`SEC-301`..`SEC-308`):** Separated Flyway migration role (`devforge`) from runtime app role (`devforge_app` with append-only `SELECT, INSERT` on `audit_events` and zero `TRUNCATE`), enabled Docker Postgres TLS (`ssl=on`, `sslmode=verify-full`), configured Nginx HTTPS (`:3443`, HSTS, `:3000 -> 301`), migrated SPA authentication from `localStorage` JWT to `HttpOnly; SameSite=Lax` cookie sessions + `X-XSRF-TOKEN` CSRF enforcement (preserving Bearer auth for CLI clients), and added `V3__session_revocation.sql` + `POST /api/v1/auth/logout`.
- **API DTO & Error Sanitization (`SEC-401`..`SEC-406`):** Replaced exposed JPA entities with explicit DTO projections (`ApiDtos.java`), eliminated `localClonePath`/`packageDir`/`fullZipPath`/`publicZipPath`, restricted `?includeReview=true` and `/export/full` to `ADMIN`, and sanitized stack/filesystem paths via `SecretRedactor.sanitizeForClient`.
- **Supply Chain & CI/CD Hardening (`SEC-501`..`SEC-508`):** Upgraded frontend `vite`/`vitest`/`@vitejs/plugin-react`/`@testing-library/jest-dom` to **0 `npm audit` vulnerabilities**, upgraded backend `spring-ai` from `1.0.0-M6` to `1.0.9` GA, generated CycloneDX SBOMs (`orchestrator` `121` components, `frontend` `166` components), and expanded `.github/workflows/ci.yml` with security scanning jobs.
- **SSRF Redirect & DNS-Rebinding Defense (`SEC-601`..`SEC-606`):** Implemented `SsrfSafeHttpConnectionFactory` inspecting every HTTP redirect (`301/302/303/307/308`) with IP-pinned `SSLSocketFactory`, extended fail-closed DNS & IPv4/IPv6 blocked ranges in `GitUrlValidator`, enforced Maven Central / allowlisted repository hosts in `PomPolicyScanner`, and verified hostile fixtures & mock redirect/rebinding tests.

---

## 2. Workstream Delivery Matrix (`SEC-101`..`SEC-606`)

| Task ID | Summary | Verification Evidence | Status |
| --- | --- | --- | --- |
| `SEC-101` | Filtering `docker-proxy` sidecar inspecting Docker HTTP API & create JSON | `docker-socket-proxy/proxy.py`, `Dockerfile`, compose E2E | **VERIFIED** |
| `SEC-102` | Minimum Docker API allowlist (`/_ping`, `/version`, `/containers/*`) | `test_proxy.py` (`2 passed`), live CLI probes (`docker ps` blocked) | **VERIFIED** |
| `SEC-103` | Block `Privileged`, `Binds`, host namespaces, root `User`, unapproved images/volumes | `test_proxy.py`, live blocked `--privileged`, `-v /:/host`, `--network=host` | **VERIFIED** |
| `SEC-104` | Non-root `orchestrator` (`10001:10001`), remove raw socket, `DOCKER_HOST=tcp://docker-proxy:2375` | `id` -> `uid=10001(devforge)`, `NO_RAW_SOCK=true`, `LEFTOVER_SBX=0` | **VERIFIED** |
| `SEC-105` | Configurable `devforge.sandbox.runtime` allowlist (`runc`/`runsc`/`kata`) | `DevForgeProperties`, `DockerSandboxRunner` verified; host lacks `runsc`/`kata` | **VERIFIED (Code; Host Lacks gVisor/Kata)** |
| `SEC-106` | Sandbox flags (`--read-only`, `--cap-drop=ALL`, `10001:10001`, `--network=none`) & Java/Python E2E | Live `shop-service` (`passed=32 failed=0`) & Python (`passed=1 failed=0`) via proxy | **VERIFIED** |
| `SEC-201` | Pre-migration `pg_dump` backup + Flyway `V2__ownership.sql` | `pre_sec_1.0.dump` (`59750` bytes), Flyway `V2` success (`t`) | **VERIFIED** |
| `SEC-202` | `ownerUsername` on `RepositoryEntity` & `BenchmarkSuite` (`'admin'` backfill) | Integration tests + live DB migration | **VERIFIED** |
| `SEC-203` | `OwnershipAuthorizationService` (`ADMIN` full, `AUTHOR` owner-only -> `403`) | `ApiSecurityAndNegativeTest` (`author`, `author2-sec`, `admin`) | **VERIFIED** |
| `SEC-204` | Ownership enforcement on repository list/get/ingest/analyze/startRun/delete | `ApiSecurityAndNegativeTest` + live `BOLA_AUTHOR_* = 403` | **VERIFIED** |
| `SEC-205` | Ownership enforcement on runs, tasks, publish, reproduce | `ApiSecurityAndNegativeTest`, `RunController`, `TaskController` | **VERIFIED** |
| `SEC-206` | Export & review authorization (`/export/full` -> `ADMIN`, `/export/public` -> owner/`ADMIN`) | Live `AUTHOR_EXPORT_FULL=403`, `AUTHOR_INCLUDE_REVIEW=403` | **VERIFIED** |
| `SEC-207` | Scoped `MetricsController` & `BenchmarkController` per caller | Controller/repo queries + `ApiSecurityAndNegativeTest` | **VERIFIED** |
| `SEC-208` | Frontend role-aware controls (`App.tsx`) + multi-tenant integration tests | `vitest` (`3 passed`), `ApiSecurityAndNegativeTest` | **VERIFIED** |
| `SEC-301` | Flyway `V3__session_revocation.sql`, `RevokedToken`, `RevokedTokenRepository` | Flyway `V3` success (`t`), logout -> `401` reuse check | **VERIFIED** |
| `SEC-302` | Dual Postgres roles (`devforge` Flyway vs `devforge_app` app runtime) | `01-least-privilege.sql`, `docker-compose.yml` verified | **VERIFIED** |
| `SEC-303` | Append-only `audit_events` for `devforge_app` (`SELECT, INSERT`, zero `TRUNCATE`) | Live `\z audit_events` (`devforge_app=ar/devforge`), `DELETE`/`TRUNCATE` denied | **VERIFIED** |
| `SEC-304` | PostgreSQL TLS (`ssl=on`, `sslmode=verify-full`) | Live Postgres `ssl=on`, orchestrator startup & queries verified | **VERIFIED** |
| `SEC-305` | Nginx HTTPS `:3443` + HTTP `:3000 -> 301` redirect + HSTS & security headers | Live `3000->301`, `:3443 200 OK` with HSTS/XFO/XCTO/CSP/Referrer-Policy | **VERIFIED** |
| `SEC-306` | `HttpOnly` `DEVFORGE_SESSION` cookie, `/auth/session`, `/auth/logout`, no `localStorage` JWT | Live `SPA_LOGIN_BODY={"role":"ADMIN","username":"admin"}` | **VERIFIED** |
| `SEC-307` | `CookieCsrfTokenRepository.withHttpOnlyFalse()` + `CsrfCookieFilter` + `X-XSRF-TOKEN` | Live `HTTPS_CSRF_BLOCK_INGEST=403`, authenticated SPA ingest `ANALYZED` | **VERIFIED** |
| `SEC-308` | Login/logout revocation, disabled-user JWT revocation, CSRF negative checks | `REVOKE_AFTER_LOGOUT=401`, `ApiSecurityAndNegativeTest` pass | **VERIFIED** |
| `SEC-401` | Explicit API DTO layer (`ApiDtos.java`) | Compilation + integration tests | **VERIFIED** |
| `SEC-402` | Remove `localClonePath`, `packageDir`, `fullZipPath`, `publicZipPath` from JSON APIs | `DTO_HAS_LOCAL_PATH=False`, `ApiSecurityAndNegativeTest` | **VERIFIED** |
| `SEC-403` | Redact `hiddenTestsJson` & `patchDiff` unless `ADMIN` passes `?includeReview=true` | `ApiSecurityAndNegativeTest`, `AUTHOR_INCLUDE_REVIEW=403` | **VERIFIED** |
| `SEC-404` | `ObjectMapper` structured serialization (`UserInitializer`, audit/packaging JSON) | Code inspection + `ConfigDbAndApiIntegrationTest` | **VERIFIED** |
| `SEC-405` | `SecretRedactor.sanitizeForClient` + `GlobalExceptionHandler` error/path scrubbing | `UnitAndSecurityTest`, `ApiSecurityAndNegativeTest` | **VERIFIED** |
| `SEC-406` | Negative API DTO/exposure regression coverage | `mvn verify` (`37 passed`) | **VERIFIED** |
| `SEC-501` | Upgrade `vite@^6.4.6`, `vitest@^5.1.2`, `@vitejs/plugin-react@^4.7.0`, `jest-dom@^8.0.0` | `npm ci`, `vitest` `3/3`, `tsc` `0`, `vite build`, `npm audit` -> **0 vulns** | **VERIFIED** |
| `SEC-502` | Upgrade `spring-ai` `1.0.0-M6` -> `1.0.9` GA (`spring-ai-model` + OpenAI starter) | `mvn clean verify -Djacoco.skip=true` (`37/37` pass) | **VERIFIED** |
| `SEC-503`..`SEC-507` | CI security gates (`bandit`, `pip-audit`, `npm audit`, `gitleaks`, `semgrep`, `trivy`) & CycloneDX SBOMs | CI YAML updated; backend/frontend SBOMs generated; local scanners `NOT_FOUND` | **IMPLEMENTED (CI); NOT TESTED Locally** |
| `SEC-508` | Complete 6-document `SECURITY-1.0` release & readiness suite | All 6 Markdown files under `docs/security-release/` | **VERIFIED** |
| `SEC-601`..`SEC-606` | Per-hop redirect SSRF validation, IP-pinned TLS/DNS-rebinding guard, Maven repo allowlist & hostile repo fixtures | `UnitAndSecurityTest`, `MaliciousRepoSecurityTest`, `fixtures/malicious-repos/*` | **VERIFIED** |
