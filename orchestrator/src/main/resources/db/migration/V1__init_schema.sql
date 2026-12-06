CREATE TABLE app_users (
    id UUID PRIMARY KEY,
    username VARCHAR(100) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(30) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE repositories (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    source_url VARCHAR(1000) NOT NULL,
    source_type VARCHAR(30) NOT NULL,
    commit_hash VARCHAR(64) NOT NULL,
    branch VARCHAR(120),
    local_clone_path VARCHAR(1000),
    language VARCHAR(40),
    framework VARCHAR(80),
    build_tool VARCHAR(40),
    runtime_version VARCHAR(40),
    license_spdx VARCHAR(80),
    license_warning BOOLEAN NOT NULL DEFAULT FALSE,
    size_bytes BIGINT NOT NULL DEFAULT 0,
    line_count INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(40) NOT NULL,
    rejection_reason TEXT,
    baseline_passed INTEGER NOT NULL DEFAULT 0,
    baseline_failed INTEGER NOT NULL DEFAULT 0,
    coverage_percent DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    code_map_json TEXT,
    analysis_json TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_repositories_status_created ON repositories (status, created_at DESC);

CREATE TABLE benchmark_suites (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    mode VARCHAR(40) NOT NULL,
    repeat_count INTEGER NOT NULL DEFAULT 1,
    total_runs INTEGER NOT NULL DEFAULT 0,
    total_generated INTEGER NOT NULL DEFAULT 0,
    total_published INTEGER NOT NULL DEFAULT 0,
    yield_rate DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    duplicate_rate DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    summary_json TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE pipeline_runs (
    id UUID PRIMARY KEY,
    repository_id UUID NOT NULL REFERENCES repositories(id) ON DELETE CASCADE,
    benchmark_suite_id UUID REFERENCES benchmark_suites(id) ON DELETE SET NULL,
    initiated_by VARCHAR(100) NOT NULL,
    status VARCHAR(40) NOT NULL,
    current_step VARCHAR(60) NOT NULL,
    llm_provider VARCHAR(40) NOT NULL,
    llm_model VARCHAR(100) NOT NULL,
    sandbox_mode VARCHAR(40) NOT NULL,
    sandbox_image_digest VARCHAR(200) NOT NULL,
    worker_schema_version VARCHAR(40),
    budget_cap_usd NUMERIC(10, 4) NOT NULL,
    total_cost_usd NUMERIC(10, 4) NOT NULL DEFAULT 0,
    requested_tasks INTEGER NOT NULL,
    config_json TEXT,
    logs_text TEXT,
    error_message TEXT,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_runs_repo_started ON pipeline_runs (repository_id, started_at DESC);

CREATE TABLE challenge_tasks (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES pipeline_runs(id) ON DELETE CASCADE,
    external_task_id VARCHAR(80) NOT NULL,
    task_type VARCHAR(40) NOT NULL,
    title VARCHAR(300) NOT NULL,
    description TEXT NOT NULL,
    requirements_json TEXT NOT NULL,
    acceptance_criteria_json TEXT NOT NULL,
    affected_files_json TEXT NOT NULL,
    hints_json TEXT,
    difficulty_label VARCHAR(30) NOT NULL,
    difficulty_score INTEGER NOT NULL DEFAULT 0,
    difficulty_components_json TEXT,
    quality_score DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    max_similarity_score DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    duplicate_of_task_id VARCHAR(80),
    state VARCHAR(40) NOT NULL,
    rejection_reason TEXT,
    prompt_version VARCHAR(80),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_run_external_task UNIQUE (run_id, external_task_id)
);

CREATE INDEX idx_tasks_run_state ON challenge_tasks (run_id, state);

CREATE TABLE solutions (
    id UUID PRIMARY KEY,
    task_id UUID NOT NULL UNIQUE REFERENCES challenge_tasks(id) ON DELETE CASCADE,
    patch_diff TEXT,
    attempts_used INTEGER NOT NULL DEFAULT 0,
    attempt_logs_json TEXT,
    lint_passed BOOLEAN NOT NULL DEFAULT FALSE,
    existing_tests_untouched BOOLEAN NOT NULL DEFAULT TRUE,
    passed BOOLEAN NOT NULL DEFAULT FALSE,
    prompt_version VARCHAR(80),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE test_suites (
    id UUID PRIMARY KEY,
    task_id UUID NOT NULL UNIQUE REFERENCES challenge_tasks(id) ON DELETE CASCADE,
    public_tests_json TEXT NOT NULL,
    hidden_tests_json TEXT NOT NULL,
    criteria_mapping_json TEXT NOT NULL,
    run_command VARCHAR(300) NOT NULL,
    determinism_runs INTEGER NOT NULL DEFAULT 0,
    deterministic BOOLEAN NOT NULL DEFAULT FALSE,
    prompt_version VARCHAR(80),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE validation_reports (
    id UUID PRIMARY KEY,
    task_id UUID NOT NULL REFERENCES challenge_tasks(id) ON DELETE CASCADE,
    baseline_failed BOOLEAN NOT NULL,
    reference_passed BOOLEAN NOT NULL,
    regression_passed BOOLEAN NOT NULL,
    deterministic_passed BOOLEAN NOT NULL,
    trivial_solution_failed BOOLEAN NOT NULL,
    mutation_score DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    mutation_passed BOOLEAN NOT NULL DEFAULT FALSE,
    overall_passed BOOLEAN NOT NULL,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    sandbox_mode VARCHAR(40) NOT NULL,
    sandbox_image_digest VARCHAR(200) NOT NULL,
    report_json TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE similarity_edges (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES pipeline_runs(id) ON DELETE CASCADE,
    task_a_id VARCHAR(80) NOT NULL,
    task_b_id VARCHAR(80) NOT NULL,
    cosine_score DOUBLE PRECISION NOT NULL,
    structural_score DOUBLE PRECISION NOT NULL,
    combined_score DOUBLE PRECISION NOT NULL,
    is_duplicate BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX idx_sim_run ON similarity_edges (run_id);

CREATE TABLE llm_call_logs (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES pipeline_runs(id) ON DELETE CASCADE,
    task_id UUID,
    agent_role VARCHAR(60) NOT NULL,
    prompt_version VARCHAR(80) NOT NULL,
    provider VARCHAR(40) NOT NULL,
    model VARCHAR(100) NOT NULL,
    prompt_tokens INTEGER NOT NULL,
    completion_tokens INTEGER NOT NULL,
    cost_usd NUMERIC(10, 6) NOT NULL,
    latency_ms BIGINT NOT NULL,
    context_chars INTEGER NOT NULL,
    success BOOLEAN NOT NULL,
    error_message TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE challenge_packages (
    id UUID PRIMARY KEY,
    task_id UUID NOT NULL UNIQUE REFERENCES challenge_tasks(id) ON DELETE CASCADE,
    package_dir VARCHAR(1000) NOT NULL,
    full_zip_path VARCHAR(1000) NOT NULL,
    public_zip_path VARCHAR(1000) NOT NULL,
    manifest_sha256 VARCHAR(128) NOT NULL,
    published_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE audit_events (
    id UUID PRIMARY KEY,
    actor VARCHAR(100) NOT NULL,
    action VARCHAR(80) NOT NULL,
    resource_type VARCHAR(80) NOT NULL,
    resource_id VARCHAR(120) NOT NULL,
    details_json TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
