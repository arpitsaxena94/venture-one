CREATE DATABASE IF NOT EXISTS venture_one
 CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE venture_one;

CREATE TABLE IF NOT EXISTS venture_one_state (
  state_key VARCHAR(80) PRIMARY KEY,
  payload LONGTEXT NOT NULL,
  updated_at DATETIME(6)
);

-- The app stores all workspace collections in the JSON payload:
-- startups, transactions, tasks, leads, members, items, campaigns, documents, socialAccounts, integrations.
-- Spring Boot/Hibernate also creates this table automatically (ddl-auto=update).
