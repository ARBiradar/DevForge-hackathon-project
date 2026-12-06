# DevForge — Database Design

**Engine:** PostgreSQL 16 (Production / Docker Compose); H2 `MODE=PostgreSQL` for isolated integration test suite  
**Migration Tool:** Flyway (`orchestrator/src/main/resources/db/migration/`)

---

## 1. Entity-Relationship Diagram

```mermaid
erDiagram
    app_users ||--o{ pipeline_runs : initiates
    repositories ||--o{ pipeline_runs : has
    pipeline_runs ||--o{ challenge_tasks : produces
    pipeline_runs ||--o{ llm_call_logs : records
    pipeline_runs ||--o{ similarity_edges : measures
    challenge_tasks ||--o| solutions : has
    challenge_tasks ||--o| test_suites : has
    challenge_tasks ||--o{ validation_reports : evaluated_by
    challenge_tasks ||--o| challenge_packages : published_as
    benchmark_suites ||--o{ pipeline_runs : aggregates

    repositories {
        uuid id PK
        varchar name
        varchar source_url
        varchar source_type
        varchar commit_hash
        varchar branch
        varchar language
        varchar framework
        varchar build_tool
        varchar jdk_or_runtime_version
        varchar license_spdx
        boolean license_warning
        bigint size_bytes
        integer line_count
        varchar status
        text rejection_reason
        integer baseline_passed
        integer baseline_failed
        text code_map_json
        text analysis_json
        timestamp created_at
    }

    pipeline_runs {
        uuid id PK
        uuid repository_id FK
        uuid benchmark_suite_id FK
        varchar initiated_by
        varchar status
        varchar current_step
        varchar llm_provider
        varchar llm_model
        varchar sandbox_image_digest
        varchar worker_schema_version
        decimal budget_cap_usd
        decimal total_cost_usd
        integer requested_tasks
        text config_json
        text error_message
        timestamp started_at
        timestamp completed_at
    }

    challenge_tasks {
        uuid id PK
        uuid run_id FK
        varchar external_task_id
        varchar task_type
        varchar title
        text description
        text requirements_json
        text acceptance_criteria_json
        text affected_files_json
        text hints_json
        varchar difficulty_label
        integer difficulty_score
        text difficulty_components_json
        decimal quality_score
        decimal max_similarity_score
        varchar duplicate_of_task_id
        varchar state
        text rejection_reason
        timestamp created_at
    }
```

---

## 2. Core Tables, Constraints & Indexes

1. **`app_users`**: `id` (UUID PK), `username` (UNIQUE), `password_hash` (BCrypt), `role` (`ADMIN` | `AUTHOR`), `enabled`, `created_at`.
2. **`repositories`**: Tracks source URL/zip origin, pinned `commit_hash`, detected `language`, `framework`, `build_tool`, `jdk_or_runtime_version`, `license_spdx`, `license_warning`, `size_bytes`, `line_count`, `status` (`INGESTED`, `ANALYZED`, `REJECTED`), `rejection_reason`, baseline pass/fail counts, `code_map_json`, `analysis_json`. Indexed on `(status, created_at)` and `(source_url, commit_hash)`.
3. **`benchmark_suites`**: Groups repeated runs (`NFR-005` / `FR-053`) or cross-repo benchmarks (`FR-054`) with summary statistics (`yield_rate`, `duplicate_rate`, `variance_json`).
4. **`pipeline_runs`**: Tracks configuration, `llm_provider`, `llm_model`, `sandbox_image_digest`, `worker_schema_version`, `budget_cap_usd`, `total_cost_usd`, `current_step` for crash resumption (`NFR-004`), `status`. Indexed on `(repository_id, started_at)`.
5. **`challenge_tasks`**: Stores full task schema (`FR-011`), algorithmic `difficulty_score` & components (`FR-015`), rubric `quality_score` (`AI-007`), `max_similarity_score`, `duplicate_of_task_id`, `state` (`GENERATED`, `AWAITING_APPROVAL`, `SOLVING`, `TESTING`, `VALIDATING`, `PUBLISHED`, `REJECTED`), `rejection_reason`. Unique constraint on `(run_id, external_task_id)`.
6. **`solutions`**: 1:1 with `challenge_tasks` (`task_id` UNIQUE FK), `patch_diff`, `attempts_used`, `attempt_logs_json`, `lint_passed`, `existing_tests_untouched`, `passed`.
7. **`test_suites`**: 1:1 with `challenge_tasks` (`task_id` UNIQUE FK), `public_tests_json`, `hidden_tests_json`, `criteria_mapping_json`, `determinism_runs`, `deterministic`, `prompt_version`.
8. **`validation_reports`**: 1:N with `challenge_tasks` (supports `reproduce` reruns), recording `baseline_failed`, `reference_passed`, `regression_passed`, `deterministic_passed`, `trivial_solution_failed`, `mutation_score`, `mutation_passed`, `overall_passed`, `duration_ms`, `sandbox_mode`, `sandbox_image_digest`, `report_json`.
9. **`similarity_edges`**: Pairwise similarity scores (`cosine_score`, `structural_score`, `combined_score`, `is_duplicate`) indexed on `(run_id, task_a_id, task_b_id)`.
10. **`llm_call_logs`**: Per-call audit trail (`run_id`, `task_id`, `role`, `prompt_version`, `provider`, `model`, `prompt_tokens`, `completion_tokens`, `cost_usd`, `latency_ms`, `context_chars`, `success`, `error_message`, `created_at`).
11. **`challenge_packages`**: `id`, `task_id` (UNIQUE FK), `package_dir`, `full_zip_path`, `public_zip_path`, `manifest_sha256`, `published_at`.
12. **`audit_events`**: Append-only audit log (`actor`, `action`, `resource_type`, `resource_id`, `details_json`, `created_at`) supporting `SEC-012` and admin deletion traceability.

---

## 3. Transaction Boundaries & Data Integrity

- **Run Budget Atomicity:** `RunBudgetService` uses pessimistic/transactional cost increment (`UPDATE pipeline_runs SET total_cost_usd = total_cost_usd + ? WHERE id = ? AND total_cost_usd + ? <= budget_cap_usd`) or synchronized transactional guard so parallel worker threads (`NFR-003`) cannot bypass `budget_cap_usd`.
- **Cascading Admin Deletion:** Deleting a repository executes within a single `@Transactional` service method removing child packages, reports, tests, solutions, tasks, runs, logs, and filesystem workspace/artifacts cleanly.
- **Publish Gate Integrity (`FR-045`):** `ChallengePackageService.publishTask()` verifies the latest `ValidationReport` has `overallPassed = true` and `baselineFailed && referencePassed && regressionPassed && deterministicPassed` inside the transaction before transitioning `challenge_tasks.state = PUBLISHED`.
- **Retention & Backup:** Sandbox containers use ephemeral `tmpfs` deleted on exit; raw logs are tagged with timestamps for 30-day pruning; database backups use `pg_dump` + artifact tarball scripts documented in `DEPLOYMENT_GUIDE.md`.
