# DevForge — User Guide & 10-Minute Demo Script

## Quick Walkthrough (`NFR-010`, `D-7`)

### 1. Start the Platform
```bash
cp .env.example .env
docker compose up --build -d
```
Wait for `http://localhost:8080/actuator/health` to return `{"status":"UP"}` and open `http://localhost:3000`.

### 2. Sign In (Minute 1)
Log in at `http://localhost:3000` with `admin` / `<DEVFORGE_ADMIN_PASSWORD>` (or via `POST /api/v1/auth/login`).

### 3. Ingest & Analyze a Reference Repository (Minutes 2–3)
Submit a public GitHub Java/Spring Boot Maven repository (or `../fixtures/reference-repos/shop-service`) on the **Repositories** tab.
DevForge pins the commit SHA, inspects the license (`SEC-011`), runs `PomPolicyScanner` (`SEC-015`), builds the JavaParser code map (`FR-005`), and executes baseline tests offline (`mvn -o test`).

### 4. Run the End-to-End Challenge Pipeline (Minutes 4–7)
Switch to **Runs & Progress**, choose task count (`4`), budget cap (`$5.00`), mutation threshold (`70%`), and click **Start Pipeline Run**.
Watch live step progress and collapsible logs as DevForge:
1. Generates grounded `FEATURE`, `BUG_FIX`, and `CODE_IMPROVEMENT` tasks.
2. Filters near-duplicates using TF-IDF cosine + structural overlap.
3. Synthesizes reference patches in isolated workspaces (`FR-021`).
4. Independently generates public + hidden tests (`FR-032`).
5. Runs baseline-fail, reference-pass, regression-pass, 3x determinism, trivial-stub rejection, and mutation gates (`FR-040`..`FR-044`).

### 5. Inspect, Reproduce & Export (Minutes 8–10)
- Open **Challenges** -> click **View Detail** on a `PUBLISHED` task to inspect the syntax-highlighted diff, validation report, and tests.
- Click **Reproduce** to re-verify pass/fail deterministically (`FR-052`).
- Download **Public ZIP** (for solvers — verified free of hidden tests and patches `FR-062`) or **Full ZIP** (`FR-061`).
- Open **Metrics & Benchmarks** to inspect real yield, mutation score, duplicate rate, and cost per published task.

### CLI Equivalent
```bash
java -jar orchestrator/target/devforge-orchestrator-1.0.0.jar run-all --url https://github.com/org/repo --count 4 --budget 5.00
java -jar orchestrator/target/devforge-orchestrator-1.0.0.jar reproduce --task-id <UUID>
```
