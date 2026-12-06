# DevForge AI — `SECURITY-1.0` Security Architecture

**Release:** `SECURITY-1.0`  
**Date:** 2026-12-06  

---

## 1. Updated System Architecture & Trust Boundaries

```
[ Browser / External API Client ]
         │  HTTPS :3443 (TLS 1.2/1.3, HSTS, Security Headers)  [HTTP :3000 -> 301 HTTPS]
         ▼
[ Frontend Container (nginx:1.27-alpine) ]
         │  Internal HTTP: http://orchestrator:8080/api/ (+ X-Forwarded-Proto: https)
         ▼
[ Spring Boot Orchestrator (Java 21, non-root UID 10001) ]  ◄── Dev API (:8080, Bearer/Cookie)
   ├──(TLS sslmode=verify-full, role: devforge_app)──► [ PostgreSQL 16.4 (:5432, ssl=on) ]
   ├──(X-DevForge-Worker-Token, internal HTTP)────────► [ Python Worker (127.0.0.1:8090, UID 10001) ]
   ├──(DOCKER_HOST=tcp://docker-proxy:2375)───────────► [ Filtering Docker Socket Proxy (docker_proxy_net) ]
   │                                                            │  (/var/run/docker.sock:ro -> policy filter)
   │                                                            ▼
   │                                                    [ Ephemeral Sandboxes (UID 10001, --read-only,
   │                                                      --cap-drop=ALL, --network=none, volume-subpath) ]
   └──(SsrfSafeHttpConnectionFactory, IP-pinned)──────► [ External Git HTTPS / Gemini / OpenAI HTTPS ]
```

### Trust Boundaries
1. **TB-1 Edge & Session Boundary (Browser <-> Nginx TLS <-> Spring Boot):** Enforces TLS termination (`:3443` self-signed dev CA locally, HSTS), strict Nginx & Spring security headers, `HttpOnly; SameSite=Lax` session cookies (`DEVFORGE_SESSION`, `Secure` over HTTPS), `XSRF-TOKEN` / `X-XSRF-TOKEN` CSRF protection for cookie sessions, per-`(user, ip)` brute-force login throttling (`HTTP 429`), and response DTO filtering.
2. **TB-2 Persistence & Audit Integrity Boundary (Orchestrator <-> PostgreSQL):** Flyway schema migrations (`V1`–`V3`) run using migration owner credentials (`DEVFORGE_FLYWAY_USER=devforge`), while runtime application traffic connects over verified TLS (`sslmode=verify-full`) using least-privilege role `devforge_app` (`SELECT, INSERT` only on `audit_events`; zero `DELETE` or `TRUNCATE`).
3. **TB-3 Multi-Tenant Resource Ownership Boundary (Controllers & Services <-> Entities):** Enforced by `OwnershipAuthorizationService` + `SecurityConfig` (`@EnableMethodSecurity`): `AUTHOR` accounts are strictly confined to their own repositories, runs, tasks, metrics, and public exports; `ADMIN` retains review/approval/benchmark/full-export/delete privileges.
4. **TB-4 Sandbox Execution Boundary (Orchestrator -> `docker-proxy` -> Ephemeral Containers):** `orchestrator` runs non-root (`10001:10001`) with **no raw `/var/run/docker.sock` mount**. All Docker commands traverse an internal network (`docker_proxy_net`) to `docker-proxy`, which rejects unapproved endpoints and rejects `POST /containers/create` payloads missing non-root UID, `ReadonlyRootfs`, `CapDrop=["ALL"]`, `SecurityOpt=["no-new-privileges:true"]`, or containing `Privileged:true`, `Binds`, `CapAdd`, host namespaces, or unapproved images/volumes.
5. **TB-5 Ingestion & SSRF Boundary (`GitUrlValidator` + `SsrfSafeHttpConnectionFactory` + `PomPolicyScanner`):** Validates initial Git URLs and every HTTP `301/302/303/307/308` redirect hop (`HTTPS`, port `443`, fail-closed DNS, blocked private/CGNAT/ULA/metadata IPv4/IPv6 ranges), pins resolved IPs via `SSLSocketFactory` against DNS rebinding, disables submodules/symlinks/hooks, and enforces Maven plugin & approved repository host policies.

---

## 2. Authentication & Session Revocation Flows

1. **Browser SPA Login:** `POST /api/v1/auth/login` (with `X-DevForge-Client: spa`) verifies credentials against BCrypt hashes in `app_users`, applies 15-minute sliding-window rate limiting, generates a JWT with unique `jti`, records `AUTH_LOGIN_SUCCESS`/`FAILED`/`RATE_LIMITED`, sets `DEVFORGE_SESSION` (`HttpOnly`, `SameSite=Lax`, `Secure` when HTTPS), and returns `{"username","role"}` without exposing the JWT to JavaScript or `localStorage`.
2. **Session Restore & CSRF Bootstrap:** `GET /api/v1/auth/session` validates the `DEVFORGE_SESSION` cookie via `JwtAuthFilter` (verifying HMAC signature, `jti` absence in `revoked_tokens`, `app_users.enabled == true`, and matching role) and eagerly emits `XSRF-TOKEN` via `CsrfCookieFilter`.
3. **State-Changing Cookie Requests:** Cookie-authenticated `POST/PUT/PATCH/DELETE` requests (except `/auth/login`) must carry `X-XSRF-TOKEN` matching `XSRF-TOKEN` (`HTTP 403` otherwise). CLI/API callers authenticating explicitly via `Authorization: Bearer <token>` bypass cookie CSRF checks while still undergoing full JWT + DB + `revoked_tokens` verification.
4. **Logout:** `POST /api/v1/auth/logout` writes `(jti, username, expires_at)` to `revoked_tokens`, records `AUTH_LOGOUT`, and clears `DEVFORGE_SESSION` (`Max-Age=0`). Immediately rejects subsequent reuse of both the cookie and raw JWT with `HTTP 401`.

---

## 3. Authorization & DTO Data Protection Model

- **`ADMIN`:** Full access across all repositories, runs, tasks, benchmarks, metrics, task human-review approval (`POST /api/v1/tasks/{id}/approve`), repository deletion (`DELETE /api/v1/repositories/{id}`), review artifact view (`GET /api/v1/tasks/{id}?includeReview=true`), and full challenge archive download (`GET /api/v1/tasks/{id}/export/full`).
- **`AUTHOR`:** Can ingest, analyze, run, publish, reproduce, view public tests (`hiddenTestCount` / `hasReferencePatch` summaries only), and download `/export/public` strictly for repositories owned by their `owner_username`. Cross-author access returns `HTTP 403 Forbidden`; admin-only operations return `HTTP 403 Forbidden`.
- **DTO Filtering (`ApiDtos.java`):** All API endpoints return DTO records omitting `localClonePath`, `packageDir`, `fullZipPath`, `publicZipPath`, and sanitizing server filesystem paths via `SecretRedactor.sanitizeForClient`.

---

## 4. Docker Sandbox Architecture & Host Runtime Constraint

- `docker-socket-proxy/proxy.py` restricts Docker Engine API access over `/var/run/docker.sock` to container creation/lifecycle/logs (`/containers/create`, `/start`, `/attach`, `/wait`, `/json`, `/logs`, `DELETE /containers/{id}`) plus `/_ping` and `/version`.
- `DockerSandboxRunner` supports configurable OCI runtimes (`devforge.sandbox.runtime` allowlisted to `runc`, `runsc`, `kata`).
- **Verified Host Constraint:** `docker info` on Windows 11 Docker Desktop exposes only `io.containerd.runc.v2` (`runc`) and `nvidia`; neither **gVisor (`runsc`)** nor **Kata Containers (`kata`)** is installed locally. Sandbox isolation locally therefore relies on `runc` + `cap-drop=ALL` + `--read-only` + `no-new-privileges` + `10001:10001` + `--network=none` + `docker-proxy` policy enforcement. Linux production nodes should configure `DEVFORGE_SANDBOX_RUNTIME=runsc` or `kata` for kernel-level virtualization isolation when executing untrusted multi-tenant builds.

---

## 5. Database Access Model

- **Docker PostgreSQL `16.4-alpine` (`5433` host -> `5432` internal):** TLS enabled (`ssl=on`), verified by `orchestrator` (`sslmode=verify-full&sslrootcert=/etc/devforge-tls/ca.crt`).
- **Role Split:** Migration owner `devforge` runs Flyway (`V1`, `V2`, `V3`); runtime app role `devforge_app` holds `SELECT, INSERT, UPDATE, DELETE` on operational tables (no `TRUNCATE` anywhere) and strictly `SELECT, INSERT` on `audit_events`.
- **Windows PostgreSQL `18.7` (`5432`):** Completely untouched and preserved.
