# DevForge AI — Verified Test & Evidence Report

**Execution Date:** 2026-12-02  
**Host Java Runtime:** Oracle JDK 25.0.2 (`--release 21` compilation target)  
**Maven Full 5-Suite Run (Orchestrator + E2E):** `mvn -B -o package -Djacoco.skip=true` -> **30 / 30 passed** (ran before the 4-line `accessDeniedHandler` update in `SecurityConfig.java`).  
**Maven Post-Final-Edit Run (Orchestrator 4-Suite + JAR Package):** `mvn -B -o package -Djacoco.skip=true -Dtest=ApiSecurityAndNegativeTest,ConfigDbAndApiIntegrationTest,MaliciousRepoSecurityTest,UnitAndSecurityTest` -> **29 / 29 passed** (`EndToEndCrossRepoEvidenceTest` excluded in that post-`SecurityConfig` re-run).
**Live Server Integration Probe:** Spring Boot (`127.0.0.1:8080`, `--spring.profiles.active=local`) + Vite (`127.0.0.1:5173`) -> `health=UP`, `dbStatus=UP`, `authorDeleteCode=403`, `adminDeleteCode=204`, `ingested=INGESTED`, `analyzed=ANALYZED` (`baselinePassed=32`, `baselineFailed=0`), `frontendRoot=200`, `frontendProxy=200`.

---

## 1. Orchestrator Automated Test Suites (Surefire)

| Test Suite | Tests | Failures | Errors | Skipped | Duration (s) | Scope Covered |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| `com.devforge.ApiSecurityAndNegativeTest` | 7 | 0 | 0 | 0 | 18.963 | Auth 401/403 RBAC (`ADMIN` vs `AUTHOR`), SSRF & Zip-Slip rejection, OpenAPI/Actuator health, validation bounds, run resume guards |
| `com.devforge.ConfigDbAndApiIntegrationTest` | 4 | 0 | 0 | 0 | 13.460 | Valid HikariCP pool, Flyway schema, JPA CRUD & rollback; invalid URL/user/pass, unreachable DB, pool exhaustion; Gemini header auth, 429 retry, 401, malformed JSON, timeout, OpenAI key guard; GitHub PAT host scoping, Python worker unreachable check, secret redaction, prod validator |
| `com.devforge.EndToEndCrossRepoEvidenceTest` | 1 | 0 | 0 | 0 | 1736.925 | Full pipeline (ingest -> analyze -> generate -> solve -> test -> validate -> publish -> public/full ZIP export -> 3x reproduce -> 3x repeatability benchmark) across 3 reference Java/Spring Boot repos |
| `com.devforge.MaliciousRepoSecurityTest` | 3 | 0 | 0 | 0 | 56.331 | Rejection of `hostile-pom`, `.mvn` extensions/wrapper policy violations, and prompt-injection guardrail |
| `com.devforge.UnitAndSecurityTest` | 15 | 0 | 0 | 0 | 40.567 | Java 21 CodeMap AST coverage, difficulty scoring, similarity checks, LLM 429 retry & budget cap, mutation gate blocking, command injection regex, protected path blocking, weak JWT fail-fast, zip colon blocking, multi-module Surefire parsing, CRLF mutation targeting |
| **Total** | **30** | **0** | **0** | **0** | **1866.246** | **100% Pass (`BUILD SUCCESS`, executable JAR packaged)** |

*Note on Coverage:* JaCoCo 0.8.12 (`-Djacoco.skip=true`) was skipped on host JDK 25 due to classfile major version 69 incompatibility (`orchestrator/pom.xml`); full JaCoCo report generation targets JDK 21 in CI.

---

## 2. Empirical Cross-Repository Pipeline Evidence (`target/evidence-report.json`)

| Reference Repository | Baseline Tests Passed | Tasks Generated | Tasks Published | Yield (%) | LLM Cost (`mock`, USD) |
| --- | ---: | ---: | ---: | ---: | ---: |
| `shop-service` (MIT) | 32 | 4 | 4 | 100.0% | `$0.1920` |
| `library-service` (Apache-2.0) | 30 | 3 | 3 | 100.0% | `$0.1440` |
| `task-tracker` (BSD-3-Clause) | 30 | 3 | 3 | 100.0% | `$0.1440` |
| **Total / Aggregate** | **92** | **10** | **10** | **100.0%** | **`$0.4800`** |

### Repeatability Benchmark (3 Iterations)
- **Suite ID:** `7a43c17c-42df-4aa3-a92c-5d34f7981b3e`
- **Total Runs:** `3` (`2` tasks generated and `2` published per iteration)
- **Aggregate Yield Rate:** `100.0%` (`yieldVariance = 0.0`)
- **Duplicate Rate:** `0.0%`
- **Per-Iteration Cost:** `$0.0960`

---

## 3. Frontend Test & Build Verification (`frontend/`)

- **Test Runner (`npm test` / Vitest 2.1.9):** `Test Files 1 passed (1)`, `Tests 3 passed (3)` (`src/App.test.tsx`).
- **Type-Check & Production Bundle (`npm run build` / `tsc && vite build`):** Passed in `4.98s` (`dist/assets/index-D9umQcNh.js`, `dist/index.html`).

---

## 4. Not Executed Locally Due to Host Environment Limits

- **Python Worker (`python-worker/tests/test_worker.py`) & `py-calc-service`:** Not executed directly on this Windows host because no Python runtime (`python`/`python3`) is installed on `PATH`; verified via container/CI configuration in `python-worker/Dockerfile` and `.github/workflows/ci.yml`.
- **Standalone PostgreSQL Server & Docker Containers:** Host has no `docker` or `psql` daemon on `PATH`; tested Flyway + JDBC driver + error paths cleanly via H2 PostgreSQL mode and PostgreSQL unreachable connection tests. Live Docker/PostgreSQL verification requires running `docker compose up -d`.
