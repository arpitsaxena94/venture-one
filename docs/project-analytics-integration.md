# Per-project analytics integration

Venture One provides a separate business analytics workspace for each project key (lowercase slug, for example `star-hunter`).

## Visitor events

Send events from the project's backend to Venture One. Never put `VENTURE_ANALYTICS_INGEST_API_KEY` in browser JavaScript or a mobile client.

```http
POST /api/integrations/analytics/visitors
X-Venture-Analytics-Key: <server-side secret>
Content-Type: application/json
```

```json
{
  "source_app": "Star Hunter",
  "project_key": "star-hunter",
  "event_id": "provider-or-app-generated-unique-event-id",
  "visitor_hash": "64-character-sha256-of-a-random-consented-visitor-id",
  "page_path": "/",
  "referrer_host": "google.com",
  "occurred_at": "2026-12-27T12:00:00Z"
}
```

Use a random first-party visitor identifier only after appropriate consent, hash it with SHA-256 before forwarding, and do not send names, email addresses, phone numbers, raw IPs, advertising IDs, or full referrer URLs. The endpoint stores the hash, page path, referrer host, and event timestamp. Duplicate `(source_app,event_id)` events are idempotently ignored.

Configure `VENTURE_ANALYTICS_INGEST_API_KEY` on Venture One and the same value only in each project's server-side environment. The endpoint is intentionally unavailable until a 32+ character secret is configured.

## Ads and premium revenue

Use the existing verified revenue endpoint. Send server-verified payment or ad-network events only; do not send client-reported amounts.

```http
POST /api/integrations/revenue/events
X-Venture-Ingest-Key: <server-side revenue secret>
Content-Type: application/json
```

Example premium purchase:

```json
{
  "source_app": "Star Hunter",
  "provider": "STRIPE",
  "provider_event_id": "evt_provider_unique_id",
  "event_type": "premium_subscription_payment",
  "status": "succeeded",
  "revenue_stream": "premium",
  "product_id": "premium_monthly",
  "amount_minor": 49900,
  "currency": "INR",
  "occurred_at": "2026-12-27T12:00:00Z"
}
```

Example ads earnings (from a verified server-side ad-network report):

```json
{
  "source_app": "Star Hunter",
  "provider": "ADMOB",
  "provider_event_id": "admob-report-row-unique-id",
  "event_type": "ad_earnings",
  "status": "earned",
  "revenue_stream": "ads",
  "product_id": "admob",
  "amount_minor": 1250,
  "currency": "INR",
  "occurred_at": "2026-12-27T12:00:00Z"
}
```

Supported revenue streams are `ads`, `premium`, and `other`. Supported ad providers include AdMob, Google Ad Manager, Unity Ads, and AppLovin; premium payment providers include Razorpay, Stripe, and Google Play. Refunds are shown separately and deducted from net revenue. Map `source_app` to the same normalized project slug used by the analytics workspace.

## Read analytics

The administrator-authenticated endpoint is:

```
GET /api/analytics/projects/{projectKey}
```

It returns 7/30-day unique visitors, 30-day pageviews, a daily 14-day trend, the latest anonymous visitor references, and net revenue grouped by stream and currency.

## Privacy and accuracy

- Visitor references are truncated hashes, not identities.
- No raw IP address or direct personal identifier is stored.
- Only verified provider events count as revenue.
- Missing integrations are reported as unavailable; no metrics are fabricated.
- Follow applicable consent, privacy, retention, and advertising-network requirements.

## Integration readiness status

The authenticated administrator UI reads:

```
GET /api/integrations/status
```

The response reports only whether the two shared server-side ingestion secrets are configured (minimum 32 characters). It never returns secret values. This is an ingestion-gateway readiness check, not a successful login to AdMob, Google Ad Manager, Unity Ads, AppLovin, Razorpay, Stripe, or Google Play. A provider is shown as having events only after records for that provider exist in the selected project's revenue feed. Native provider OAuth/API authentication, webhook-signature verification, and scheduled ad-network report imports are separate integration work and must not be represented as connected until implemented and tested.
