ALTER TABLE repositories ADD COLUMN owner_username VARCHAR(100) NOT NULL DEFAULT 'admin';
CREATE INDEX idx_repositories_owner_created ON repositories (owner_username, created_at DESC);

ALTER TABLE benchmark_suites ADD COLUMN owner_username VARCHAR(100) NOT NULL DEFAULT 'admin';
CREATE INDEX idx_benchmarks_owner_created ON benchmark_suites (owner_username, created_at DESC);
