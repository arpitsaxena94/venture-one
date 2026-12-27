-- Venture One: isolated ProjectHub engineering portfolio.
-- Apply once to the Venture One PostgreSQL database before deploying the sync endpoint.
CREATE TABLE IF NOT EXISTS venture_projecthub_projects (
    projecthub_project_id VARCHAR(120) PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    status VARCHAR(40) NOT NULL,
    progress INTEGER NOT NULL CHECK (progress BETWEEN 0 AND 100),
    github_url TEXT,
    payload JSONB NOT NULL,
    synced_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_venture_projecthub_projects_status
    ON venture_projecthub_projects(status);
