# Per-project analytics integration

Venture One maintains separate analytics workspaces for each project. Send events only from trusted server-side integrations; never expose ingestion or provider secrets in browser or mobile clients.

## Stripe signed webhooks

Endpoint: `POST /api/webhooks/stripe`

Configure a Stripe webhook destination to this endpoint and subscribe to:
- `payment_intent.succeeded`
- `invoice.paid`
- `refund.updated` (only refunds with status `succeeded` are recorded)

Set `STRIPE_WEBHOOK_SECRET` in Venture One to the endpoint signing secret shown by Stripe (the `whsec_...` value). The receiver validates the `Stripe-Signature` header using HMAC-SHA256 over the exact raw body and enforces a five-minute timestamp tolerance before parsing or writing. It accepts successful payment intents, paid invoices, and successful refund updates; unsupported events are acknowledged as ignored. Duplicate Stripe event IDs are idempotently ignored.

Each supported Stripe object must include metadata `source_app` (or `project_key`), optionally `product_id`, and `revenue_stream` (ads, premium, or other). Add metadata when creating PaymentIntents or subscription objects so it is carried into the relevant event. Invoice subscription metadata is also read from `subscription_details.metadata`. Stripe amounts are stored in the currency's minor unit. A successful refund is stored as a separate negative-effect event with status `refunded` in analytics aggregation.

The secret is not added to Render by this code change. Add the endpoint signing secret to the production service only when you are ready to configure Stripe's webhook destination.

## Razorpay signed webhooks

Endpoint: `POST /api/webhooks/razorpay`

Configure `RAZORPAY_WEBHOOK_SECRET` with the webhook secret from the Razorpay Dashboard. The receiver verifies the exact raw request body and currently accepts `payment.captured` and `refund.processed`. Include `notes.source_app` (or `notes.project_key`), optional `notes.product_id`, and `notes.revenue_stream`. Events are deduplicated by provider and event ID.

## Shared revenue ingestion

The authenticated shared ingestion endpoint is `POST /api/integrations/revenue/events`, using `X-Venture-Ingest-Key`. It remains available for verified server-side reports from other supported providers. Never send unverified client-side amounts.

## Visitor analytics

The visitor endpoint is `POST /api/integrations/analytics/visitors`, using `X-Venture-Analytics-Key`. Send only consented, anonymized visitor hashes; never send names, email addresses, phone numbers, raw IPs, advertising IDs, or full referrer URLs.

## Read analytics and readiness

- `GET /api/analytics/projects/{projectKey}` returns the project's visitor trend and ingested revenue.
- `GET /api/integrations/status` reports whether shared ingestion keys and webhook signing secrets are configured. It never exposes secret values and does not claim that a real provider event has been received.

Only Razorpay and Stripe have native signed webhook receivers in this increment. AdMob, Google Ad Manager, Unity Ads, AppLovin, and Google Play still require their provider-specific API/report or notification adapters. No metrics are fabricated; missing feeds remain unavailable.
