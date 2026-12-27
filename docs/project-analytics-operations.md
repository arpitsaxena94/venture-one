# Venture One project analytics operations

This runbook covers the per-project visitor and revenue pipeline. It intentionally does not require live provider credentials to prepare the infrastructure.

## Service boundaries

- ProjectHub owns software project/task management and sends the accessible project portfolio to Venture One.
- Venture One owns business analytics, visitor aggregates, ad earnings, premium revenue, refunds, and provider reconciliation.
- ProjectHub sync is metadata only. It must never create revenue or visitor events.
- Production finance state is separate from the analytics event pipeline.

## Provider matrix

| Stream | Provider | Accepted provider value | Source of truth |
|---|---|---|---|
| Ads | AdMob | `ADMOB` | Verified AdMob earnings/report export |
| Ads | Google Ad Manager | `GOOGLE_AD_MANAGER` | Verified finalized earnings/report |
| Ads | Unity Ads | `UNITY_ADS` | Verified publisher earnings/report |
| Ads | AppLovin | `APPLOVIN` | Verified publisher earnings/report |
| Premium | Razorpay | `RAZORPAY` | Server-verified payment/refund webhook |
| Premium | Stripe | `STRIPE` | Server-verified payment/refund webhook |
| Premium | Google Play | `GOOGLE_PLAY` | Verified purchase/refund notification and reconciliation |

Do not submit client-side estimates as revenue. Send one stable provider event ID per provider event. Duplicate provider events are idempotently ignored.

## Event contract and accounting rules

- Amounts are integer minor currency units (paise for INR); never send formatted currency strings.
- Currency is a three-letter ISO code.
- Revenue stream is `ads`, `premium`, or `other`.
- Accepted statuses are `captured`, `succeeded`, `purchased`, `earned`, and `refunded`.
- Refunds are separate negative adjustments in net revenue; do not overwrite the original successful event.
- Preserve provider event IDs for reconciliation and dispute investigation.
- Keep provider-specific raw payloads out of client code. The current receiver stores the submitted payload in the revenue event record; restrict access to authenticated administrators and never put secrets or personal data in optional payload fields.
- The analytics API groups revenue by stream, provider, and currency. Never combine currencies into one total without an explicit FX source and conversion timestamp.

## Required staging configuration

Set these on the Venture One staging service only when ready to test:

- `VENTURE_ANALYTICS_INGEST_API_KEY` — server-to-server visitor ingestion.
- `VENTURE_INGEST_API_KEY` — server-verified revenue ingestion.

Use independent random secrets of at least 32 characters. Store each only in the Venture One service and the relevant source application's server-side secret store. Never put either key in browser JavaScript, APK/EXE bundles, source control, issue comments, or ProjectHub project metadata.

The application intentionally reports ingestion as unavailable when a key is absent. Do not add dummy keys or synthetic business events to make the dashboard appear populated.

## Staging validation checklist

1. Confirm the staging health endpoint and database connection.
2. Confirm the ProjectHub project list is visible in the Venture One analytics workspace selector; local workspaces remain the fallback.
3. With a valid visitor key, submit one consented test visitor event from a server-side test client.
4. Submit the same visitor event ID again; the second response must report `duplicate: true` and the database row count must remain unchanged.
5. Submit malformed hashes, invalid project keys, oversized fields, and invalid timestamps; each must be rejected.
6. With a valid revenue key, submit one provider test event in a test-only project, then replay the same provider event ID. Verify idempotency.
7. Verify revenue grouping by stream/provider/currency and refund handling. Never use live customer payments for tests.
8. Verify project A cannot see project B's visitors or revenue.
9. Verify unauthenticated analytics reads are rejected and authenticated reads return only aggregate/anonymous visitor data.
10. Remove test events using a documented test-project cleanup procedure before enabling production ingestion.

## Reconciliation and operational monitoring

For each provider and currency, reconcile Venture One's event totals against the provider's finalized report for the same settlement window. Track gross earnings, refunds, fees (when available), net payable, and the provider report's timezone/cut-off separately. A mismatch is an investigation item, not a value to silently overwrite.

Monitor:
- ingestion authentication failures and malformed-event responses;
- duplicate-event rate;
- last successful event timestamp by project/provider;
- event volume compared with provider exports;
- database growth and analytics query latency;
- staging/production deploy health.

No automated alerts or scheduled provider imports are claimed until they are implemented and tested. Retention duration, deletion workflow, FX rates, fees, and settlement accounting require an explicit business policy before automation.

## Current readiness boundary

The schema, ingestion endpoints, admin analytics endpoint, ProjectHub portfolio sync, and per-project dashboard are implemented. Provider-level revenue breakdown and a matching query index are included in the current feature branch. Actual ingestion acceptance, provider reconciliation, and end-to-end isolation tests remain blocked until the two staging ingestion keys are configured. Production remains untouched.
