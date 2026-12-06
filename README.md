# DevForge — Autonomous Repository-to-Challenge Platform

DevForge takes an existing software repository (Java 21 + Spring Boot 3 + Maven + JUnit 5 as primary MVP target, plus Python 3.11+ + pytest via integrated worker) and autonomously generates, solves, tests, validates, and packages realistic software engineering challenges with machine-verified evidence.

## Key Capabilities
- **Safe Ingestion & Policy Gate:** GitHub HTTPS cloning (with SSRF guards) and ZIP uploads (with zip-slip/zip-bomb protection), SPDX license detection (`SEC-011`), and `pom.xml` untrusted-plugin scanning (`SEC-015`).
- **Structural Code Mapping:** JavaParser AST extraction of packages, stereotypes (`@RestController`, `@Service`, `@Repository`, `@Entity`), endpoints, and imports (`FR-005`), plus Python AST analysis in `python-worker`.
- **Role-Isolated AI Pipeline:** Versioned prompt templates (`AI-001`), provider-neutral `LlmGateway` (`xAI` Grok default, plus optional `Gemini` and offline `Mock`), strict JSON schema validation, bounded context retrieval (`FR-007`), and physical isolation ensuring the Test Generator never sees the reference solution (`FR-032`).
- **Rigorous Validation Gates:** Automated checks for baseline-fail (`FR-040`), reference-pass (`FR-041`), regression-pass (`FR-042`), 3x determinism (`FR-033`), trivial-stub rejection (`FR-044`), pre-existing test protection (`FR-024`), and mutation testing (`FR-043`).
- **Challenge Packaging & Reproducibility:** Self-contained packages (`task.json`, `requirements.md`, `reference-solution.patch`, public/hidden tests, `validation-report.json`, `metadata.json`), full & verified public-only ZIP exports, `reproduce`, and `benchmark` modes.
- **Full CLI & Web Dashboard:** Picocli CLI (`ingest`, `analyze`, `generate`, `solve`, `test`, `validate`, `publish`, `run-all`, `benchmark`, `reproduce`) and React + TypeScript Dashboard.

## Architecture
- `orchestrator/` — Java 21 + Spring Boot 3.4 + Spring AI + Flyway + PostgreSQL/H2 + JGit + JavaParser + Picocli
- `python-worker/` — Python 3.12 + FastAPI worker (`/worker/v1/*`) for Python AST, pytest, similarity, and mutation
- `frontend/` — React 18 + TypeScript + Vite dashboard
- `sandbox/` — Pinned non-root read-only Docker images for Java 21/Maven and Python 3.12/pytest
- `fixtures/` — 3 Java/Spring Boot reference repos (`shop-service`, `library-service`, `task-tracker`), 1 Python repo (`py-calc-service`), and 5 malicious security test repos

## Quick Start
```bash
cp .env.example .env
docker compose up --build -d
```
- Dashboard: `http://localhost:3000`
- Orchestrator API & Health: `http://localhost:8080/actuator/health`
- OpenAPI Spec: `GET http://localhost:8080/api/v1/openapi.yaml`

## Documentation Index
- [Product Requirements & Gap Analysis](file:///D:/DevForge%20AI/docs/PRODUCT_REQUIREMENTS.md)
- [System Architecture](file:///D:/DevForge%20AI/docs/SYSTEM_ARCHITECTURE.md)
- [Architecture Decisions](file:///D:/DevForge%20AI/docs/ARCHITECTURE_DECISIONS.md)
- [Database Design](file:///D:/DevForge%20AI/docs/DATABASE_DESIGN.md)
- [API Specification](file:///D:/DevForge%20AI/docs/API_SPECIFICATION.yaml)
- [Security Architecture](file:///D:/DevForge%20AI/docs/SECURITY.md)
- [Threat Model](file:///D:/DevForge%20AI/docs/THREAT_MODEL.md)
- [Compliance Matrix](file:///D:/DevForge%20AI/docs/COMPLIANCE_MATRIX.md)
- [Testing Strategy](file:///D:/DevForge%20AI/docs/TESTING_STRATEGY.md)
- [Test & Evidence Report](file:///D:/DevForge%20AI/docs/TEST_REPORT.md)
- [Deployment Guide](file:///D:/DevForge%20AI/docs/DEPLOYMENT_GUIDE.md)
- [Environment Variables](file:///D:/DevForge%20AI/docs/ENVIRONMENT_VARIABLES.md)
- [Prompt Catalog](file:///D:/DevForge%20AI/docs/PROMPT_CATALOG.md)
- [Troubleshooting](file:///D:/DevForge%20AI/docs/TROUBLESHOOTING.md)
- [User Guide & Demo](file:///D:/DevForge%20AI/docs/USER_GUIDE_AND_DEMO.md)
