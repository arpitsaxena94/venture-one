# Per-project analytics integration

Venture One maintains separate analytics workspaces for each project. Send events only from trusted server-side integrations; never expose ingestion or provider secrets in browser or mobile clients.

## Google Play Real-time Developer Notifications (RTDN)

Pub/Sub push endpoint: `POST /api/webhooks/google-play/rtdn`.

The receiver validates the Google-signed OIDC bearer token using the configured exact audience and issuer, and checks the configured Pub/Sub push service-account email plus its verified-email claim. It validates the app package, decodes the Pub/Sub message, and then re-queries the Google Play Developer API using the purchase token. RTDN is treated as a state-change hint, never as proof of payment. The notification ledger is stored separately in `venture_google_play_notifications`; only a SHA-256 purchase-token digest is retained, never the raw token. Pub/Sub message IDs are idempotent.

Required server configuration (not added automatically):
- `GOOGLE_PLAY_PUBSUB_AUDIENCE`: exact audience configured on the Pub/Sub push subscription.
- `GOOGLE_PLAY_PUBSUB_SERVICE_ACCOUNT_EMAIL`: email of the service account configured for authenticated Pub/Sub push.
- Existing `GOOGLE_PLAY_PACKAGE_NAME` and `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON_BASE64` for Developer API verification.

Configure an authenticated Pub/Sub push subscription whose audience matches `GOOGLE_PLAY_PUBSUB_AUDIENCE` and whose push-auth service account matches `GOOGLE_PLAY_PUBSUB_SERVICE_ACCOUNT_EMAIL`. Grant that service account permission to invoke the endpoint as required by your Pub/Sub setup. Enable RTDN in Play Console and publish to the topic attached to that subscription.

The endpoint records the latest verified state and notification type, not revenue amounts or user entitlements. Subscription state changes must still be applied by the app backend to its own entitlement system. Voided-purchase reconciliation and trusted financial-report imports remain separate work.

## Google Play lifecycle: acknowledgement and voided purchases

Both lifecycle endpoints use the existing `X-Venture-Ingest-Key` server-to-server credential. They are not exposed as unauthenticated client endpoints.

### Acknowledge after entitlement grant

Endpoint: `POST /api/integrations/google-play/acknowledge`.

Call only after the app backend has durably granted the user entitlement. The endpoint independently re-verifies the purchase with Google, checks the requested product and purchase state, and then calls the Google Play acknowledgement API. It is idempotent when Google already reports the purchase as acknowledged.

```json
{
  "package_name": "com.example.starhunter",
  "product_id": "premium_monthly",
  "purchase_type": "subscription",
  "purchase_token": "<purchase token>",
  "entitlement_granted": true
}
```

Use `purchase_type=product` for a one-time in-app product. Do not set `entitlement_granted=true` until the entitlement write has succeeded. The integration key is required in `X-Venture-Ingest-Key`.

### Voided-purchase reconciliation

Endpoint: `GET /api/integrations/google-play/voided-purchases`.

Required query parameters: `package_name`, `start_time_millis`, and `end_time_millis`. Optional: `product_type=1` (in-app) or `2` (subscription), `page_token`, and `max_results` (1–1000). Send the existing `X-Venture-Ingest-Key` header. Follow the returned `next_page_token` until empty; schedule polling with an overlapping time window to catch delayed updates.

Each result is idempotently stored in `venture_google_play_voided_purchases`. Only a SHA-256 purchase-token digest is retained. The endpoint does not guess refund amounts, create negative revenue, or mutate existing revenue events. A separate trusted financial report is required to reconcile exact cash impact.

## Google Play purchase verification

Endpoint: `POST /api/integrations/google-play/verify`. This server-to-server endpoint is protected by `X-Venture-Ingest-Key` and verifies the purchase token directly with the Google Play Developer API before recording a premium purchase event.

```json
{
  "source_app": "Star Hunter",
  "package_name": "com.example.starhunter",
  "product_id": "premium_monthly",
  "purchase_type": "subscription",
  "purchase_token": "<purchase token from Google Play Billing>"
}
```

Use `purchase_type=product` for a one-time in-app product or `purchase_type=subscription` for a subscription. The configured app package must match exactly. One-time purchases are accepted only when Google reports `purchaseState=0`; subscriptions are accepted only while active or in grace period, with the requested product present and its line item not expired. Pending, canceled, expired, and inactive purchases do not create revenue events.

Server configuration (not added automatically):
- `GOOGLE_PLAY_PACKAGE_NAME`: exact Android application package name.
- `GOOGLE_PLAY_SERVICE_ACCOUNT_JSON_BASE64`: base64-encoded Google Cloud service-account JSON. Grant this service account access to the app in Play Console and enable the Google Play Android Developer API.
- Existing `VENTURE_INGEST_API_KEY`: server-to-server request authentication.

The purchase token is never stored; only its SHA-256 digest is stored for idempotency. No amount or currency is inferred from the client or purchase token: the verification event stores a null amount and `XXX` (no-currency marker) until a trusted financial report is imported. This prevents purchase counts being misrepresented as revenue. The app backend must still grant the user entitlement and acknowledge the purchase with Google within the required timeframe; this endpoint verifies and records but does not acknowledge or manage user entitlements.

## Unity Ads Monetization Stats reporting

Endpoint: `GET /api/integrations/unity-ads/report?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD`.

The adapter requests daily JSON statistics grouped by game, platform, placement, and country. It returns Unity's `revenue_sum`, ad requests, available inventory, starts, and views. Date boundaries are UTC. Unity's API can redirect to a signed report URL; the HTTP client follows the provider response. The endpoint is read-only and does not write revenue ledger events. Currency is not assumed where the provider response does not declare it.

Required server configuration (not added automatically):
- `UNITY_ADS_ORGANIZATION_ID`: Unity Organization core ID.
- `UNITY_ADS_STATS_API_KEY`: key from Unity Monetization dashboard API management.
- Existing `VENTURE_INGEST_API_KEY` for the reporting endpoint.

Unity authenticates the Stats API with `Authorization: Token <key>`. The organization ID is tied to the Unity Organization and can change when a project is transferred. Mediation partners should confirm the Unity API key setup with their mediation provider if they need accurate network-level reporting.

## AppLovin MAX revenue reporting

Endpoint: `GET /api/integrations/applovin-max/report?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD`.

The adapter requests JSON from the MAX Revenue Reporting API, including day, application, package, platform, network, impressions, estimated revenue, and eCPM. AppLovin reports estimated revenue and eCPM in USD; all times are UTC. The provider limits requests to a 45-day date window, and the latest 1–2 hours can be incomplete. This endpoint is read-only and does not import rows into the financial ledger.

Required server configuration (not added automatically):
- `APPLOVIN_MAX_REPORT_KEY`: Report Key from AppLovin MAX dashboard Account > General > Keys.
- Existing `VENTURE_INGEST_API_KEY` for the reporting endpoint.

Both endpoints are server-to-server and require `X-Venture-Ingest-Key`. Provider keys are never returned by the status endpoint or report responses. Neither integration invents revenue or writes to the revenue ledger; reconciliation and source-app mapping remain separate until the provider account/application mapping is explicitly configured.

## Stripe and Razorpay

- Stripe: `POST /api/webhooks/stripe`, signed with `STRIPE_WEBHOOK_SECRET`; supports successful PaymentIntents, paid invoices, and successful refund updates.
- Razorpay: `POST /api/webhooks/razorpay`, signed with `RAZORPAY_WEBHOOK_SECRET`; supports captured payments and processed refunds.

## Shared ingestion and readiness

- `POST /api/integrations/revenue/events` uses `X-Venture-Ingest-Key` for verified server-side revenue reports.
- `POST /api/integrations/analytics/visitors` uses `X-Venture-Analytics-Key` for consented, anonymized visitor hashes.
- `GET /api/integrations/status` reports whether required server credentials are configured, never exposing secret values.

AdMob, Google Ad Manager, Unity Ads, and AppLovin have read-only provider report adapters. No metrics are fabricated or automatically imported into the financial ledger.

## Revenue Intelligence dashboard

The authenticated Venture One UI includes a Revenue Intelligence page. It reads persisted rows from `venture_revenue_events` through:

`GET /api/analytics/revenue/overview?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD`

The endpoint defaults to the last 30 days and accepts up to 365 days. It returns:
- Currency-separated net totals and paid/refund event counts, grouped by revenue stream.
- App/source and provider breakdowns, including event counts and net amounts.
- Daily trend by currency and revenue stream.
- Provider credential-readiness flags from `GET /api/integrations/status`.
- Count of historical events without timestamps, which cannot be safely assigned to a selected date range.

The page is backed by authenticated admin session access; it does not put provider secrets in browser code. Missing provider data is shown as unavailable, not zero. Different currencies are never added together. Amounts that were not supplied by a trusted financial source remain unknown rather than being converted to zero.

**Reconciliation boundary:** Razorpay, Stripe, and Google Play verified events can appear in the persisted payment ledger. AdMob, Google Ad Manager, Unity Ads, and AppLovin report adapters currently read provider reports only. Their estimates are not imported into the ledger, and the dashboard does not claim those estimates are reconciled against cash settlements. Provider report credentials and explicit app/account/currency mappings must be configured before a later reconciliation/import workflow can safely be enabled.


## Live ad report hub

The Revenue Intelligence page can request read-only live ad network reports using the authenticated administrator session:

`GET /api/analytics/revenue/provider-reports?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD`

Supported providers:
- AdMob Network Report API (USD report localization).
- Unity Monetization Stats API (provider-reported currency).
- AppLovin MAX Revenue Reporting API (USD).

The endpoint uses a maximum 45-day date window, calls only adapters whose credentials are configured, and returns each provider's status independently. Provider failures do not hide successful reports from other providers.

Every result is explicitly marked as an estimate and `ledger_imported=false`. This endpoint does not insert or update database rows. Ad network estimates, impressions and eCPM must not be treated as settlement statements or combined with Razorpay/Stripe/Google Play payment totals. Google Ad Manager remains available through its existing asynchronous run/poll integration and is not included in this synchronous three-provider report call. The Revenue Intelligence page also exposes this existing asynchronous flow through authenticated administrator-session actions: start the saved Interactive Report, then poll its operation ID. Returned rows remain estimated report data, use the saved report's currency and dimensions, and are never written to `venture_revenue_events`. The UI does not expose the integration key or service-account credentials.
