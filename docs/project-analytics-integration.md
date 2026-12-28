# Per-project analytics integration

Venture One maintains separate analytics workspaces for each project. Send events only from trusted server-side integrations; never expose ingestion or provider secrets in browser or mobile clients.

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

## Stripe and Razorpay

- Stripe: `POST /api/webhooks/stripe`, signed with `STRIPE_WEBHOOK_SECRET`; supports successful PaymentIntents, paid invoices, and successful refund updates.
- Razorpay: `POST /api/webhooks/razorpay`, signed with `RAZORPAY_WEBHOOK_SECRET`; supports captured payments and processed refunds.

## Shared ingestion and readiness

- `POST /api/integrations/revenue/events` uses `X-Venture-Ingest-Key` for verified server-side revenue reports.
- `POST /api/integrations/analytics/visitors` uses `X-Venture-Analytics-Key` for consented, anonymized visitor hashes.
- `GET /api/integrations/status` reports whether required server credentials are configured, never exposing secret values.

Google Play Real-time Developer Notifications, refund/voided-purchase reconciliation, acknowledgement automation, and trusted financial-report imports remain separate work. AdMob, Google Ad Manager, Unity Ads, and AppLovin still need provider-specific API/report adapters. No metrics are fabricated.
