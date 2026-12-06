DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'devforge_app') THEN
        CREATE ROLE devforge_app LOGIN PASSWORD 'devforge_app_secret_change_in_prod' NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT;
    END IF;
END
$$;

REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO devforge_app;

REVOKE ALL ON ALL TABLES IN SCHEMA public FROM devforge_app;
REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM devforge_app;

-- Default privileges for future Flyway migrations (e.g. V3 revoked_tokens) without TRUNCATE
ALTER DEFAULT PRIVILEGES FOR ROLE devforge IN SCHEMA public
    REVOKE ALL ON TABLES FROM PUBLIC;
ALTER DEFAULT PRIVILEGES FOR ROLE devforge IN SCHEMA public
    GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO devforge_app;
ALTER DEFAULT PRIVILEGES FOR ROLE devforge IN SCHEMA public
    GRANT USAGE, SELECT ON SEQUENCES TO devforge_app;

-- Existing tables (least privilege, no TRUNCATE anywhere)
GRANT SELECT, INSERT, UPDATE, DELETE ON
    app_users,
    repositories,
    benchmark_suites,
    pipeline_runs,
    challenge_tasks,
    solutions,
    test_suites,
    validation_reports,
    similarity_edges,
    llm_call_logs,
    challenge_packages
TO devforge_app;

-- Optional tables if V3 already migrated
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables WHERE table_schema = 'public' AND table_name = 'revoked_tokens') THEN
        EXECUTE 'GRANT SELECT, INSERT, UPDATE, DELETE ON revoked_tokens TO devforge_app';
        EXECUTE 'REVOKE TRUNCATE ON revoked_tokens FROM devforge_app';
    END IF;
END
$$;

GRANT SELECT ON flyway_schema_history TO devforge_app;

-- Audit immutability for runtime application role: append + read only
REVOKE UPDATE, DELETE, TRUNCATE ON audit_events FROM devforge_app;
GRANT SELECT, INSERT ON audit_events TO devforge_app;
