# DevForge — System Architecture

**Document Version:** 1.0.0  
**Last Updated:** 2026-11-29  

---

## 1. Architectural Overview

Per **Addendum A**, DevForge uses a **Modular Monolith** in **Java 21 + Spring Boot 3 + Spring AI** paired with a **containerized Python 3.11+ FastAPI Worker** for Python-specific AST/pytest/similarity operations and a **Docker Sandbox Runner** for untrusted code execution.

```mermaid
flowchart LR
    UI["React + TypeScript Dashboard"] -->|REST / JSON + JWT| API["Spring Boot 3 Orchestrator & API"]
    CLI["DevForge CLI (Picocli / Subcommands)"] -->|In-Process Services| ORCH["Pipeline Orchestrator"]
    API --> ORCH
    ORCH --> GW["LlmGateway (Spring AI: Gemini / OpenAI / Mock)"]
    ORCH --> JGIT["Git & Ingestion Service (JGit)"]
    ORCH --> REG["LanguageAdapterRegistry"]
    REG --> JAVA["JavaMavenAdapter (JavaParser + Maven + PIT)"]
    REG --> PY["PythonWorkerAdapter (REST v1 Client)"]
    PY -->|HTTP/JSON v1| PYSVC["Python Worker (FastAPI + tree-sitter + pytest + sklearn)"]
    JAVA --> SB["SandboxRunner (Docker non-root / no-net)"]
    PYSVC --> SB
    ORCH --> DB["PostgreSQL (Flyway) / Artifact Store"]
```

---

## 2. Logical Components & Module Boundaries

1. **API & Security Layer (`com.devforge.api`, `com.devforge.security`)**
   - JWT / Spring Security authentication (`ADMIN`, `AUTHOR`), deny-by-default endpoints (`/api/v1/auth/**` + `/actuator/health` + OpenAPI permitted; everything else requires authentication, returning `401`).
   - Input validators for Git URLs (SSRF prevention), zip uploads (zip-slip & size caps), and run configurations.
2. **Pipeline Orchestrator (`com.devforge.pipeline`)**
   - Manages `PipelineRun` lifecycle (`PENDING` -> `INGESTING` -> `ANALYZING` -> `GENERATING` -> `SOLVING` -> `TESTING` -> `VALIDATING` -> `COMPLETED` / `BUDGET_STOPPED` / `FAILED`).
   - Supports step-level resume after crash (`NFR-004`), parallel task processing (`NFR-003`) with per-task isolated workspaces (`FR-021`), and atomic budget enforcement (`NFR-007`).
3. **Language Adapter Contract (`com.devforge.adapter`)**
   - `LanguageAdapter` interface (`ARC-001`) exposing `supports`, `detect`, `prepareDependencies`, `build`, `runTests`, `collectCoverage`, `runMutationTests`, `listCodeUnits`.
   - `JavaMavenAdapter` handles Java 21 + Spring Boot 3 + Maven + JavaParser + JaCoCo + PIT.
   - `PythonWorkerAdapter` delegates to the containerized Python FastAPI worker via versioned REST API `/worker/v1/...` (`ARC-002`..`ARC-005`). Java workflows never depend on the Python worker being online.
4. **AI & Agent Role Isolation (`com.devforge.ai`)**
   - Single `LlmGateway` (`NFR-011`, `INT-002`) with versioned prompt templates (`AI-001`), exponential backoff on `429`/`5xx` (`AI-008`), token/USD cost logging (`NFR-006`), prompt injection fencing (`SEC-007`), and strict JSON schema parsing with bounded retries (`AI-002`).
   - Three isolated agent services (`AI-005`, `FR-032`):
     - `TaskGeneratorService` (sees code map + bounded retrieval context)
     - `SolutionAgentService` (sees task spec + isolated workspace + compiler/test logs during self-repair)
     - `TestGeneratorService` (sees **only** task spec + pinned repo public signatures — **never** the reference solution patch)
5. **Validation, Similarity & Packaging (`com.devforge.validation`, `com.devforge.similarity`, `com.devforge.packaging`)**
   - Sequential validation gates (`FR-040`..`FR-046`):
     1. Existing test modification guard (`FR-024`)
     2. Baseline-fail check (`FR-040`)
     3. Reference-pass check (`FR-041`)
     4. Regression-pass check (`FR-042`)
     5. Determinism 3x check (`FR-033`)
     6. Trivial-solution rejection check (`FR-044`)
     7. Mutation check via PIT / AST mutator (`FR-043`)
   - Code-enforced publish gate (`FR-045`) blocks publication if any `MUST` gate fails.
   - Similarity engine computes pairwise cosine + Jaccard structural overlap (`FR-050`) and rejects duplicates (`FR-017`).
   - Packaging service writes immutable challenge bundles (`FR-060`), full zips (`FR-061`), and verified public-only solver zips (`FR-062`).
6. **Sandbox Execution (`com.devforge.sandbox`)**
   - `DockerSandboxRunner` executes untrusted repo commands with: `--network=none`, `--read-only`, `--user 10001:10001`, `--cap-drop=ALL`, `--security-opt=no-new-privileges`, `--cpus=2`, `--memory=4g`, `--pids-limit=256`, ephemeral `tmpfs` workspace, read-only checksummed Maven dependency cache mount, and strict wall-clock timeout (10 minutes).
   - Controlled `prepare` phase runs `mvn dependency:go-offline` in a separate build-prep container with no test execution (`SEC-013`, `SEC-015`) after `pom.xml` plugin policy inspection.
7. **CLI (`com.devforge.cli`)**
   - Picocli command suite (`ingest`, `analyze`, `generate`, `solve`, `test`, `validate`, `publish`, `run-all`, `benchmark`, `reproduce`) sharing the exact same Spring services as the REST API (`FR-070`).

---

## 3. Architectural Trade-off Commentary (Client Section 12.3 & Section 24)

1. **Microservices vs. Modular Monolith:** A modular monolith with one specialized Python worker delivers clean separation of concerns without distributed transaction complexity, network serialization overhead per pipeline step, or multi-repo CI drift. Only the Python runtime is separated into its own container because `tree-sitter` and `pytest` belong naturally in Python.
2. **Docker vs. Hosted Sandbox Service:** Self-hosted hardened Docker containers (`--network=none`, `--read-only`, `--cap-drop=ALL`, `pids-limit`, `tmpfs`) keep per-run infrastructure costs near zero (meeting the <\$100/month target), work identically offline and locally via `docker compose up`, and avoid vendor lock-in. The `SandboxRunner` interface leaves a clean seam for gVisor/Firecracker/hosted sandboxes in V1.
3. **Custom Bounded Agent Loop vs. Heavy Agent Framework:** Using Spring AI's `ChatClient` + structured output mapping inside an explicit deterministic state machine (`SolutionAgentService`) gives us strict retry budgets (`FR-022`), per-call cost caps (`NFR-007`), prompt-version auditability (`AI-001`), and guaranteed role isolation (`FR-032`) without opaque framework loops.
4. **Test Independence Guarantee (`FR-032`):** `TestGeneratorService` takes a `TestGenRequest(TaskSpec, CodeMap, ReadOnlyPublicSignatures)` object that physically contains no `Solution` or `patch` field, and runs before or independently of solution artifacts in its own prompt context.
