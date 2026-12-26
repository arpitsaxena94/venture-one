CREATE TABLE IF NOT EXISTS venture_one_state (
  state_key VARCHAR(80) PRIMARY KEY,
  payload TEXT NOT NULL,
  updated_at TIMESTAMP(6)
);
