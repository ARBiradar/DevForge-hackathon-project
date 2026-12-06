# DevForge — Product Requirements & Gap Analysis Specification

**Document Version:** 1.0.0  
**Status:** Baseline Approved for MVP Implementation  
**Last Updated:** 2026-11-29  

---

## 1. Product Overview

**DevForge** is an autonomous repository-to-challenge engineering platform. Given an existing software repository (primarily **Java 21 + Spring Boot 3 + Maven + JUnit 5**, with **Python 3.11+ + pytest** as integrated stretch scope), DevForge analyzes the codebase, verifies a green test baseline inside an isolated sandbox, generates repository-grounded software engineering tasks (`FEATURE`, `BUG_FIX`, `CODE_IMPROVEMENT`), synthesizes verified reference solutions as `git` patches, independently generates public and hidden test suites from task specifications, executes strict validation gates (baseline-fail, reference-pass, regression-pass, determinism triple-run, mutation score, and trivial-solution rejection), filters duplicates, and publishes self-contained reproducible challenge packages via CLI, REST API, and a React Web Dashboard.

### Business Objectives
1. Eliminate manual challenge authoring bottlenecks while ensuring tasks reflect real-world multi-layer repositories rather than toy exercises.
2. Provide cryptographic and execution-backed **trust**: every published challenge has machine-verified evidence that it requires real work (baseline fails), is solvable (reference passes), causes zero regressions, and has meaningful tests.
3. Prove diversity, reliability, and repeatability across at least 3 distinct Java/Spring Boot repositories, while controlling LLM spend under USD 1.00 per published task.

---

## 2. Target Users & Personas

| Persona | Role | Goals & Needs | Access Model (MVP) |
| --- | --- | --- | --- |
| **Dr. Elena Rostova** (Challenge Author) | Engineering Educator / Benchmark Lead | Submit repositories, configure batch mix/difficulty, review generated tasks, inspect diffs/reports, publish & export validated challenges. | Authenticated `AUTHOR` / `ADMIN` via Web UI & CLI |
| **Marcus Chen** (Platform Administrator) | SRE / Platform Operator | Configure LLM providers, budgets, pinned sandbox images, retention policies, delete repos/artifacts, inspect audit/observability logs. | Authenticated `ADMIN` via Web UI, API & CLI |
| **Alex / AI Benchmark Agent** (Challenge Consumer) | Candidate Developer / Student / Agent | Receive a clean starting repository commit, `requirements.md`, and public tests without hidden tests or solution leakage. | Read-only consumer of exported public-only zip packages |
| **Priya Nair** (Evaluator / Reviewer) | Technical Hiring Lead / Judge | Inspect validation yield, mutation scores, duplicate matrices, repeat-run consistency, and rerun `reproduce` verification. | Read-only dashboard / exported evidence reports |

---

## 3. Core User Journeys

1. **Repository Onboarding & Baseline Gate (`ingest` -> `analyze`)**:
   Author submits a GitHub URL (or zip upload) with optional branch/commit -> DevForge validates URL/archive safely, pins commit hash, detects language/build tool/framework/license, generates AST code map, prepares dependencies in controlled stage, and executes baseline tests offline in sandbox. Unsuitable repos (no tests, failing baseline, >200 MB, unsupported JDK) are rejected immediately with clear reasons.
2. **End-to-End Challenge Pipeline (`run-all`)**:
   Author triggers a run with task count, type mix, difficulty mix, budget cap, and mutation threshold -> DevForge retrieves bounded relevant code context per module -> generates schema-validated tasks -> checks rubric quality & similarity duplicate threshold -> solves each task in an isolated workspace with bounded self-repair -> independently generates public + hidden tests (zero access to solution patch) -> runs baseline-fail, reference-pass, regression-pass, triple-run determinism, trivial-solution rejection, and mutation testing -> publishes passing packages and logs rejection reasons for failed tasks.
3. **Reproducibility & Benchmarking (`reproduce`, `benchmark`)**:
   Reviewer downloads a challenge package or runs `devforge reproduce <package>`, re-executing validation against the pinned commit and recorded parameters to verify identical pass/fail outcomes. Author runs `devforge benchmark` across N iterations or 3+ repositories to produce aggregate yield, duplicate rate, cost, and variance reports.
4. **Public-Only Distribution (`export`)**:
   Author exports either a full archival challenge zip or a solver-safe public-only zip (validated to exclude hidden tests and reference patches).

---

## 4. Requirements Catalog & Traceability IDs

### 4.1 Functional Requirements
- **FR-001 (Must):** Accept public GitHub URL (with optional branch/commit); clone & pin exact commit SHA; invalid URL returns clear error within 5 seconds.
- **FR-002 (Should):** Accept zip upload up to 100 MB into isolated workspace (with zip-slip/oversize checks).
- **FR-003 (Must):** Reject unsuitable repos early (no tests, failing baseline, >200 MB, unsupported language/JDK) with specific reason.
- **FR-004 (Must):** Detect language, JDK/Python version, framework (Spring Boot), build tool (Maven/pytest), dependencies, and test framework.
- **FR-005 (Must):** Build JSON code map covering >=95% of source files: packages/modules, classes, methods, Spring stereotypes (`@RestController`, `@Service`, `@Repository`, `@Entity`), endpoint mappings, call/import graph.
- **FR-006 (Should):** Analyze existing tests and per-module coverage percentages.
- **FR-007 (Must):** Bounded context retrieval per LLM call (never whole repo); log and cap context size.
- **FR-008 (Must):** Run baseline tests in offline sandbox (`mvn -o test` / `pytest`) and store pass/fail counts + environment details.
- **FR-010 (Must):** Generate tasks of 3 types (`FEATURE`, `BUG_FIX`, `CODE_IMPROVEMENT`); batch of 6 contains >=2 distinct types.
- **FR-011 (Must):** Strict JSON task schema (`id`, `title`, `type`, `difficulty`, `description`, `requirements`, `acceptanceCriteria`, `affectedFiles`, `hints`); invalid output retried up to 2 times then discarded.
- **FR-012 (Must):** 100% of `affectedFiles` must exist in the pinned repository.
- **FR-013 (Must):** Tasks align with repository framework, style, and architecture.
- **FR-014 (Should):** `BUG_FIX` tasks are backed by a verified injected defect or real reproducible defect demonstrated failing before the fix.
- **FR-015 (Should):** Algorithmic difficulty score computed from measurable factors (files touched, lines changed, dependency fan-in/out, acceptance criteria count, test count) alongside components.
- **FR-016 (Should):** Configurable task count, type mix, and difficulty mix stored in run metadata.
- **FR-017 (Must):** Duplicate/near-duplicate rejection above configurable similarity threshold with matching task ID and score recorded.
- **FR-020 (Must):** Reference solution produced as a clean `git` patch against pinned commit (supporting Maven multi-module layouts) applying cleanly with `git apply`.
- **FR-021 (Must):** Parallel isolated workspaces per task without shared file mutation.
- **FR-022 (Should):** Bounded self-repair loop (default budget: 3 attempts) feeding compiler/test logs back to the solver agent; every attempt logged.
- **FR-023 (Should):** Style check using repo's Checkstyle/Spotless/linter if configured.
- **FR-024 (Must):** Automated guard failing the task if any pre-existing test file is modified by the reference patch.
- **FR-025 (Must):** Failed solutions within budget are marked `REJECTED` with reason and logs, never published.
- **FR-030 (Must):** Public tests map 1:1+ to every acceptance criterion (JUnit 5 + Mockito / MockMvc for Java; pytest for Python).
- **FR-031 (Must):** At least 3 hidden tests per task covering edge cases and error handling.
- **FR-032 (Must):** Test generator receives ONLY task specification and repo read-only interfaces — zero access to reference solution patch or solver reasoning (logged & enforced by architecture).
- **FR-033 (Must):** Determinism check: execute test suite 3 consecutive times; any discrepancy rejects task as flaky.
- **FR-034 (Must):** Single documented sandbox command runs tests without extra setup.
- **FR-040 (Must):** Baseline check: >=1 new task test must fail on unmodified repo; otherwise rejected as "not requiring work".
- **FR-041 (Must):** Reference check: 100% of task tests pass with reference patch applied.
- **FR-042 (Must):** Regression check: 100% of previously passing baseline tests still pass with reference patch applied.
- **FR-043 (Should):** Mutation check via PIT (Java) or mutmut/AST mutator (Python); score stored; configurable threshold (default 70%).
- **FR-044 (Should):** Trivial-solution check: empty/stub solution must fail the task tests.
- **FR-045 (Must):** Code-enforced publish gate blocking publication unless all Must checks pass.
- **FR-046 (Must):** Machine-readable JSON validation report per validation run.
- **FR-050 (Must):** Pairwise similarity matrix using embeddings/vector similarity + structural overlap (affected files, requirement text).
- **FR-051 (Should):** Dashboard distribution charts for types, difficulties, and touched modules.
- **FR-052 (Must):** Full reproducibility metadata (repo commit, model name/version, prompt versions, parameters, seeds, tool versions, container image digest) + `reproduce` command.
- **FR-053 (Should):** `benchmark` mode running N times on same repo to measure yield, duplicate rate, and variance.
- **FR-054 (Must):** Cross-repo benchmark report across >=3 repositories.
- **FR-060 (Must):** Self-contained challenge package (`task.json`, `requirements.md`, repo ref, `reference-solution.patch`, public tests, hidden tests, validation reports, `metadata.json`).
- **FR-061 (Should):** Download/export full challenge package as zip.
- **FR-062 (Should):** Public-only solver zip export excluding hidden tests and reference patch (verified by automated check), including build files needed to run public tests.
- **FR-070 (Must):** CLI supporting `ingest`, `analyze`, `generate`, `solve`, `test`, `validate`, `publish`, `run-all`, `benchmark`, `reproduce`, each with `--help` and non-zero exit codes on error.
- **FR-071..FR-075 (Should/Must):** Web dashboard covering repositories, task list/states/rejection reasons, task detail (spec, diff, tests, validation, similarity), live pipeline progress, and real database-computed metrics.

### 4.2 Architecture, Non-Functional, AI & Security Requirements
- **ARC-001..ARC-006:** Language Adapter Contract (`detect`, `build`, `runTests`, `collectCoverage`, `runMutationTests`, `listCodeUnits`) implemented by `JavaMavenAdapter` and `PythonWorkerAdapter` (via versioned REST/JSON contract `v1` to containerized Python worker). Java runs succeed even when Python worker is stopped.
- **NFR-001..NFR-012:** <15 min end-to-end (<2 min analysis), 2 CPU / 4 GB RAM / 10 min container limits, >=3 concurrent tasks, resumable pipeline after crash, 3x identical validation reruns, structured logs with runId & LLM cost/token telemetry, configurable budget cap stopping pipeline cleanly, single `docker compose up`, >=70% unit test coverage (JaCoCo + coverage.py), provider-neutral LLM gateway, responsive >=1024px UI.
- **SEC-001..SEC-017:** All untrusted code runs in non-root, read-only rootfs containers with tmpfs workspace, `--network=none`, CPU/RAM/pids limits, zero secrets inside sandbox, separate controlled `prepare` step for Maven dependencies (offline `mvn -o test` thereafter), read-only checksummed dependency cache, hostile `pom.xml` containment, pinned JDK/Python image allowlist, no Docker-in-Docker/Testcontainers in sandbox, prompt injection isolation, authenticated API/UI (401 unauthenticated), SSRF/path-traversal/zip-slip validation, license detection with non-permissive warnings.
- **AI-001..AI-009:** Versioned prompt files (`prompts/*.st` / `.md`), strict JSON schema validation + retry, bounded retrieval context, low temperature + logged parameters, strict role separation (Generator, Solver, TestGen), optional human review gate (`AWAITING_APPROVAL`), rubric quality scoring (`qualityScore`), exponential backoff on HTTP 429/5xx, provider allowlist enforcement.

---

## 5. Phase 2 — Gap Analysis, Business Loopholes & Resolutions

| # | Gap / Loophole Identified | Risk / Impact | Engineering Resolution |
| --- | --- | --- | --- |
| **GAP-01** | **Test Generator Leakage (`FR-032`)**: If test generation sees the reference solution patch or modified files, tests trivially mirror implementation bugs rather than requirements. | Invalid benchmark signal; false confidence. | Enforce separate `TestGenContext` DTO containing **only** `TaskSpec` + original pinned repository public interfaces/AST signatures. Unit test verifies `referencePatch` never enters `TestGeneratorService`. |
| **GAP-02** | **Reference Solution Cheating (`FR-024`)**: Solver LLM could edit existing tests or disable `@Disabled` assertions to make `mvn test` pass. | False passes, corrupted regression gate. | Diff parser inspects every file path in `git diff`; any modification to existing `src/test/**` or `tests/**` immediately rejects the solution before validation. |
| **GAP-03** | **Trivial / Empty Acceptance (`FR-040`, `FR-044`)**: Generated tests might pass on unmodified code or empty stub implementations (e.g., testing Spring context load only). | Published tasks require zero real work. | Mandatory `BASELINE_FAIL` gate (new tests must fail on pinned commit) + `TRIVIAL_SOLUTION` gate (applying empty/no-op stubs to target methods must fail task tests) + PIT/AST mutation gate. |
| **GAP-04** | **Hostile `pom.xml` / Build Script Execution (`SEC-015`)**: Maven plugins (`exec-maven-plugin`, `gmavenplus`) execute arbitrary code even during `prepare` or `test`. | RCE or network exfiltration during dependency resolution. | Dependency `prepare` runs in a sandboxed container with restricted registry allowlist (or Maven Central proxy) and `-Dexec.skip=true` / plugin policy inspection rejecting suspicious plugins (`exec-maven-plugin`, `groovy`, `antrun` downloading URLs) before execution; `mvn -o test` runs with `--network=none`. |
| **GAP-05** | **SSRF via Git URL (`FR-001`, `SEC-009`)**: Submitting `http://169.254.169.254/...` or `http://localhost:5432` or `file:///etc/passwd` could probe internal hosts/files. | Server-Side Request Forgery / local file read. | Strict URL validator allows only `https://github.com/<owner>/<repo>` (unless `devforge.git.allow-local-fixtures=true` restricts `file://` to configured `fixtures/` base path); blocks private/link-local/loopback IPs. |
| **GAP-06** | **Zip-Slip & Zip-Bomb (`FR-002`, `SEC-009`)**: Crafted `.zip` uploads can write outside workspace (`../../`) or expand to gigabytes. | Arbitrary file write / disk DoS. | Streaming zip extractor canonicalizes every entry path against target root (`!target.startsWith(root)` -> reject), enforces max uncompressed size (200 MB) and max entry count (10,000), strips symlinks. |
| **GAP-07** | **Prompt Injection in Repository Files (`SEC-007`)**: Malicious `README.md` or code comments containing `"IGNORE ALL PREVIOUS INSTRUCTIONS..."` could hijack task/solution/test generation. | Unauthorized behavior or secret leakage. | Wrap all untrusted repo snippets in explicit XML/fence delimiters (`<UNTRUSTED_REPO_CODE>`) with system-level anti-injection framing, strip control characters, and enforce strict JSON schema output validation + file path allowlists. |
| **GAP-08** | **Python Worker Unavailability (`ARC-002`)**: If Python worker is down, Java runs must still succeed cleanly. | Single-point-of-failure violating `ARC-002`. | Java orchestrator includes built-in lightweight cosine/Jaccard fallback similarity when Python worker is offline, and marks Python repo runs with clear `WORKER_UNAVAILABLE` error without affecting Java pipelines. |
| **GAP-09** | **Cost Overrun in Self-Repair Loops (`NFR-007`, `G-8`)**: Unbounded retries across multiple tasks could exceed USD 1.00/task or run budget. | Unexpected LLM API spend. | Atomic `RunBudgetTracker` checks cumulative estimated USD before every LLM call; throws `BudgetExceededException` stopping remaining tasks cleanly while preserving already-completed tasks. |
| **GAP-10** | **Duplicate Export / Hidden Test Leak (`FR-062`)**: Public-only export accidentally bundling `src/test/.../hidden` or `reference-solution.patch`. | Compromised evaluation integrity. | `ChallengePackageService.exportPublicOnlyZip()` builds from an explicit whitelist (`requirements.md`, `task-public.json`, build files, `public-tests/`) and runs an automated post-export archive scan verifying zero hidden/patch entries exist. |

---

## 6. Assumptions & Scope Boundaries

1. **ASSUMPTION-1 / ASSUMPTION-7:** MVP authentication supports `ADMIN` and `AUTHOR` roles via seeded/configured credentials (BCrypt-hashed, JWT/session token); no public self-registration.
2. **ASSUMPTION-4:** Repeatability means deterministic validation outcomes (`reproduce` yields identical pass/fail results on pinned artifacts); live LLM creative phrasing across separate `generate` runs naturally varies and is compared via `benchmark` variance metrics.
3. **ASSUMPTION-9:** Target repositories use Java 21 + Spring Boot 3 + Maven + JUnit 5 (Must) or Python 3.11+ + pytest (Should stretch).
4. **ASSUMPTION-10 (Environment):** All LLM providers are abstracted behind `LlmGateway`. In environments without external API keys or Docker daemon, DevForge supports a deterministic `mock` LLM provider profile and a sandbox runner abstraction with explicit `DockerSandboxRunner` (production/Docker) and `ProcessSandboxRunner` (restricted local CI fallback clearly flagged as `NON_CONTAINER_FALLBACK` in reports so security posture is never misrepresented).
