# ProjectHub → Venture One portfolio sync

This integration imports engineering portfolio metadata only. It does not write to
venture_one_state, revenue events, payments, expenses, customers, or profit metrics.

## Setup
1. Apply database/projecthub-sync.sql to the Venture One PostgreSQL database.
2. Configure PROJECTHUB_SYNC_API_KEY in the Venture One runtime with a random
   secret of at least 32 characters. Never commit the secret.
3. Deploy the Venture One service.

## Request
POST /api/integrations/projecthub/sync
Header: X-ProjectHub-Sync-Key: <shared-secret>
Content-Type: application/json

{
  "projects": [{
    "id": "projecthub-project-id",
    "name": "Bottle World",
    "status": "planning",
    "progress": 0,
    "github_url": "https://github.com/arpitsaxena94/bottle_world",
    "tasks": []
  }]
}

The projects array must contain 1–100 records. Each record requires a unique id,
name, status and integer progress from 0 to 100. Optional `github_url` values must
be HTTPS links hosted on github.com. Optional `tasks` arrays are limited to 500
items, and each complete project record is limited to 64 KiB. Records are retained
as JSONB for future read-only portfolio views. Repeated IDs are upserted;
missing projects are not deleted.

## Read
GET /api/integrations/projecthub/projects
Uses Venture One's existing administrator HTTP Basic authentication.
