DO $$
DECLARE
    table_name TEXT;
BEGIN
    FOREACH table_name IN ARRAY ARRAY[
        'app_users', 'repositories', 'benchmark_suites', 'pipeline_runs',
        'challenge_tasks', 'solutions', 'test_suites', 'validation_reports',
        'similarity_edges', 'llm_call_logs', 'challenge_packages'
    ] LOOP
        IF to_regclass(format('public.%I', table_name)) IS NOT NULL THEN
            EXECUTE format(
                'GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE public.%I TO devforge_app',
                table_name
            );
        END IF;
    END LOOP;

    IF to_regclass('public.revoked_tokens') IS NOT NULL THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON revoked_tokens TO devforge_app;
        REVOKE TRUNCATE ON revoked_tokens FROM devforge_app;
    END IF;

    IF to_regclass('public.flyway_schema_history') IS NOT NULL THEN
        GRANT SELECT ON flyway_schema_history TO devforge_app;
    END IF;

    IF to_regclass('public.audit_events') IS NOT NULL THEN
        REVOKE UPDATE, DELETE, TRUNCATE ON audit_events FROM devforge_app;
        GRANT SELECT, INSERT ON audit_events TO devforge_app;
    END IF;
END
$$;
