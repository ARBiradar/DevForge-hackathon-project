# DevForge — Deployment & Operations Guide

## 1. Docker Compose (Recommended Production / Demo Setup, `OPS-001`, `NFR-008`)

1. Copy `.env.example` to `.env` and replace `DEVFORGE_JWT_SECRET`, database passwords, and admin/author passwords.
2. Build the pinned sandbox images used by `DockerSandboxRunner`:
   ```bash
   docker build -t devforge-sandbox-java21:1.0.0 ./sandbox/java21-maven
   docker build -t devforge-sandbox-python312:1.0.0 ./sandbox/python312-pytest
   ```
3. Start the entire stack (PostgreSQL 16, Python Worker, Spring Boot Orchestrator, React Nginx Dashboard):
   ```bash
   docker compose up --build -d
   ```
4. Verify health:
   - Orchestrator: `GET http://localhost:8080/actuator/health`
   - Python Worker: `GET http://localhost:8090/health`
   - Dashboard UI: `http://localhost:3000`

## 2. Local Development (Without Docker)
- **Orchestrator:** `cd orchestrator && mvn spring-boot:run` (or pass `--spring.profiles.active=test` for embedded H2).
- **Python Worker:** `cd python-worker && uvicorn app.main:app --port 8090`
- **Frontend:** `cd frontend && npm install && npm run dev` (proxied to `http://localhost:8080`).

## 3. Backup & Rollback Procedures
- **Database Backup:** `docker compose exec postgres pg_dump -U devforge devforge > backup-$(date +%F).sql`
- **Artifact Backup:** Tar `devforge_artifacts` volume (`/data/artifacts/packages`) nightly alongside DB dump.
- **Rollback:** Pin previous image tag in `docker-compose.yml`, restore DB dump if a forward migration changed schema, and run `docker compose up -d`. Flyway tracks schema versions cleanly in `flyway_schema_history`.
