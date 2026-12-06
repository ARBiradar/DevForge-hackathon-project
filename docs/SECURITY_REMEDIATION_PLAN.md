# DevForge AI — Security Remediation Plan

**Assessment Date:** 2026-12-05  
**Scope:** Safe, non-destructive remediation roadmap preserving existing application functionality, Windows PostgreSQL 18.7 data, and Docker volumes.

---

## 1. Prioritized Remediation Roadmap

### Immediate (Critical — Apply Now)
| Finding ID | Issue | Safe Remediation | Owner | Validation Criteria |
| --- | --- | --- | --- | --- |
| `DF-SEC-001` | Unauthenticated `python-worker` `:8090` exposed on `0.0.0.0` + `.py` symlink escape risk in AST analyzer | 1) Enforce constant-time `X-DevForge-Worker-Token` header verification (`DEVFORGE_WORKER_SECRET`) on all `/worker/v1/*` routes (exempting `/health`); 2) Send header from `PythonWorkerAdapter`; 3) Bind port `127.0.0.1:8090:8090` in `docker-compose.yml`; 4) Skip/reject symlinks escaping `root` in `analyzer.py`. | Backend / Worker Eng | Unauthenticated `POST /worker/v1/*` returns `HTTP 401`; authorized orchestrator requests return `200`; pytest suite passes. |

### Short-Term (High — Apply Now where Safe / Architectural Track for Infra)
| Finding ID | Issue | Safe Remediation | Owner | Validation Criteria |
| --- | --- | --- | --- | --- |
| `DF-SEC-002` | Direct `/var/run/docker.sock` mount in `root`-owned `orchestrator` container | **Architectural / Infra Backlog:** Place a filtering Docker Socket Proxy (`CONTAINERS`/`IMAGES` only, blocking host binds & privileged flags) in front of `orchestrator`, drop `orchestrator` user from `root`, and isolate sandbox runs via gVisor/Kata + internal Maven caching proxy. | DevSecOps / Platform Eng | `orchestrator` runs non-root without raw host Docker socket; privileged/host-bind flags denied at proxy. |
| `DF-SEC-003` | `AUTHOR` can self-approve tasks (`POST /api/v1/tasks/{id}/approve`) and launch heavy multi-repo benchmarks (`POST /api/v1/benchmarks`) | Restrict `POST /api/v1/tasks/*/approve` and `POST /api/v1/benchmarks` to `ROLE_ADMIN` in `SecurityConfig.java`, and hide/disable Approve/Reject UI buttons for non-`ADMIN` sessions in `App.tsx`. | Backend / Frontend Eng | `AUTHOR` gets `HTTP 403` on `/tasks/{id}/approve` and `/benchmarks`; `ADMIN` succeeds; normal `AUTHOR` workflows intact. |
| `DF-SEC-004` | `JwtAuthFilter` ignores account `enabled` status and fails to validate claims against `app_users` | Query `AppUserRepository` in `JwtAuthFilter` (rejecting disabled/deleted accounts), bind authoritative role from DB, and handle `JwtException | IllegalArgumentException` safely. | Backend Security Eng | Disabled user's previously issued valid JWT immediately receives `HTTP 401`. |
| `DF-SEC-005` | SSRF gaps in `GitUrlValidator` (silent DNS-failure pass, CGNAT/IPv6-ULA/IPv4-mapped bypasses, redirects) & `PomPolicyScanner` (`.mvn/maven.config`, untrusted `<repositories>`, additional script/download plugins, symlinks) | 1) Block `0.0.0.0/8`, CGNAT `100.64.0.0/10`, `198.18.0.0/15`, IPv6 ULA `fc00::/7`, IPv4-mapped IPv6, non-default ports; add runtime DNS resolution check (`validateForNetworkClone`) immediately before `Git.cloneRepository`; 2) Reject `.mvn/maven.config`, `.mvn/wrapper`, `.gitmodules`, non-sample `.git/hooks`, symlinks inside cloned/copied repos, untrusted `<repositories>`/`<pluginRepositories>` URLs, additional blocked Maven plugins, and set `dbf.setXIncludeAware(false)`. | Backend Security Eng | Unit + integration SSRF & hostile-repo tests pass; malicious fixtures rejected before build. |
| `DF-SEC-006` | Symlink escape gaps in `SolutionAgentService`, `ValidationService`, `RepoIngestionService`, and `ChallengePackageService` ZIP export path containment | Check `Files.isSymbolicLink` during workspace copies/file writes, verify `toRealPath()` parent containment before `Files.writeString`, and validate `ChallengePackageService` ZIP export path canonical containment within `storage.rootDir`. | Backend Eng | Symlink-escape and unsafe path unit tests reject escapes cleanly. |

### Medium-Term (Medium — Apply Safe Hardening Now + Roadmap Items)
| Finding ID | Issue | Safe Remediation | Owner | Validation Criteria |
| --- | --- | --- | --- | --- |
| `DF-SEC-007` | No brute-force rate limiting or audit logging on `POST /api/v1/auth/login` | Add bounded per-account/IP sliding-window throttling (returning `HTTP 429` after repeated consecutive failures) plus `AuditService` (`AUTH_LOGIN_SUCCESS` / `AUTH_LOGIN_FAILED` without logging secrets) and SLF4J security warnings. | Backend Security Eng | Repeated failed logins trigger `HTTP 429` and audit rows; normal ADMIN/AUTHOR logins unaffected. |
| `DF-SEC-008` | Missing HTTP security headers (`nginx.conf`, `SecurityConfig`) and `Server: nginx/1.27.5` header leak | Add `server_tokens off;`, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy`, and `Content-Security-Policy` to `frontend/nginx.conf` and `SecurityConfig.java`. | Frontend / DevOps Eng | `curl -I` / HTTP response checks on `:3000` and `:8080` confirm headers and hidden Nginx version. |
| `DF-SEC-009` | Missing resource ownership boundaries (`created_by` absent on `repositories`, `AUTHOR` can access/modify other users' runs/tasks/full exports) | **Roadmap (requires schema migration `V2__ownership.sql` & UX design confirmation):** Add `owner_username` to `repositories`, restrict `AUTHOR` mutations and `/export/full` to owner or `ADMIN`. | Product / Backend Eng | Cross-user `AUTHOR` access to unowned/other-author `/export/full` or `/runs` returns `403`. |
| `DF-SEC-010` | Unescaped JSON concatenation (`starting-repo.json` & audit JSON) & internal `localClonePath` disclosure | Replace raw JSON concatenation in `ChallengePackageService`, `PipelineOrchestratorService`, and `TaskController` with `ObjectMapper`; evaluate API DTO projection (`@JsonIgnore` on `localClonePath` after client migration). | Backend Eng | Special characters in `sourceUrl` produce valid escaped JSON. |
| `DF-SEC-011` | Over-broad DB grants on `audit_events` (`TRUNCATE`/`DELETE`), unencrypted local HTTP/DB transport, and JWT stored in `localStorage` | **Deployment Hardening Roadmap:** Restrict Postgres app role (`REVOKE TRUNCATE, DELETE ON audit_events` in prod), enforce TLS on Postgres/Nginx ingress, migrate frontend session token to `HttpOnly; SameSite=Strict` cookie auth. | DBA / AppSec Eng | App DB role cannot truncate `audit_events`; cookies carry `HttpOnly; SameSite=Strict`. |
| `DF-SEC-012` | Narrow 4-phrase `PromptSanitizer` regex & unescaped `label` attribute | Expand `PromptSanitizer` injection patterns, sanitize XML delimiter attributes (`"` -> `&quot;`), strip `<UNTRUSTED_REPO_CONTENT` tag variants case-insensitively. | AI Security Eng | Prompt sanitization unit tests verify tag/attribute breakout protection. |

### Long-Term (Low & Informational)
| Finding ID | Issue | Safe Remediation | Owner | Validation Criteria |
| --- | --- | --- | --- | --- |
| `DF-SEC-013` | `npm audit` flags 6 `devDependencies` (`tinypool` critical, `vite`/`esbuild` moderate) | Upgrade `vitest` / `vite` dev dependencies during next frontend tooling bump (verify build & Vitest compatibility; production Nginx bundle already has 0 runtime CVEs). | Frontend Eng | `npm audit` reports 0 high/critical advisories; `npm test` & `npm run build` pass. |
| `DF-SEC-014` | Pre-release `spring-ai:1.0.0-M6` milestone & default `UserDetailsServiceAutoConfiguration` startup noise | Upgrade Spring AI to GA `1.0.0` once released and explicitly exclude/suppress `UserDetailsServiceAutoConfiguration` or configure a scoped no-op manager. | Backend Eng | Clean Maven build & test suite pass on GA release. |
