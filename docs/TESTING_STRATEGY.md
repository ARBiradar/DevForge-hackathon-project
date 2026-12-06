# DevForge — Testing Strategy

**Last Updated:** 2026-11-29

## 1. Testing Pyramid & Coverage Targets (`NFR-009`)
- **Orchestrator (Java 21 / Spring Boot 3):** JUnit 5 + Mockito + Spring Boot Test + MockMvc + JaCoCo (>=70% line/branch coverage target).
- **Python Worker (Python 3.11+ / FastAPI):** `pytest` + `httpx`/`TestClient` + `coverage.py` (>=70% coverage target).
- **Frontend (React + TypeScript):** Vitest + React Testing Library + TypeScript `tsc --noEmit` + production `vite build`.

## 2. Test Layers

1. **Unit Tests:**
   - JavaParser code-map extraction (`FR-005`), license detection (`SEC-011`), `pom.xml` hostile plugin scanner (`SEC-015`).
   - Git URL SSRF validator (`FR-001`, `SEC-009`), Zip-slip & zip-bomb guard (`FR-002`, `SEC-009`).
   - Algorithmic difficulty calculator (`FR-015`), rubric quality evaluator (`AI-007`), similarity cosine/Jaccard engine (`FR-050`, `FR-017`).
   - Prompt injection fencing (`SEC-007`), secret redaction (`SEC-006`), `LlmGateway` retry/backoff on 429 (`AI-008`), budget tracker (`NFR-007`).
   - Role isolation checks (`FR-032` — `TestGeneratorService` never receives patch), existing-test modification guard (`FR-024`), publish gate (`FR-045`), public-only export leak verifier (`FR-062`).
2. **Integration & API Tests:**
   - Full Spring Boot REST API tests via `MockMvc` against H2 (`MODE=PostgreSQL`) + Flyway migrations (`V1__init_schema.sql`).
   - Authentication & RBAC tests (`401` unauthenticated, `403` non-admin delete, JWT login flow).
   - End-to-end pipeline integration tests on real local fixture repositories (`shop-service`, `library-service`, `task-tracker`) and Python stretch fixture (`py-calc-service`) using deterministic `MockLlmGateway` + real Maven/JUnit execution!
   - Contract tests between Java `PythonWorkerAdapter` and Python Worker `/worker/v1/*` schemas (`ARC-003`).
3. **Security & Adversarial Tests (`SEC-001`..`SEC-017`):**
   - Malicious fixtures: `network-escape`, `fork-bomb`, `file-deletion`, `hostile-pom`, `prompt-injection`.
   - Negative API tests: invalid URLs, SSRF targets (`127.0.0.1`, `169.254.169.254`), zip-slip archives, oversized files, invalid state transitions, publish bypass attempts, duplicate submissions.
4. **End-to-End & Benchmark Verification (`Section 17`, `A9`):**
   - Execute full pipeline across all 3 Java/Spring Boot reference repositories (`shop-service`, `library-service`, `task-tracker`) generating >=9 validated challenge packages.
   - Verify `reproduce` reruns on stored packages produce identical pass/fail outcomes 3 consecutive times (`NFR-005`).
   - Verify `benchmark` multi-run repeatability and cross-repo yield/duplicate metrics.
   - Verify Java pipeline succeeds even with Python worker stopped (`ARC-002`, `A9`).
   - Verify React Dashboard live rendering and user workflows against running Spring Boot API.
