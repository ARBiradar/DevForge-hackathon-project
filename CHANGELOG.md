# Changelog

## [1.0.0] - 2026-12-01
### Added
- Java 21 + Spring Boot 3.4 + Spring AI orchestrator with Flyway PostgreSQL schema (`V1__init_schema.sql`), JWT RBAC auth, and REST API (`/api/v1/*`).
- Language Adapter contract (`ARC-001`) with `JavaMavenAdapter` (JavaParser + JGit + offline Maven + AST mutator) and `PythonWorkerAdapter` (`/worker/v1/*`).
- Containerized Python 3.12 FastAPI worker (`python-worker`) supporting AST analysis, pytest execution, TF-IDF + Jaccard similarity, and Python AST mutation.
- Role-isolated AI pipeline (`TaskGeneratorService`, `SolutionAgentService`, `TestGeneratorService`), bounded context retrieval, prompt-injection sanitization, budget caps, and 429 retry/backoff.
- Full validation gate suite (`ValidationService`), self-contained package & verified public-only ZIP exporter (`ChallengePackageService`), `reproduce`, and `benchmark` runner.
- Picocli CLI covering all 10 commands (`ingest`, `analyze`, `generate`, `solve`, `test`, `validate`, `publish`, `run-all`, `benchmark`, `reproduce`).
- React + TypeScript Dashboard (`frontend/`) with all 7 MVP views, diff highlighting, collapsible logs, and Vitest suite.
- Pinned sandbox Dockerfiles (`sandbox/`), `docker-compose.yml`, GitHub Actions CI (`.github/workflows/ci.yml`), 3 Java reference repos, 1 Python repo, and 5 malicious security test fixtures.
