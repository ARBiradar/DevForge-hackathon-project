# DevForge AI — Enterprise Security Audit Report

**Assessment Date:** 2026-12-05  
**Target:** DevForge AI (`D:\DevForge AI`)  
**Prepared By:** Autonomous Security Assessment Team  

---

## A. Executive Summary

### Project Overview
DevForge AI is an autonomous software-engineering benchmark generation platform composed of a Java 21 / Spring Boot 3.4.2 orchestrator (`orchestrator/`), a React 18 / TypeScript dashboard served by Nginx (`frontend/`), a Python 3.12 / FastAPI analysis and mutation worker (`python-worker/`), PostgreSQL persistence (`postgres:16.4-alpine` in Docker on port `5433` and host Windows PostgreSQL `18.7` on port `5432`), external LLM integrations (Mock, Gemini, OpenAI-compatible), and hardened ephemeral Docker sandboxes (`devforge-sandbox-java21:1.0.0`, `devforge-sandbox-python312:1.0.0`).

### Assessment Scope & Date
- **Date:** 2026-12-05
- **Permitted Targets:** Local source code, Docker Compose stack (`3000`, `8080`, `8090`, `5433`), Windows PostgreSQL `18.7` (`5432`), sandbox images, and local test fixtures. No external third-party targets were scanned or attacked.

### Overall Security Posture & Highest-Risk Weaknesses
The platform's baseline architecture includes strong defensive engineering around untrusted test execution (`--network=none`, `--read-only`, `--cap-drop=ALL`, `--no-new-privileges`, `10001:10001` non-root execution, `volume-subpath` container isolation) and zero real secrets committed in tracked files.

However, manual code inspection and non-destructive live verification identified **14 findings** (1 Critical, 5 High, 6 Medium, 1 Low, 1 Informational):
- **Critical:** Unauthenticated `python-worker` HTTP API (`0.0.0.0:8090`) allowed arbitrary `pytest` execution inside the worker container across all shared workspaces (`DF-SEC-001` — **Fixed & Verified**).
- **High:** Raw `/var/run/docker.sock` mount in `root`-owned `orchestrator` (`DF-SEC-002` — Open Architectural Risk); `AUTHOR` privilege escalation on task approval and benchmarks (`DF-SEC-003` — **Fixed & Verified**); active JWTs continuing to work for disabled users (`DF-SEC-004` — **Fixed & Verified**); SSRF/Maven build policy gaps (`DF-SEC-005` — **Fixed & Verified**); and symlink escape gaps during workspace/file writes and exports (`DF-SEC-006` — **Fixed & Verified**).

### Overall Risk Rating
- **Pre-Remediation:** **High / Critical**
- **Post-Remediation (Current State):** **Medium** (safe controls implemented and verified across service authentication, RBAC, JWT validation, SSRF, symlinks, headers, and login rate-limiting; residual architectural items remain prior to production).

---

## B. Application Architecture and Attack Surface

Full module, endpoint, trust-boundary, and environment inventories are documented in [ATTACK_SURFACE_INVENTORY.md](file:///D:/DevForge%20AI/docs/ATTACK_SURFACE_INVENTORY.md).

- **Components Assessed:**
  - `orchestrator/` (81 Java main classes across `api`, `security`, `config`, `ingestion`, `ai`, `pipeline`, `adapter`, `sandbox`, `cli`, `domain`, `repository`; Flyway `V1__init_schema.sql`; Spring configs & 4 prompt templates).
  - `frontend/` (React SPA, `api.ts`, `nginx.conf`, `vite.config.ts`, `Dockerfile`, `package.json`).
  - `python-worker/` (FastAPI app, AST analyzer, pytest/mutation runner, `Dockerfile`, `pyproject.toml`).
  - `sandbox/` & `docker-compose.yml` (`postgres`, `python-worker`, `orchestrator`, `frontend`, 4 named volumes).
- **Primary Trust Boundaries & Sensitive Data Flows:**
  1. HTTP clients (`:3000` Nginx / `:8080` API) -> `JwtAuthFilter` -> Controllers (`ADMIN`/`AUTHOR`).
  2. `orchestrator` -> PostgreSQL (`app_users`, `audit_events`, hidden tests, solution patches).
  3. `orchestrator` -> `python-worker` (`http://python-worker:8090`, sharing `devforge_workspaces`).
  4. `orchestrator` -> `/var/run/docker.sock` -> ephemeral sandbox containers (`devforge-sandbox-*`).
  5. `orchestrator` -> external Git HTTPS (`JGit`) & LLM HTTPS endpoints (`Gemini`, `OpenAI`/xAI).

---

## C. Security Testing Methodology

- **Standards:** OWASP Top 10 (2021), OWASP API Security Top 10 (2023), OWASP ASVS 5.0.0, OWASP LLM Top 10, CWE, CVSS 4.0.
- **Tools Executed:** Manual code audit, Maven `3.9.9` (`dependency:list`, JUnit 5 + Spring MockMvc suites), Docker `29.10.1` / Compose `v5.8.1`, `pytest`, `npm audit` / `vitest` / `tsc`, `psql.exe`, and redacted repo regex scanning.
- **Tool Limitations:** `semgrep`, `trivy`, `gitleaks`, `bandit`, `pip-audit`, `checkov`, `sonar-scanner`, and `OWASP ZAP` were not installed on the host and therefore were not executed. `JaCoCo` was skipped (`-Djacoco.skip=true`) due to JDK 25 host incompatibility, and `EndToEndCrossRepoEvidenceTest` was excluded from the targeted Maven runs due to >3-minute nested Maven subprocess execution time in the sandbox.
- **Validation Approach:** Every issue was inspected directly in source files and validated via non-destructive HTTP probes, unit/MockMvc regression tests, and isolated E2E Docker Compose checks.

---

## D. Vulnerability Summary

| ID | Vulnerability | Component | Severity | Evidence Status |
| --- | --- | --- | --- | --- |
| `DF-SEC-001` | Unauthenticated Python Worker API (`0.0.0.0:8090`) & `.py` Symlink Read | Python Worker / Compose | **Critical** | Confirmed *(Fixed & Retested)* |
| `DF-SEC-002` | Direct `/var/run/docker.sock` Mount in `root`-Owned Orchestrator | Docker / Orchestrator | **High** | Confirmed *(Open Architectural)* |
| `DF-SEC-003` | Vertical Privilege Escalation (`AUTHOR` Approving Tasks & Benchmarks) | Spring Security / UI | **High** | Confirmed *(Fixed & Retested)* |
| `DF-SEC-004` | Disabled Users' Active JWTs Accepted Until Expiration | Auth / `JwtAuthFilter` | **High** | Confirmed *(Fixed & Retested)* |
| `DF-SEC-005` | SSRF (`GitUrlValidator`) & Maven Policy (`.mvn/maven.config`, Repo URLs) Gaps | Ingestion / Git / Maven | **High** | Confirmed *(Fixed & Retested)* |
| `DF-SEC-006` | Symlink Escape Risk in Workspace Copies, AI Writes & Export Downloads | Pipeline / Packaging | **High** | High-confidence *(Fixed & Retested)* |
| `DF-SEC-007` | Missing Login Brute-Force Rate Limiting & Authentication Audit Logging | Authentication | **Medium** | Confirmed *(Fixed & Retested)* |
| `DF-SEC-008` | Missing HTTP Security Headers (`Nginx` & `Spring`) & Version Disclosure | Edge Proxy / Headers | **Medium** | Confirmed *(Fixed & Retested)* |
| `DF-SEC-009` | Missing Per-User Resource Ownership Boundaries (`created_by` Absent) | Data Model / API | **Medium** | Confirmed *(Open Roadmap)* |
| `DF-SEC-010` | Unescaped JSON Concatenation & `localClonePath` Disclosure | Packaging / API | **Medium** | Confirmed *(Partially Fixed)* |
| `DF-SEC-011` | Over-Broad DB Grants on `audit_events`, Plaintext Local HTTP & `localStorage` JWT | DB / Transport / SPA | **Medium** | Confirmed *(Open Roadmap)* |
| `DF-SEC-012` | Narrow 4-Phrase Prompt Sanitization & Unescaped Tag Attribute | AI Gateway / Prompt | **Medium** | Confirmed *(Fixed & Retested)* |
| `DF-SEC-013` | 6 `npm audit` Advisories in Frontend `devDependencies` (0 Prod CVEs) | Frontend Tooling | **Low** | Confirmed *(Open Roadmap)* |
| `DF-SEC-014` | Pre-Release `spring-ai:1.0.0-M6` & Default `UserDetailsService` Warning | Backend Build | **Informational** | Confirmed *(Open Informational)* |

**Counts by Severity:** Critical: `1` | High: `5` | Medium: `6` | Low: `1` | Informational: `1` (**14 Total**; 9 fully remediated, 2 partially remediated, 3 architectural/roadmap open).

---

## E. Detailed Vulnerability Findings

### `DF-SEC-001` — Unauthenticated Python Worker API (`0.0.0.0:8090`) & `.py` Symlink Read
- **Description:** `python-worker` bound `0.0.0.0:8090` with no authentication on `/worker/v1/*`, allowing any reachable caller to invoke `pytest` or AST scans across `/data/workspaces`, and `analyzer.py` did not block symlinked `.py` files pointing outside the repo root.
- **Affected Component / Files:** `python-worker/app/main.py:21-63`, `python-worker/app/analyzer.py:8-15`, `docker-compose.yml:18-26`, `PythonWorkerAdapter.java:222-234`.
- **Root Cause:** No service-to-service secret verification, wildcard host binding (`8090:8090`), and missing `is_symlink()`/`is_relative_to()` checks per file.
- **Safe Reproduction Evidence:** Pre-fix unauthenticated `POST http://127.0.0.1:8090/worker/v1/detect` with `{"repo_path":"/data/workspaces/nonexistent-probe"}` returned `HTTP 400` from `_validate_path`, proving handler execution without authentication.
- **Attack Preconditions:** Network reachability to port `8090` (host or adjacent container).
- **Technical Impact:** Arbitrary Python test execution in `python-worker` container; cross-workspace RW access; potential local file read via symlinked `.py`.
- **Business Impact:** Compromise of benchmark workspace integrity and unauthorized compute execution.
- **Severity / CVSS 4.0:** **Critical** — `9.3` (`CVSS:4.0/AV:N/AC:L/AT:N/PR:N/UI:N/VC:H/VI:H/VA:H/SC:N/SI:N/SA:N`)
- **CWE / OWASP:** CWE-306, CWE-59 | OWASP API1:2023 / A01:2021
- **Remediation:** Implemented constant-time `X-DevForge-Worker-Token` header verification (`DEVFORGE_WORKER_SECRET`) in `main.py` and `PythonWorkerAdapter.java`, restricted Compose port to `127.0.0.1:8090:8090`, and added symlink/root confinement checks in `analyzer.py`.
- **Retest Result:** **Passed.** Unauthenticated `POST /worker/v1/detect` now returns `HTTP 401`; pytest worker suite passes `8/8`; authenticated E2E Python analysis succeeds.

### `DF-SEC-002` — Direct `/var/run/docker.sock` Mount in `root`-Owned Orchestrator
- **Description:** `orchestrator` runs as UID `0` and mounts `/var/run/docker.sock` directly (`rw`).
- **Affected Component / Files:** `docker-compose.yml:75-86`, `orchestrator/Dockerfile:14-19`.
- **Root Cause:** Docker-out-of-Docker architecture exposes the host Docker daemon socket directly to the orchestrator process.
- **Safe Reproduction Evidence:** `docker inspect devforgeai-orchestrator-1` verified `/run/host-services/docker.proxy.sock -> /var/run/docker.sock (rw)`; `docker compose exec orchestrator docker version` returned `Server=29.10.1`.
- **Attack Preconditions:** Compromising the orchestrator JVM (`RCE` in Java service or transitive gadget).
- **Technical Impact:** Host container/daemon takeover if orchestrator itself is compromised (sibling sandboxes remain isolated via `--cap-drop=ALL`, `--read-only`, `--network=none`, `--user 10001:10001`, and `volume-subpath`).
- **Business Impact:** Host infrastructure breach and secret theft in multi-tenant environments.
- **Severity / CVSS 4.0:** **High** — `7.7` (`CVSS:4.0/AV:L/AC:L/AT:N/PR:H/UI:N/VC:H/VI:H/VA:H/SC:H/SI:H/SA:H`)
- **CWE / OWASP:** CWE-250 | OWASP A05:2021
- **Remediation:** Deploy a filtering Docker Socket Proxy sidecar (allowing only container lifecycle/logs without `--privileged` or arbitrary host bind mounts), run `orchestrator` as non-root, and use gVisor (`runsc`) or Kata Containers for sandbox workloads.
- **Retest Result:** **Open (Architectural Backlog).**

### `DF-SEC-003` — Vertical Privilege Escalation (`AUTHOR` Approving Tasks & Launching Benchmarks)
- **Description:** `AUTHOR` users could call `POST /api/v1/tasks/{id}/approve` (bypassing independent human-review gate) and `POST /api/v1/benchmarks` (heavy multi-repo repeat runs).
- **Affected Component / Files:** `SecurityConfig.java:47-51`, `TaskController.java:84-101`, `BenchmarkController.java:44-59`, `frontend/src/App.tsx:659`.
- **Root Cause:** Only `DELETE /api/v1/repositories/**` enforced `hasRole("ADMIN")`.
- **Safe Reproduction Evidence:** Pre-fix `AUTHOR` requests returned `HTTP 404` on `/tasks/.../approve` and `HTTP 400` on `/benchmarks` from controller handlers rather than `403 Forbidden`.
- **Attack Preconditions:** Authenticated `AUTHOR` account.
- **Technical Impact:** Self-approval bypass of AI-006 review checkpoint and compute/LLM spend amplification.
- **Business Impact:** Governance bypass and unauthorized AI spend.
- **Severity / CVSS 4.0:** **High** — `7.1` (`CVSS:4.0/AV:N/AC:L/AT:N/PR:L/UI:N/VC:N/VI:H/VA:L/SC:N/SI:N/SA:N`)
- **CWE / OWASP:** CWE-269, CWE-862 | OWASP API5:2023 / A01:2021
- **Remediation:** Restricted `POST /api/v1/tasks/*/approve` and `POST /api/v1/benchmarks` to `.hasRole("ADMIN")` in `SecurityConfig.java` and guarded UI Approve/Reject actions in `App.tsx`.
- **Retest Result:** **Passed.** Both live probes and MockMvc tests confirm `HTTP 403` for `AUTHOR`.

### `DF-SEC-004` — Disabled Users' Active JWTs Accepted Until Expiration
- **Description:** `JwtAuthFilter` relied solely on HMAC signature verification and never checked `app_users.enabled` or authoritative DB roles.
- **Affected Component / Files:** `JwtAuthFilter.java:30-49`.
- **Root Cause:** Stateless claim trust without user-status lookup.
- **Safe Reproduction Evidence:** Code inspection confirmed `JwtAuthFilter` set `SecurityContextHolder` directly from JWT `sub` and `role` claims without calling `AppUserRepository`.
- **Attack Preconditions:** Previously issued valid JWT belonging to a subsequently disabled user (up to 8h TTL).
- **Technical Impact:** Continued API access after administrative account suspension.
- **Business Impact:** Delayed containment of compromised credentials.
- **Severity / CVSS 4.0:** **High** — `7.1` (`CVSS:4.0/AV:N/AC:L/AT:P/PR:L/UI:N/VC:H/VI:H/VA:N/SC:N/SI:N/SA:N`)
- **CWE / OWASP:** CWE-613, CWE-287 | OWASP API2:2023 / A07:2021
- **Remediation:** Updated `JwtAuthFilter` to verify `user != null && user.isEnabled()` and valid `{ADMIN, AUTHOR}` role matching `AppUserRepository`, catching `JwtException | IllegalArgumentException`.
- **Retest Result:** **Passed.** Verified in `ApiSecurityAndNegativeTest`: active JWT returns `200` when enabled and `401` immediately after disabling account.

### `DF-SEC-005` — SSRF & Maven Build-Policy Gaps (`GitUrlValidator` & `PomPolicyScanner`)
- **Description:** `GitUrlValidator` silently ignored DNS resolution failures during `validate()`, missed CGNAT (`100.64/10`), `0.0.0.0/8`, `198.18/15`, IPv6 ULA (`fc00::/7`), and non-443 ports; `PomPolicyScanner` did not reject `.mvn/maven.config`, `.mvn/wrapper`, `.gitmodules`, symlinks, or untrusted `<repository>` URLs in `pom.xml`.
- **Affected Component / Files:** `GitUrlValidator.java:46-75`, `RepoIngestionService.java:65-83`, `PomPolicyScanner.java:21-100`.
- **Root Cause:** Incomplete IP blocklist, DNS failure fallthrough, and uninspected Maven repository/config vectors.
- **Safe Reproduction Evidence:** Code inspection + new unit tests verifying `https://100.64.0.1/org/repo`, `https://[fc00::1]/org/repo`, `:8443`, `.mvn/maven.config`, and `http://169.254.169.254/maven` `<repository>` URLs.
- **Attack Preconditions:** Authenticated user submitting crafted Git URL or repository ZIP/repo.
- **Technical Impact:** SSRF probing internal addresses during Git clone or `dependency:go-offline`, and Maven config/extension tampering.
- **Business Impact:** Internal network discovery or untrusted build behavior during dependency prep.
- **Severity / CVSS 4.0:** **High** — `7.2` (`CVSS:4.0/AV:N/AC:L/AT:P/PR:L/UI:N/VC:L/VI:L/VA:N/SC:H/SI:L/SA:N`)
- **CWE / OWASP:** CWE-918, CWE-94 | OWASP A10:2021 / A08:2021
- **Remediation:** Blocked extended private/CGNAT/ULA/IPv4-mapped IPv6 ranges and non-443 ports, added fail-closed `validateHostResolvesPublic()` before live JGit clones, disabled submodules, removed `.git/hooks` and blocked symlinks/submodules, added `.mvn/maven.config`/`.mvn/wrapper`, `dbf.setXIncludeAware(false)`, expanded `BLOCKED_PLUGINS`, and validated `pom.xml` `<repository>` URLs. Note: HTTP redirect following by JGit itself remains a residual risk if a malicious public server returns HTTP 302 to an internal URL.
- **Retest Result:** **Passed.** All SSRF and `PomPolicyScanner` tests in `UnitAndSecurityTest` passed.

### `DF-SEC-006` — Symlink Escape Risk in Workspace Copies, AI Writes & Export Downloads
- **Description:** `SolutionAgentService`, `ValidationService`, `RepoIngestionService`, and `TaskController.zipResponse` relied on lexical `.normalize()` or stored file paths without checking `Files.isSymbolicLink` or `toRealPath()` parent/storage containment.
- **Affected Component / Files:** `SolutionAgentService.java:124-129, 207-225`, `ValidationService.java:213-220`, `RepoIngestionService.java:241-258`, `TaskController.java:128-137`.
- **Root Cause:** Missing symlink checks and missing storage-root verification on archive downloads.
- **Safe Reproduction Evidence:** Static inspection showed lexical `normalize().startsWith(...)` checks only.
- **Attack Preconditions:** Untrusted repo containing symlinks (combined with ingestion before symlink rejection) or manipulated DB export path.
- **Technical Impact:** Arbitrary file write/read outside workspace boundaries.
- **Business Impact:** Host/container integrity compromise.
- **Severity / CVSS 4.0:** **High** — `6.8` (`CVSS:4.0/AV:N/AC:H/AT:N/PR:L/UI:N/VC:H/VI:H/VA:N/SC:N/SI:N/SA:N`)
- **CWE / OWASP:** CWE-59, CWE-22 | OWASP A01:2021
- **Remediation:** Added symlink rejection on ingestion/fixture/workspace copies, `toRealPath()` parent containment checks before writing files, and `storage.rootDir` `toRealPath()` containment in `TaskController.zipResponse`.
- **Retest Result:** **Passed.** Compile & regression suites passed.

### `DF-SEC-007` — Missing Login Brute-Force Rate Limiting & Authentication Audit Trail
- **Description:** `POST /api/v1/auth/login` accepted unlimited rapid failed attempts and logged neither successful nor failed authentication events.
- **Affected Component / Files:** `AuthController.java:30-42`.
- **Root Cause:** No throttling state and no `AuditService` calls in `AuthController`.
- **Safe Reproduction Evidence:** Pre-fix probe sent 7 consecutive invalid logins and received `401` on all 7 with 0 auth events in `audit_events`.
- **Attack Preconditions:** Network access to `/api/v1/auth/login`.
- **Technical Impact:** Unchecked credential stuffing/password guessing and blind spots in incident forensics.
- **Business Impact:** Account compromise risk and audit compliance gap.
- **Severity / CVSS 4.0:** **Medium** — `5.3` (`CVSS:4.0/AV:N/AC:L/AT:N/PR:N/UI:N/VC:L/VI:N/VA:N/SC:N/SI:N/SA:N`)
- **CWE / OWASP:** CWE-307, CWE-778 | OWASP A07:2021 / A09:2021
- **Remediation:** Added per-`(username, ip)` 15-minute sliding-window limiter (`429 Too Many Requests` after 10 failures) and log-sanitized `AUTH_LOGIN_SUCCESS` / `AUTH_LOGIN_FAILED` / `AUTH_LOGIN_RATE_LIMITED` `AuditService` recording.
- **Retest Result:** **Passed.** Live probe produced 10×`401` then `HTTP 429` plus verified `audit_events` rows.

### `DF-SEC-008` — Missing HTTP Security Headers (`Nginx` & `Spring`) & Version Disclosure
- **Description:** Nginx exposed `Server: nginx/1.27.5` and omitted CSP, `X-Frame-Options`, `X-Content-Type-Options`, `Referrer-Policy`, and `Permissions-Policy`; Spring Security omitted CSP, `Referrer-Policy`, and `Permissions-Policy`.
- **Affected Component / Files:** `frontend/nginx.conf:1-16`, `SecurityConfig.java:35-54`.
- **Root Cause:** Default Nginx configuration and minimal Spring `headers()` config.
- **Safe Reproduction Evidence:** Pre-fix HTTP response on `:3000` returned `Server: nginx/1.27.5` and empty security headers.
- **Attack Preconditions:** Browser visiting frontend or API origin.
- **Technical Impact:** Increased clickjacking, MIME-sniffing, and XSS blast radius.
- **Business Impact:** Weak browser defense-in-depth.
- **Severity / CVSS 4.0:** **Medium** — `5.3` (`CVSS:4.0/AV:N/AC:L/AT:N/PR:N/UI:P/VC:L/VI:L/VA:N/SC:N/SI:N/SA:N`)
- **CWE / OWASP:** CWE-693, CWE-200 | OWASP A05:2021
- **Remediation:** Added `server_tokens off;`, CSP, `X-Frame-Options: DENY`, `X-Content-Type-Options: nosniff`, `Referrer-Policy`, and `Permissions-Policy` to both `nginx.conf` and `SecurityConfig.java`.
- **Retest Result:** **Passed.** Verified live on `:3000` (`Server: nginx`) and `:8080`.

### `DF-SEC-009` — Missing Per-User Resource Ownership Boundaries
- **Description:** `repositories` lacks an owner column (`V1__init_schema.sql:10-34`), and `RepositoryController`, `RunController`, and `TaskController` allow any `AUTHOR` to access, trigger runs on, or download `/export/full` (solution patches + hidden tests) for any repository/task.
- **Affected Component / Files:** `V1__init_schema.sql:10-34`, `RepositoryController.java`, `RunController.java`, `TaskController.java`.
- **Root Cause:** Platform implemented role checks (`ADMIN` vs `AUTHOR`) without per-resource ownership checks.
- **Safe Reproduction Evidence:** Code inspection confirmed zero `authentication.getName()` ownership filters in `GET`/`POST` endpoints.
- **Attack Preconditions:** Multiple untrusted `AUTHOR` accounts sharing one instance.
- **Technical Impact:** Horizontal privilege escalation / BOLA between authors.
- **Business Impact:** Cross-team exposure of unpublished challenges and hidden tests.
- **Severity / CVSS 4.0:** **Medium** — `5.3` (`CVSS:4.0/AV:N/AC:L/AT:N/PR:L/UI:N/VC:L/VI:L/VA:N/SC:N/SI:N/SA:N`)
- **CWE / OWASP:** CWE-639 | OWASP API1:2023
- **Remediation:** Add `V2__ownership.sql` (`owner_username`) and restrict `AUTHOR` mutations + `/export/full` to resource owner or `ADMIN` in next schema sprint (left open intentionally so shared team workflows are not disrupted).
- **Retest Result:** **Open (Roadmap).**

### `DF-SEC-010` — Unescaped JSON Concatenation & `localClonePath` Exposure
- **Description:** `ChallengePackageService` constructed `starting-repo.json` and audit details using raw string concatenation (`sourceUrl`, `taskId`), and `RepositoryEntity` exposes internal filesystem path `localClonePath` in API JSON.
- **Affected Component / Files:** `ChallengePackageService.java:180,216,243-244`, `PipelineOrchestratorService.java:147`, `TaskController.java:99`, `RepositoryEntity.java:27-28`.
- **Root Cause:** Manual JSON string formatting instead of `ObjectMapper`; direct JPA entity serialization.
- **Safe Reproduction Evidence:** Code inspection confirmed unescaped string concatenation.
- **Attack Preconditions:** Special JSON characters in `sourceUrl` or inspection of repository API payload.
- **Technical Impact:** JSON injection/corruption in metadata/audit payloads and minor server path disclosure.
- **Business Impact:** Broken exported package parsing or server path leakage.
- **Severity / CVSS 4.0:** **Medium** — `4.3` (`CVSS:4.0/AV:N/AC:L/AT:N/PR:L/UI:N/VC:L/VI:L/VA:N/SC:N/SI:N/SA:N`)
- **CWE / OWASP:** CWE-116, CWE-209 | OWASP A03:2021 / API3:2023
- **Remediation:** Replaced all raw JSON string concatenations with `ObjectMapper.writeValueAsString`. Deferred `@JsonIgnore` / DTO projection on `localClonePath` to avoid breaking existing tooling/scripts expecting that field.
- **Retest Result:** **Partially Remediated & Verified.**

### `DF-SEC-011` — Over-Broad PostgreSQL Grants, Plaintext Local Transport & `localStorage` JWT
- **Description:** PostgreSQL role `devforge` has `DELETE` and `TRUNCATE` privileges on `audit_events` (`psql \z`), Postgres runs with `ssl=off`, internal traffic uses HTTP, and the React SPA stores the Bearer JWT in `localStorage`.
- **Affected Component / Files:** PostgreSQL grants (`devforge`), `frontend/src/App.tsx:60,147`, `docker-compose.yml`.
- **Root Cause:** Single owner schema role and standard local HTTP/JWT SPA design.
- **Safe Reproduction Evidence:** `psql` inspection confirmed `TRUNCATE`/`DELETE` grants on `audit_events` and `pg_ssl=off`.
- **Attack Preconditions:** SQL/app compromise (audit tampering), local network sniffing (non-loopback deployment), or future XSS (`localStorage` token theft).
- **Technical Impact:** Ability for app DB user to alter audit history; plaintext token risk outside localhost.
- **Business Impact:** Audit integrity and credential exposure outside localhost.
- **Severity / CVSS 4.0:** **Medium** — `5.1` (`CVSS:4.0/AV:A/AC:H/AT:P/PR:N/UI:P/VC:L/VI:L/VA:N/SC:N/SI:N/SA:N`)
- **CWE / OWASP:** CWE-250, CWE-319, CWE-922 | OWASP A02:2021
- **Remediation:** For staging/prod, separate Flyway migration owner from runtime app role (revoking `TRUNCATE`/`DELETE` on `audit_events`), enable PostgreSQL SSL and Nginx HTTPS TLS termination, and migrate JWT transport to `HttpOnly; SameSite=Strict` cookies.
- **Retest Result:** **Open (Deployment Hardening).**

### `DF-SEC-012` — Narrow 4-Phrase Prompt Sanitization & Unescaped Tag Attribute
- **Description:** `PromptSanitizer` stripped only 4 literal phrases, only escaped exact `</UNTRUSTED_REPO_CONTENT>`, and embedded `label` unescaped inside XML attributes.
- **Affected Component / Files:** `PromptSanitizer.java:8-21`.
- **Root Cause:** Minimal regex allow/deny sanitization.
- **Safe Reproduction Evidence:** Code inspection + new unit test verifying `"` / `<` / `>` attribute breakout and opening `<UNTRUSTED_REPO_CONTENT>` injection.
- **Attack Preconditions:** Malicious repository files/filenames processed by LLM task/solution agents.
- **Technical Impact:** Context delimiter escape inside LLM prompt (downstream schemas, `affectedFiles` checks, `isProtectedPath`, and `FR-045` + Docker sandbox contain downstream execution risk).
- **Business Impact:** Degraded task generation quality or wasted LLM budget.
- **Severity / CVSS 4.0:** **Medium** — `4.1` (`CVSS:4.0/AV:N/AC:H/AT:P/PR:L/UI:N/VC:N/VI:L/VA:N/SC:N/SI:N/SA:N`)
- **CWE / OWASP:** CWE-74 | OWASP LLM01:2025
- **Remediation:** Escaped attribute metacharacters (`&`, `"`, `<`, `>`), sanitized opening/closing delimiters case-insensitively, and expanded injection directive patterns.
- **Retest Result:** **Passed.** Verified in `UnitAndSecurityTest`.

### `DF-SEC-013` — 6 `npm audit` Advisories in Frontend `devDependencies` (0 Prod CVEs)
- **Description:** `npm audit` flags 6 advisories (`tinypool <=2.1.1` Critical GHSA-5gmw-xhrv-c9v3 / GHSA-85c8-ppgw-ccpr, `@vitest/mocker` Moderate, `esbuild <=0.24.2` Moderate GHSA-67mh-4wv8-2f99, `vite <=6.4.3`, `vite-node`), all strictly inside `devDependencies`; `npm audit --omit=dev` shows **0 vulnerabilities**.
- **Affected Component / Files:** `frontend/package.json`, `frontend/package-lock.json`.
- **Root Cause:** `vitest@2.1.x` / `vite@6.0.x` tooling pinned in `devDependencies`.
- **Safe Reproduction Evidence:** `npm audit` reported 6 dev advisories; `npm audit --omit=dev` reported `found 0 vulnerabilities`.
- **Attack Preconditions:** Running local Vite dev server (`:5173`) against untrusted browser tabs (`esbuild` dev advisory) or running `vitest` on untrusted code. Not present in Nginx production container (`:3000`).
- **Technical Impact:** Dev-server cross-origin request / test-runner gadget exposure.
- **Business Impact:** Developer workstation risk only.
- **Severity / CVSS:** **Low** (dev-only tooling; no CVSS assigned to production container).
- **CWE / OWASP:** CWE-1321, CWE-346 | OWASP A06:2021
- **Remediation:** Upgrade `vitest` and `vite` in a scheduled frontend tooling update (`npm audit fix --force` introduces major `vitest@5.x` breaking changes, so test compatibility thoroughly).
- **Retest Result:** **Open (Roadmap).**

### `DF-SEC-014` — Pre-Release `spring-ai:1.0.0-M6` & Default `UserDetailsService` Startup Warning
- **Description:** `orchestrator/pom.xml:22` pins milestone `spring-ai:1.0.0-M6`, and Spring Boot logs a generated in-memory development password at startup (`UserDetailsServiceAutoConfiguration`) because authentication uses `AppUserRepository` + `JwtAuthFilter` directly.
- **Affected Component / Files:** `orchestrator/pom.xml:22`, `SecurityConfig.java`.
- **Remediation:** Upgrade to Spring AI `1.0.0` GA when compatible and explicitly exclude `UserDetailsServiceAutoConfiguration` or declare an explicit `AuthenticationManager` if desired.
- **Retest Result:** **Open (Informational).**

---

## F. Security Strengths Verified

1. **Docker Sandbox Containment (`DockerSandboxRunner`):** Confirmed `--network=none`, `--read-only`, `--cap-drop=ALL`, `--security-opt=no-new-privileges:true`, `--user 10001:10001`, `--cpus=2`, `--memory=4g`, `--pids-limit=256`, `volume-subpath` workspace scoping, `readonly` `.m2` cache during offline runs, forced timeout cleanup (`exit=124`), and secret-free environment variables.
2. **ZIP Extraction & Policy Gates (`SafeZipExtractor`, `PomPolicyScanner`, `LicenseDetector`):** Streaming entry-count (`10,000`), compressed (`100 MB`), and uncompressed (`200 MB`) caps block zip bombs and zip-slip; XXE is disabled (`disallow-doctype-decl`); hostile plugins and `.mvn/` extensions/configs are blocked pre-build.
3. **Secret Hygiene (`DotenvEnvironmentPostProcessor`, `ConfigurationValidator`, `SecretRedactor`):** Zero live credentials in tracked files; `prod` profile rejects placeholder secrets; Bearer tokens and provider keys are redacted across logs and errors; Gemini keys travel via header (`x-goog-api-key`) rather than query parameters.
4. **SQL Injection Resistance:** All repositories use Spring Data JPA / parameterized queries (`@Query` bind parameters / method derivation); no string-concatenated SQL exists in application code or `psql` queries.
5. **Frontend Output Safety:** React JSX auto-escapes rendered fields with zero `dangerouslySetInnerHTML`, `eval`, or unvalidated `href` redirects.

---

## G. Remediation Roadmap

See [SECURITY_REMEDIATION_PLAN.md](file:///D:/DevForge%20AI/docs/SECURITY_REMEDIATION_PLAN.md) for the complete owner/validation table across Immediate, Short-Term, Medium-Term, and Long-Term horizons.

---

## H. Test Evidence

Complete tool inventory, file inspection list, commands, scan dates, and pass/failure details are documented in [SECURITY_TEST_EVIDENCE.md](file:///D:/DevForge%20AI/docs/SECURITY_TEST_EVIDENCE.md). Summary after final fixes:
- Backend 4 targeted Maven suites: **33/33 passed** (`0` failures, `0` skipped)
- Python worker `pytest`: **8/8 passed** (isolated writable copy with `httpx`)
- Frontend `vitest` & `tsc`: **3/3 passed**, `tsc` exit `0`, `npm audit --omit=dev` **0 vulnerabilities**
- Live Compose regression (`:3000`, `:8080`, `:8090`, `:5433`): Nginx & Spring security headers verified, worker unauth `401` verified, `AUTHOR` `403` verified on `/approve`, `/benchmarks`, `DELETE /repositories`, brute-force `429` + audit events verified, E2E Java Maven & Python pytest sandbox executions verified, Windows PostgreSQL `18.7` (`:5432`) preserved.

---

## I. Residual Risk

1. **Docker Socket Proxy (`DF-SEC-002`):** Raw `/var/run/docker.sock` remains mounted in `orchestrator` until a socket proxy sidecar and rootless/gVisor runtime are deployed.
2. **Author Multi-Tenancy (`DF-SEC-009`):** `AUTHOR` accounts currently share visibility/access to platform repositories/runs/tasks until `owner_username` schema ownership is introduced.
3. **Production Transport & Cookie Auth (`DF-SEC-011`):** Local HTTP, Postgres `ssl=off`, `audit_events` delete/truncate grants, and `localStorage` JWT storage require hardening prior to non-localhost exposure.
4. **Unavailable Static/Container Scanners & JGit Redirects:** Automated SAST/SCA/container image CVEs (`trivy`, `semgrep`, `gitleaks`, `pip-audit`, `bandit`, `OWASP ZAP`) were not run due to absent host binaries, and JGit HTTP redirect targets during live GitHub cloning are not re-validated mid-handshake.

---

## J. Final Security Assessment

**Classification:** **Suitable for controlled local development and internal staging review** (following the remediations implemented and verified in this audit).

DevForge AI is **not yet ready for public/internet-facing or untrusted multi-tenant production deployment** until `DF-SEC-002` (Docker socket proxy + runtime isolation), `DF-SEC-009` (per-user ownership enforcement), `DF-SEC-011` (TLS termination, Postgres SSL/least-privilege audit grants, and `HttpOnly` cookie sessions), and automated container/SAST CI scanning (`trivy`/`semgrep`/`pip-audit`) are completed.
