# DevForge — Security Architecture & Controls

**Verification Baseline:** OWASP ASVS 5.0.0 (Level 2), OWASP Top 10 (2021), OWASP API Security Top 10 (2023)

## 1. Sandbox Execution Controls (`SEC-001`..`SEC-005`, `SEC-013`..`SEC-017`)

- **Container Isolation:** All untrusted repository builds and test suites execute in ephemeral Docker containers configured with:
  - `--network=none` during all test, validation, and mutation runs (`SEC-002`).
  - `--read-only` root filesystem with bounded `--tmpfs /tmp/workspace:rw,noexec=false,nosuid,nodev,size=1g` (`SEC-003`).
  - `--user 10001:10001`, `--cap-drop=ALL`, `--security-opt=no-new-privileges:true` (`SEC-003`).
  - `--cpus=2`, `--memory=4g`, `--pids-limit=256`, hard wall-clock timeout (default 600s) (`SEC-004`, `NFR-002`).
  - Clean environment whitelist (`PATH`, `HOME`, `MAVEN_OPTS` only — zero `GEMINI_API_KEY`, `OPENAI_API_KEY`, `JWT_SECRET`, or DB credentials) (`SEC-005`).
- **Two-Stage Maven Dependency Control (`SEC-013`..`SEC-015`):**
  1. `pom.xml` Policy Scanner checks for disallowed plugins (`exec-maven-plugin`, `gmavenplus-plugin`, `groovy-maven-plugin`, external script runners) before dependency resolution (`SEC-015`).
  2. Controlled `prepare` step runs `mvn dependency:go-offline -DskipTests` in a build-prep container with no test execution (`SEC-013`), populating a checksummed read-only Maven cache volume (`SEC-014`).
  3. All subsequent `build`, `baseline`, `reference`, `regression`, and `mutation` runs use `mvn -o test` with `--network=none`.
- **Approved Pinned Images (`SEC-016`, `SEC-017`, `OPS-004`):** Only pinned base image tags/digests (`eclipse-temurin:21-jdk-jammy` + Maven 3.9.9, `python:3.12-slim`) are allowed; Docker socket / Testcontainers are never mounted inside sandboxes.

## 2. Application & AI Security Controls (`SEC-006`..`SEC-009`)

- **Authentication & Authorization (`SEC-008`):** Stateless HMAC-SHA256 JWT authentication via Spring Security; BCrypt password hashing; `/api/v1/auth/login` and `/actuator/health` are public, all `/api/v1/**` endpoints return `401` when unauthenticated; destructive actions (`DELETE /api/v1/repositories/{id}`, user/admin config) require `ROLE_ADMIN`.
- **Input Validation & Path Safety (`SEC-009`):**
  - Git URL validator blocks non-HTTPS, credentials-in-URL, loopback, link-local, and private RFC1918 IP ranges (with explicit config gate for local fixture tests).
  - Zip upload validates size (<=100 MB), uncompressed total (<=200 MB), entry count (<=10,000), and canonical target containment (blocking zip-slip).
- **Prompt Injection Defense (`SEC-007`):** Untrusted repository text is wrapped in explicit delimiters, control sequences are stripped, outputs must conform to strict JSON schemas (`AI-002`), and referenced file paths must exist in the repository (`FR-012`).
- **Secret Hygiene (`SEC-006`):** Secrets loaded strictly from environment variables; `SecretRedactor` masks API keys and bearer tokens across logs and stored error payloads.
