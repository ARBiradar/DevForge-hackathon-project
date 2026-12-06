# DevForge — Architecture Decision Records (ADRs)

## ADR-001: Java 21 + Spring Boot 3 Modular Monolith + Containerized Python Worker
- **Status:** Accepted (Addendum A)
- **Context:** Initial proposal suggested Python/FastAPI monolith; client Addendum A selected Java 21 + Spring Boot 3 + Spring AI as primary orchestrator with Python integrated as a specialized worker.
- **Decision:** Build `orchestrator` on Java 21 / Spring Boot 3.4.x / Spring AI 1.0.x (compiling cleanly on JDK 21+ including JDK 25 LTS with `--release 21`), and `python-worker` on Python 3.11+ / FastAPI. Communication uses versioned JSON over HTTP (`/worker/v1/*`).
- **Consequences:** Java pipelines succeed even if the Python worker is stopped (`ARC-002`). Contract tests validate schema compatibility (`ARC-003`).

## ADR-002: Language Adapter Interface (`LanguageAdapter`)
- **Status:** Accepted (`ARC-001`, `ARC-006`)
- **Decision:** Orchestrator interacts exclusively with `LanguageAdapter` (`detect`, `prepareDependencies`, `build`, `runTests`, `collectCoverage`, `runMutationTests`, `listCodeUnits`).
- **Consequences:** Adding Gradle, TypeScript, or Go in V1 requires only a new adapter bean without changing orchestrator logic.

## ADR-003: Provider-Neutral `LlmGateway` with Mock/Gemini/OpenAI Implementations
- **Status:** Accepted (`NFR-011`, `AI-008`, `AI-009`)
- **Decision:** Wrap Spring AI / HTTP model calls behind `LlmGateway` with explicit `devforge.ai.allowed-providers` allowlist, exponential backoff retry on 429/5xx, token & cost tracking, and a deterministic `mock` provider for CI and offline testing.
- **Consequences:** Zero external API keys required for automated CI integration tests; real Gemini/OpenAI models enabled via environment configuration only.

## ADR-004: Two-Stage Maven Sandbox (Controlled Prepare + Offline Execution)
- **Status:** Accepted (`SEC-002`, `SEC-013`, `SEC-015`)
- **Decision:** Separate dependency resolution (`mvn dependency:go-offline` with `pom.xml` hostile-plugin policy inspection and no test execution) from test/validation execution (`mvn -o test` with `--network=none`, `--read-only`, non-root user, resource caps).
- **Consequences:** Preserves strict no-network isolation during untrusted code & test execution while supporting Maven builds.

## ADR-005: Relational Metadata (PostgreSQL + Flyway) + Immutable Filesystem Artifact Store
- **Status:** Accepted (Section 11.2)
- **Decision:** Store structured metadata, run states, metrics, and validation summaries in PostgreSQL (H2 PostgreSQL-compatibility mode for embedded unit/integration tests) managed by Flyway, and store patches, test suites, logs, and exported challenge zips in a content-addressed/run-scoped artifact directory.
- **Consequences:** Clean relational queries for dashboard metrics (`FR-074`) and simple export/cleanup on repository deletion.

## ADR-006: Explicit `SandboxRunner` Abstraction with Hardened Docker Default
- **Status:** Accepted (`SEC-001`..`SEC-005`)
- **Decision:** Default runtime uses `DockerSandboxRunner` enforcing non-root UID, read-only rootfs, `--network=none`, CPU/memory/pids/timeout caps, and zero secret env injection. For environments lacking a Docker daemon (e.g., unit-test CI without DinD), a `ProcessSandboxRunner` mode is selectable only via explicit config and stamps `sandboxMode=LOCAL_PROCESS_UNCONTAINED` in validation metadata so container isolation guarantees are never falsified.
