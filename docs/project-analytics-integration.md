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

## Razorpay webhooks

A native Razorpay webhook receiver is available at:

```http
POST /api/webhooks/razorpay
X-Razorpay-Signature: <Razorpay HMAC-SHA256 signature>
X-Razorpay-Event-Id: <unique Razorpay webhook event id>
Content-Type: application/json
```

Configure `RAZORPAY_WEBHOOK_SECRET` on Venture One using the webhook secret from the Razorpay Dashboard. Do not use the Razorpay API key secret in its place. The receiver verifies the signature against the exact raw request body before parsing or writing anything. It currently accepts `payment.captured` and `refund.processed`; other event types are acknowledged as ignored. Each accepted payment/refund must include `notes.source_app` (or `notes.project_key`) and may include `notes.product_id` and `notes.revenue_stream` (ads, premium, or other). Set these notes when creating the Razorpay order/payment so revenue is attributed to the correct project. Event IDs are deduplicated by provider and event ID.

The receiver also requires the existing `VENTURE_INGEST_API_KEY` to be configured because the shared revenue ingestion pipeline must be enabled. No environment variables are changed by this code update; add the Razorpay webhook secret only when ready to connect the provider.

## Ads and other premium revenue

Use the existing verified revenue endpoint for server-verified provider events or reports:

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

Supported revenue streams are `ads`, `premium`, and `other`. Supported revenue provider identifiers include AdMob, Google Ad Manager, Unity Ads, AppLovin, Razorpay, Stripe, and Google Play. Only Razorpay has a native signed webhook receiver in this increment; the remaining providers still need their provider-specific authentication/report or webhook adapters.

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

The authenticated administrator UI reads `GET /api/integrations/status`. It reports only whether server-side secrets are configured, never their values. Razorpay webhook readiness requires both `RAZORPAY_WEBHOOK_SECRET` and the shared `VENTURE_INGEST_API_KEY`. This does not indicate that a real Razorpay webhook has been delivered. Native OAuth/API authentication, webhook/report adapters, and scheduled imports for other providers remain separate work and must not be represented as connected until implemented and tested.
