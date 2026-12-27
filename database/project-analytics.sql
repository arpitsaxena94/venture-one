ALTER TABLE venture_revenue_events
  ADD COLUMN IF NOT EXISTS revenue_stream VARCHAR(20) NOT NULL DEFAULT 'other';

CREATE TABLE IF NOT EXISTS venture_visitor_events (
  id BIGSERIAL PRIMARY KEY,
  source_app VARCHAR(120) NOT NULL,
  project_key VARCHAR(100) NOT NULL,
  event_id VARCHAR(200) NOT NULL,
  visitor_hash VARCHAR(64) NOT NULL,
  page_path VARCHAR(500) NOT NULL DEFAULT '/',
  referrer_host VARCHAR(180) NOT NULL DEFAULT '',
  occurred_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  CONSTRAINT uq_venture_visitor_source_event UNIQUE (source_app, event_id)
);

CREATE INDEX IF NOT EXISTS idx_venture_visitor_project_time
  ON venture_visitor_events (project_key, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_venture_visitor_project_hash_time
  ON venture_visitor_events (project_key, visitor_hash, occurred_at DESC);

-- Match the normalized project-key expression used by the per-project revenue query.
CREATE INDEX IF NOT EXISTS idx_venture_revenue_project_provider_stream_currency
  ON venture_revenue_events (
    (regexp_replace(lower(source_app), '[^a-z0-9]+', '-', 'g')),
    revenue_stream,
    provider,
    currency
  );
