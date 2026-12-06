# DevForge AI — Attack Surface Inventory

**Assessment Date:** 2026-12-05  
**Scope:** Local DevForge AI repository (`D:\DevForge AI`), Docker Compose runtime (`3000`, `8080`, `8090`, `5433`), Windows PostgreSQL `18.7` (`5432`), React/Vite frontend, Java 21 / Spring Boot 3.4.2 orchestrator, Python 3.12 FastAPI worker, and Docker sandbox images.

---

## 1. System Architecture & Trust Boundaries

```
[ Browser / External HTTP Client ]
         │  HTTP :3000 (Nginx SPA + /api/ proxy) or HTTP :5173 (Vite dev)
         ▼
[ Frontend Container (nginx:1.27-alpine) ]
         │  Internal DNS: http://orchestrator:8080/api/
         ▼
[ Spring Boot Orchestrator :8080 (Java 21 / Spring Boot 3.4.2) ]  ◄── Direct API callers (:8080)
   ├──► [ PostgreSQL DB ] (Compose postgres:16.4-alpine on :5433; Host Win 18.7 on :5432)
   ├──► [ Python Worker ] (http://python-worker:8090 / host :8090, FastAPI, UID 10001)
   ├──► [ Docker Engine ] (/var/run/docker.sock -> devforge-sandbox-java21 / python312)
   └──► [ External HTTPS ] (GitHub/Git clone, Gemini API, OpenAI/xAI-compatible API)
```

### Primary Trust Boundaries
1. **TB-1 — Client Browser / API Consumer ↔ Nginx / Spring Boot (`:3000`, `:8080`):** Unauthenticated login, authenticated `ADMIN`/`AUTHOR` REST operations, multipart ZIP uploads (`<=105 MB`).
2. **TB-2 — Orchestrator ↔ PostgreSQL (`postgres:5432` / `localhost:5432`):** Persistent storage of users (`app_users`), audit logs (`audit_events`), repositories, pipeline runs, hidden test suites, and reference patches.
3. **TB-3 — Orchestrator ↔ Python Worker (`:8090`):** REST/JSON service sharing `devforge_workspaces:/data/workspaces` (`:rw`). Executes AST parsing, similarity scoring, pytest, and mutation testing.
4. **TB-4 — Orchestrator ↔ Docker Socket (`/var/run/docker.sock`) ↔ Ephemeral Sandboxes:** Root-privileged daemon control socket vs untrusted repo code (`--user 10001:10001`, `--read-only`, `--network=none` during tests, `--mount type=volume,...,volume-subpath=...`).
5. **TB-5 — Orchestrator ↔ Untrusted Repository Content / External AI APIs:** External Git HTTPS targets (SSRF boundary), `pom.xml`/archive files (XXE, zip-slip, zip-bomb, symlink, build-plugin execution), and LLM prompt/response parsing (indirect prompt injection, code-write confinement).

---

## 2. REST API Endpoint Inventory (`orchestrator`)

| Endpoint | Method | Auth | Current Authz | Handler & Inputs | Sensitivity / Notes |
| --- | --- | --- | --- | --- | --- |
| `/actuator/health` | `GET` | Public | `permitAll()` | Spring Actuator | Returns `{"status":"UP","groups":["liveness","readiness"]}`; details `when_authorized`. |
| `/api/v1/openapi.yaml` | `GET` | Public | `permitAll()` | `OpenApiController.openApiSpec` | Serves static YAML spec. |
| `/api/v1/auth/login` | `POST` | Public | `permitAll()` | `AuthController.login(@Valid LoginRequest)` | Issues HS256 JWT (8h TTL); pre-fix lacks rate limiting and login audit events. |
| `/actuator/info`, `/actuator/metrics` | `GET` | JWT | Any authenticated user | Spring Actuator | Exposes JVM/runtime metrics to any `AUTHOR` or `ADMIN`. |
| `/api/v1/repositories` | `GET` | JWT | Any authenticated user | `RepositoryController.list` | Returns all repositories and task state counts across platform. |
| `/api/v1/repositories/ingest/git` | `POST` | JWT | Any authenticated user | `RepositoryController.ingestGit(@Valid IngestGitRequest)` | Validates URL via `GitUrlValidator`; triggers JGit clone or local fixture copy; leaks `localClonePath` in JSON. |
| `/api/v1/repositories/ingest/zip` | `POST` | JWT | Any authenticated user | `RepositoryController.ingestZip(MultipartFile)` | Streams ZIP through `SafeZipExtractor` (`<=100 MB` compressed / `200 MB` uncompressed / `10k` entries). |
| `/api/v1/repositories/{id}` | `GET` | JWT | Any authenticated user | `RepositoryController.get(@PathVariable UUID)` | Returns full `RepositoryEntity` including `codeMapJson`, `analysisJson`, `localClonePath`. |
| `/api/v1/repositories/{id}/analyze` | `POST` | JWT | Any authenticated user | `RepositoryController.analyze(@PathVariable UUID)` | Runs `PomPolicyScanner`, dependency prep (`--network=bridge`), AST code map, and baseline tests. |
| `/api/v1/repositories/{id}/runs` | `POST` | JWT | Any authenticated user | `RepositoryController.startRun(@Valid StartRunRequest)` | Triggers async or sync AI + sandbox validation pipeline. |
| `/api/v1/repositories/{id}` | `DELETE` | JWT | `hasRole("ADMIN")` | `RepositoryController.delete(@PathVariable UUID)` | Deletes DB record, repo workspace, and artifacts. |
| `/api/v1/runs` | `GET` | JWT | Any authenticated user | `RunController.list` | Lists all pipeline runs (`logsText`, `errorMessage`, `configJson`). |
| `/api/v1/runs/{id}` | `GET` | JWT | Any authenticated user | `RunController.detail(@PathVariable UUID)` | Returns run, tasks, similarity edges, and `llmCalls`. |
| `/api/v1/runs/{id}/resume` | `POST` | JWT | Any authenticated user | `RunController.resume(@PathVariable UUID)` | Resumes `FAILED` or `AWAITING_APPROVAL` pipeline run. |
| `/api/v1/tasks` | `GET` | JWT | Any authenticated user | `TaskController.list(state, type, difficulty, runId)` | Lists tasks across all runs. |
| `/api/v1/tasks/{id}` | `GET` | JWT | Any authenticated user | `TaskController.detail(@PathVariable UUID)` | Returns task, solution patch, public + hidden tests, validation reports. |
| `/api/v1/tasks/{id}/approve` | `POST` | JWT | Any authenticated user *(weak)* | `TaskController.approve(@RequestBody ApprovalRequest)` | Human-review checkpoint; pre-fix allows `AUTHOR` to self-approve. |
| `/api/v1/tasks/{id}/publish` | `POST` | JWT | Any authenticated user | `TaskController.publish(@PathVariable UUID)` | Enforces `FR-045` validation gates and builds full/public ZIP archives. |
| `/api/v1/tasks/{id}/reproduce` | `POST` | JWT | Any authenticated user | `TaskController.reproduce(@PathVariable UUID)` | Re-runs validation pipeline in isolated workspace. |
| `/api/v1/tasks/{id}/export/full` | `GET` | JWT | Any authenticated user | `TaskController.exportFull(@PathVariable UUID)` | Downloads full challenge ZIP including reference patch and hidden tests. |
| `/api/v1/tasks/{id}/export/public` | `GET` | JWT | Any authenticated user | `TaskController.exportPublic(@PathVariable UUID)` | Verifies clean ZIP (`verifyPublicZipClean`) and downloads public solver archive. |
| `/api/v1/benchmarks` | `GET` | JWT | Any authenticated user | `BenchmarkController.list` | Lists benchmark suites. |
| `/api/v1/benchmarks` | `POST` | JWT | Any authenticated user *(weak)* | `BenchmarkController.run(@Valid BenchmarkRequest)` | Executes up to 10 repeats × N repos × 20 tasks (compute & LLM cost amplification). |
| `/api/v1/metrics` | `GET` | JWT | Any authenticated user | `MetricsController.aggregate` | Returns aggregate platform metrics. |

---

## 3. Python Worker Endpoint Inventory (`python-worker`, port `8090`)

| Endpoint | Method | Pre-Fix Auth | Path Confinement | Notes |
| --- | --- | --- | --- | --- |
| `/health` | `GET` | None | N/A | Healthcheck returning `{"status":"UP","schema_version":"worker.v1"}`. |
| `/worker/v1/detect` | `POST` | None *(Critical)* | `_validate_path(DEVFORGE_WORKSPACES_ROOT)` | Reads `pyproject.toml` / `requirements.txt`. |
| `/worker/v1/analyze` | `POST` | None *(Critical)* | `_validate_path` *(symlinks unchecked)* | Walks `.py` files and parses AST. |
| `/worker/v1/test` | `POST` | None *(Critical)* | `_validate_path` | Executes `python -m pytest -q` directly inside `python-worker` container with host RW workspace access. |
| `/worker/v1/similarity` | `POST` | None *(Critical)* | N/A | Computes TF-IDF cosine + affected-file Jaccard matrix. |
| `/worker/v1/mutate` | `POST` | None *(Critical)* | `_validate_path` + `is_relative_to(root)` | Temporarily mutates `.py` files and runs `pytest` inside `python-worker`. |

---

## 4. CLI, Infrastructure, Frontend, Database & AI Surfaces

- **Picocli CLI (`DevForgeCliCommand`):** `ingest`, `analyze`, `generate`, `solve`, `test`, `validate`, `publish`, `run-all`, `benchmark`, `reproduce`, `sync-users` (runs locally with `WebApplicationType.NONE`).
- **Frontend (`frontend/`):** React 18 SPA served via Vite (`:5173` dev) or `nginx:1.27-alpine` (`:3000` Compose, proxying `/api/` -> `http://orchestrator:8080/api/`). Stores JWT + session JSON in `localStorage['devforge_session']`. No `dangerouslySetInnerHTML`.
- **Databases:**
  - Docker PostgreSQL `16.4-alpine` (`localhost:5433` -> `postgres:5432`, volume `devforge_pgdata`).
  - Windows PostgreSQL `18.7` (`localhost:5432`, service `postgresql-x64-18`, `ssl=off`, `scram-sha-256`).
  - 12 tables via Flyway `V1__init_schema.sql`; application DB role `devforge` (`NON-SUPERUSER`) holds full DML/DDL grants on all public tables including `TRUNCATE`/`DELETE` on `audit_events`.
- **AI Gateway & Prompts (`ai/`, `prompts/`):**
  - Supports `mock`, `gemini` (`x-goog-api-key` header, `RestClient` 5s connect / 60s read timeout), `openai` (Spring AI OpenAI-compatible starter, configured in `.env` for xAI base URL).
  - Prompt templates: `task-generator-v1.md`, `solution-agent-v1.md`, `test-generator-v1.md`, `quality-rubric-v1.md`.
- **Docker / Sandbox Infrastructure:**
  - 4 Compose services (`postgres`, `python-worker`, `orchestrator`, `frontend`), 2 hardened sandbox images (`devforge-sandbox-java21:1.0.0`, `devforge-sandbox-python312:1.0.0`), volumes (`devforge_pgdata`, `devforge_artifacts`, `devforge_workspaces`, `devforge_m2_cache`).
  - `/var/run/docker.sock` mounted into `orchestrator` (running as `root`).
- **Environment Variables (read from `.env` / Compose, redacted):**
  - DB: `DEVFORGE_DB_NAME`, `DEVFORGE_DB_USER`, `DEVFORGE_DB_PASSWORD`, `DEVFORGE_DB_URL`, pool sizing.
  - Security: `DEVFORGE_JWT_SECRET`, `DEVFORGE_JWT_TTL_SECONDS`, `DEVFORGE_ADMIN_USER/PASSWORD`, `DEVFORGE_AUTHOR_USER/PASSWORD`, `DEVFORGE_SYNC_SEED_PASSWORDS`, `DEVFORGE_CORS_ALLOWED_ORIGINS`.
  - AI: `DEVFORGE_LLM_PROVIDER`, `DEVFORGE_ALLOWED_PROVIDERS`, `DEVFORGE_LLM_MODEL`, `DEVFORGE_GEMINI_BASE_URL`, `GEMINI_API_KEY`, `OPENAI_BASE_URL`, `OPENAI_API_KEY`.
  - Git/Sandbox/Worker: `GITHUB_TOKEN`, `DEVFORGE_ALLOW_LOCAL_FIXTURES`, `DEVFORGE_FIXTURES_ROOT`, `DEVFORGE_PYTHON_WORKER_URL`, `DEVFORGE_SANDBOX_MODE`, `DEVFORGE_JAVA_SANDBOX_IMAGE`, `DEVFORGE_PYTHON_SANDBOX_IMAGE`, `DEVFORGE_SANDBOX_TIMEOUT_SECONDS`, `DEVFORGE_ENFORCE_WORKSPACE_CONFINEMENT`, `DEVFORGE_DOCKER_WORKSPACES_VOLUME`, `DEVFORGE_DOCKER_M2_VOLUME`.
