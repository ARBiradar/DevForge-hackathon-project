# DevForge AI — Beginner-Friendly Configuration Guide

This guide explains where to put your database credentials, xAI (Grok) API key, and internal secrets so you can run DevForge AI safely on Windows or with Docker Compose.

> **Security Rule:** Never paste real API keys, database passwords, or JWT secrets into Antigravity chat or commit `.env` to Git. Enter your keys directly into the local `.env` file on your machine. Backend secrets must **never** start with `VITE_`.

---

## 1. Where Your `.env` File Is Located

Your centralized environment file is at the project root:

```text
D:\DevForge AI\.env
```

- A clean, secret-free template lives next to it at `D:\DevForge AI\.env.example`.
- `.gitignore` already ignores `.env` and `.env.*` (while keeping `.env.example` tracked).
- How it gets loaded:
  - **Spring Boot Orchestrator:** `DotenvEnvironmentPostProcessor` automatically reads `D:\DevForge AI\.env` (or `../.env` when launched from `orchestrator/`) at startup (except when the `test` profile is active).
  - **Docker Compose:** Automatically reads `D:\DevForge AI\.env` from the repository root and overrides service-to-service URLs (such as `postgres:5432` and `http://python-worker:8090`).
  - **React/Vite Frontend:** Contains **no secrets** and talks only to backend `/api/v1` endpoints via Vite proxy (local) or Nginx reverse proxy (Docker).

---

## 2. Database Values to Enter (Windows vs Docker)

DevForge AI preserves both databases safely on separate ports:

| Environment | JDBC URL (`DEVFORGE_DB_URL`) | Username (`DEVFORGE_DB_USER`) | Password (`DEVFORGE_DB_PASSWORD`) | Notes |
| --- | --- | --- | --- | --- |
| **Local Windows PostgreSQL `18.7`** | `jdbc:postgresql://localhost:5432/devforge` | `devforge` | `root` | Used when running Spring Boot locally on Windows against your host Postgres service. |
| **Docker Compose (Internal Containers)** | Set automatically in `docker-compose.yml` (`jdbc:postgresql://postgres:5432/devforge?...`) | `devforge` (`POSTGRES_USER` & Flyway) / `devforge_app` (app runtime) | Your `.env` password | Containers communicate over Docker internal DNS `postgres:5432` with TLS enabled. |
| **Windows Client -> Docker Postgres** | `jdbc:postgresql://localhost:5433/devforge` | `devforge` | Your `.env` password | Use port `5433` only when connecting from Windows tools/pgAdmin to the Docker container. |

- **Flyway Settings (`DEVFORGE_FLYWAY_USER`, `DEVFORGE_FLYWAY_PASSWORD`):** Leave these **unset/omitted** in `.env` for local Windows execution so Flyway automatically inherits `DEVFORGE_DB_USER` and `DEVFORGE_DB_PASSWORD`. Docker Compose automatically passes the migration owner role (`devforge`) to Flyway and least-privilege role (`devforge_app`) to JPA runtime.

---

## 3. Setting Up xAI (Grok) — Required for Live AI Runs

OpenAI is disabled as an AI provider in DevForge AI. The default provider is **`xai`** using base URL **`https://api.x.ai/v1`**.

1. **Where to obtain your xAI API key:**
   - Sign in to the xAI Console (`https://console.x.ai`), open **API Keys**, and create a key (keys typically begin with `xai-`).
2. **Which variable receives the key:**
   - Paste your key into `XAI_API_KEY=` in `D:\DevForge AI\.env`.
3. **Which model variable you must configure:**
   - Set `XAI_MODEL=` in `D:\DevForge AI\.env` to an exact model ID enabled for your xAI account (you can verify enabled model IDs in the xAI Console or via `GET https://api.x.ai/v1/models` with your key).
   - DevForge AI does **not** hardcode an unverified xAI model name and does **not** silently fall back to OpenAI or Mock mode if `XAI_API_KEY` or `XAI_MODEL` is missing.
4. **Expected xAI lines in `D:\DevForge AI\.env`:**
   ```dotenv
   AI_PROVIDER=xai
   XAI_BASE_URL=https://api.x.ai/v1
   XAI_API_KEY=
   XAI_MODEL=
   ```

---

## 4. Required vs Optional Keys & Settings

- **Required for local startup:**
  - `DEVFORGE_DB_URL`, `DEVFORGE_DB_USER`, `DEVFORGE_DB_PASSWORD` (Postgres connection + Flyway)
  - `DEVFORGE_JWT_SECRET` (at least 32 characters; required in `prod`, pre-filled for local dev)
  - `DEVFORGE_ADMIN_PASSWORD`, `DEVFORGE_AUTHOR_PASSWORD` (initial seeded login accounts; do not leave default/template values in production)
- **Required when calling live xAI:**
  - `XAI_API_KEY` and `XAI_MODEL` (plus `AI_PROVIDER=xai`, `XAI_BASE_URL=https://api.x.ai/v1`)
- **Optional (only if you enable those integrations):**
  - `GEMINI_API_KEY`, `DEVFORGE_GEMINI_BASE_URL`, `DEVFORGE_LLM_MODEL`: Needed **only** if you explicitly change `AI_PROVIDER=gemini`.
  - `GITHUB_TOKEN`: Needed **only** if cloning **private** GitHub repositories (`Contents: Read-only` fine-grained PAT).
  - `DEVFORGE_WORKER_SECRET` (also accepts `DEVFORGE_WORKER_TOKEN`): Shared HMAC secret protecting `python-worker` `/worker/v1/*` routes when both orchestrator and worker use a shared token (strongly recommended if `python-worker` is running).
- **Not used by DevForge AI:**
  - `OPENROUTER_API_KEY`, `CLOUDFLARE_API_TOKEN`, and `OPENAI_API_KEY` are **not required and not used** by any runtime code path.

### Local Windows-Only vs Docker-Only Settings
- **Local Windows Execution (`mvn spring-boot:run` / IDE + `npm run dev`):**
  - `DEVFORGE_DB_URL=jdbc:postgresql://localhost:5432/devforge`
  - `DEVFORGE_COOKIE_SECURE=false` (so `HttpOnly` cookies work over local `http://127.0.0.1:5173`)
  - `DEVFORGE_PYTHON_WORKER_URL=http://localhost:8090`
  - `DEVFORGE_SANDBOX_MODE=process` (unless Docker Desktop is running and sandbox images are targeted)
  - Optional JDK 25 / PATH helpers: `DEVFORGE_MAVEN_BIN`, `DEVFORGE_BYTEBUDDY_AGENT`
- **Docker Compose Only:**
  - `DEVFORGE_DB_APP_USER` (`devforge_app`) & `DEVFORGE_DB_APP_PASSWORD` (least-privilege Postgres runtime role)
  - `DEVFORGE_DOCKER_WORKSPACES_VOLUME`, `DEVFORGE_DOCKER_M2_VOLUME`, `DEVFORGE_WORKSPACES_ROOT=/data/workspaces`
  - `DEVFORGE_SANDBOX_RUNTIME` (`runsc` / `kata` on Linux production nodes; empty/`runc` on Windows Docker Desktop)
  - Note: Inside `docker-compose.yml`, `DEVFORGE_DB_URL` (`postgres:5432` with `sslmode=verify-full`) and `DEVFORGE_PYTHON_WORKER_URL` (`http://python-worker:8090`) are automatically overridden for containers.

---

## 5. Complete Configuration Variable Reference

| Variable | Required? | Purpose | Where to obtain it | Where to enter it |
| --- | --- | --- | --- | --- |
| `DEVFORGE_DB_URL` | **Yes** | PostgreSQL JDBC URL | Local Windows (`localhost:5432`) or Docker host (`localhost:5433`) | `D:\DevForge AI\.env` |
| `DEVFORGE_DB_USER` | **Yes** | PostgreSQL username (`devforge`) | Your local PostgreSQL installation | `D:\DevForge AI\.env` |
| `DEVFORGE_DB_PASSWORD` | **Yes** | PostgreSQL password | Your local PostgreSQL installation | `D:\DevForge AI\.env` |
| `DEVFORGE_DB_APP_USER` | Docker/Prod | Least-privilege runtime DB user (`devforge_app`) | Created by `postgres-config/01-least-privilege.sql` | `D:\DevForge AI\.env` |
| `DEVFORGE_DB_APP_PASSWORD` | Docker/Prod | Password for `devforge_app` | Generate a strong local/prod password | `D:\DevForge AI\.env` |
| `DEVFORGE_FLYWAY_USER` | Optional (Docker auto) | Flyway migration owner username (omit locally) | Leave unset locally to inherit `DEVFORGE_DB_USER` | OS env / Compose |
| `DEVFORGE_FLYWAY_PASSWORD` | Optional (Docker auto) | Flyway migration owner password (omit locally) | Leave unset locally to inherit `DEVFORGE_DB_PASSWORD` | OS env / Compose |
| `AI_PROVIDER` | **Yes** (default `xai`) | Selects AI backend (`xai`, `gemini`, `mock`) | Set to `xai` | `D:\DevForge AI\.env` |
| `XAI_BASE_URL` | **Yes** (`xai`) | xAI REST base URL | Fixed: `https://api.x.ai/v1` | `D:\DevForge AI\.env` |
| `XAI_API_KEY` | **Yes** (live AI) | xAI authentication Bearer key | `https://console.x.ai` -> API Keys | `D:\DevForge AI\.env` |
| `XAI_MODEL` | **Yes** (live AI) | Model ID enabled on your xAI account | xAI Console or `/v1/models` | `D:\DevForge AI\.env` |
| `DEVFORGE_JWT_SECRET` | **Yes** | HMAC-SHA256 key (`>= 32` chars) for JWT tokens (`JWT_SECRET` alias supported) | Generate 32+ random characters locally | `D:\DevForge AI\.env` |
| `DEVFORGE_WORKER_SECRET` | Recommended | Shared secret between orchestrator & Python worker (`DEVFORGE_WORKER_TOKEN` alias) | Generate random 32-char string locally | `D:\DevForge AI\.env` |
| `DEVFORGE_ADMIN_USER` / `PASSWORD` | **Yes** | Initial ADMIN login account | Choose username & strong password | `D:\DevForge AI\.env` |
| `DEVFORGE_AUTHOR_USER` / `PASSWORD` | **Yes** | Initial AUTHOR login account | Choose username & strong password | `D:\DevForge AI\.env` |
| `DEVFORGE_COOKIE_SECURE` | Conditional | `false` on HTTP `localhost`; `true` on HTTPS/`:3443`/prod | Based on whether you open HTTP or HTTPS | `D:\DevForge AI\.env` |
| `DEVFORGE_CORS_ALLOWED_ORIGINS` | Yes (UI) | Allowed browser origins for CORS | Match frontend URL (`http://localhost:*` / `https://localhost:3443`) | `D:\DevForge AI\.env` |
| `GEMINI_API_KEY` | Optional | API key if `AI_PROVIDER=gemini` | Google AI Studio | `D:\DevForge AI\.env` |
| `GITHUB_TOKEN` | Optional | PAT for private GitHub repo clones (`Contents: Read-only`) | GitHub Developer Settings -> Fine-grained PATs | `D:\DevForge AI\.env` |
| `DEVFORGE_PYTHON_WORKER_URL` | Yes (Python repos) | URL of FastAPI worker (`http://localhost:8090` locally) | Local worker port or Docker service | `D:\DevForge AI\.env` |
| `DEVFORGE_SANDBOX_MODE` | **Yes** | `process` (local without Docker) or `docker` | Depends on your local setup | `D:\DevForge AI\.env` |

---

## 6. Configuring Production Secrets Later in OCI (Oracle Cloud Infrastructure)

Never deploy `D:\DevForge AI\.env` to OCI or bake secrets into Docker images:
1. Create an **OCI Vault** and **Master Encryption Key (KMS)**.
2. Store each sensitive value (`DEVFORGE_DB_PASSWORD`, `DEVFORGE_DB_APP_PASSWORD`, `DEVFORGE_JWT_SECRET`, `XAI_API_KEY`, `DEVFORGE_WORKER_SECRET`, `DEVFORGE_ADMIN_PASSWORD`, `DEVFORGE_AUTHOR_PASSWORD`, optional `GITHUB_TOKEN`) as an **OCI Vault Secret**.
3. Inject secrets at runtime via **OCI Container Instances environment/secret references** or **OKE (Kubernetes) External Secrets / OCI Vault CSI Driver** with `SPRING_PROFILES_ACTIVE=prod` and `DEVFORGE_COOKIE_SECURE=true`.
4. **If any secret was ever committed to Git:** Immediately revoke/rotate the secret at the provider (xAI Console, GitHub, Postgres, JWT signing key) and rewrite Git history with `git filter-repo` before force-pushing — simply deleting a line in a newer commit does **not** remove it from Git history.

---

## 7. Restarting DevForge AI After Changing `.env`

Spring Boot and Python Worker read environment settings at startup:
- **Local Windows processes:** Stop running terminals (`Ctrl+C`) and restart:
  - Orchestrator: `cd "D:\DevForge AI\orchestrator"; mvn spring-boot:run`
  - Python worker: `cd "D:\DevForge AI\python-worker"; uvicorn app.main:app --host 127.0.0.1 --port 8090`
  - Frontend: `cd "D:\DevForge AI\frontend"; npm run dev`
- **Docker Compose:** Recreate containers without deleting data volumes (**never pass `-v`**):
  ```powershell
  cd "D:\DevForge AI"
  docker compose up -d --build
  ```

---

## 8. How to Verify Each Integration

1. **PostgreSQL & Flyway + Spring Boot:**
   - Start `orchestrator`, then call `GET http://localhost:8080/actuator/health` -> expect `{"status":"UP",...}`.
   - If `DEVFORGE_DB_URL` or `DEVFORGE_DB_USER` is blank, startup immediately stops with a sanitized error naming the missing variable (never printing passwords).
2. **Authentication (`ADMIN` / `AUTHOR`):**
   - Open `http://127.0.0.1:5173` (local Vite) or `https://127.0.0.1:3443` (Docker Nginx) and sign in with your configured `DEVFORGE_ADMIN_USER` / `DEVFORGE_ADMIN_PASSWORD`.
3. **Python Worker:**
   - Call `GET http://127.0.0.1:8090/health` -> expect `{"status":"UP","schema_version":"worker.v1"}`.
4. **xAI (Grok) Integration:**
   - Ensure `AI_PROVIDER=xai`, `XAI_BASE_URL=https://api.x.ai/v1`, your real `XAI_API_KEY`, and your verified `XAI_MODEL` are set in `.env`, restart orchestrator, ingest a sample fixture repository, and start a pipeline run.
   - Missing `XAI_API_KEY` or `XAI_MODEL` returns a clear configuration error rather than silently calling OpenAI or mock mode.
