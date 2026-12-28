package in.ventureone;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class IntegrationStatusController {
    private final boolean visitorIngestionConfigured;
    private final boolean revenueIngestionConfigured;
    private final boolean razorpayWebhookConfigured;
    private final boolean stripeWebhookConfigured;
    private final boolean googlePlayConfigured;
    private final boolean googlePlayRtdnConfigured;
    private final boolean admobConfigured;
    private final boolean adManagerConfigured;\n    private final boolean unityConfigured;\n    private final boolean applovinConfigured;

    public IntegrationStatusController(
            @Value("${VENTURE_ANALYTICS_INGEST_API_KEY:}") String visitorKey,
            @Value("${VENTURE_INGEST_API_KEY:}") String revenueKey,
            @Value("${RAZORPAY_WEBHOOK_SECRET:}") String razorpayWebhookSecret,
            @Value("${STRIPE_WEBHOOK_SECRET:}") String stripeWebhookSecret,
            @Value("${GOOGLE_PLAY_PACKAGE_NAME:}") String googlePlayPackageName,
            @Value("${GOOGLE_PLAY_SERVICE_ACCOUNT_JSON_BASE64:}") String googlePlayServiceAccount,
            @Value("${GOOGLE_PLAY_PUBSUB_AUDIENCE:}") String googlePlayPubSubAudience,
            @Value("${GOOGLE_PLAY_PUBSUB_SERVICE_ACCOUNT_EMAIL:}") String googlePlayPubSubEmail,
            @Value("${GOOGLE_ADMOB_PUBLISHER_ID:}") String admobPublisherId,
            @Value("${GOOGLE_ADMOB_OAUTH_CLIENT_ID:}") String admobClientId,
            @Value("${GOOGLE_ADMOB_OAUTH_CLIENT_SECRET:}") String admobClientSecret,
            @Value("${GOOGLE_ADMOB_OAUTH_REFRESH_TOKEN:}") String admobRefreshToken,
            @Value("${GOOGLE_AD_MANAGER_NETWORK_CODE:}") String adManagerNetworkCode,
            @Value("${GOOGLE_AD_MANAGER_REPORT_ID:}") String adManagerReportId,
            @Value("${GOOGLE_AD_MANAGER_SERVICE_ACCOUNT_JSON_BASE64:}") String adManagerServiceAccount,
            @Value("${UNITY_ADS_ORGANIZATION_ID:}") String unityOrganizationId,
            @Value("${UNITY_ADS_STATS_API_KEY:}") String unityApiKey,
            @Value("${APPLOVIN_MAX_REPORT_KEY:}") String applovinReportKey) {
        this.visitorIngestionConfigured = visitorKey != null && visitorKey.length() >= 32;
        this.revenueIngestionConfigured = revenueKey != null && revenueKey.length() >= 32;
        this.razorpayWebhookConfigured = razorpayWebhookSecret != null && !razorpayWebhookSecret.isBlank();
        this.stripeWebhookConfigured = stripeWebhookSecret != null && !stripeWebhookSecret.isBlank();
        this.googlePlayConfigured = googlePlayPackageName != null && !googlePlayPackageName.isBlank()
                && googlePlayServiceAccount != null && !googlePlayServiceAccount.isBlank();
        this.googlePlayRtdnConfigured = this.googlePlayConfigured
                && googlePlayPubSubAudience != null && !googlePlayPubSubAudience.isBlank()
                && googlePlayPubSubEmail != null && !googlePlayPubSubEmail.isBlank();
        this.admobConfigured = present(admobPublisherId) && present(admobClientId)
                && present(admobClientSecret) && present(admobRefreshToken);
        this.adManagerConfigured = present(adManagerNetworkCode) && present(adManagerReportId)
                && present(adManagerServiceAccount);
        this.unityConfigured = present(unityOrganizationId) && present(unityApiKey);
        this.applovinConfigured = present(applovinReportKey);
    }

    private boolean present(String value) { return value != null && !value.isBlank(); }

    @GetMapping("/api/integrations/status")
    public Map<String, Object> status() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("visitor_ingestion_configured", visitorIngestionConfigured);
        result.put("revenue_ingestion_configured", revenueIngestionConfigured);
        result.put("razorpay_webhook_secret_configured", razorpayWebhookConfigured);
        result.put("razorpay_webhook_ready", razorpayWebhookConfigured && revenueIngestionConfigured);
        result.put("stripe_webhook_secret_configured", stripeWebhookConfigured);
        result.put("stripe_webhook_ready", stripeWebhookConfigured);
        result.put("google_play_service_account_configured", googlePlayConfigured);
        result.put("google_play_purchase_verification_ready", googlePlayConfigured && revenueIngestionConfigured);
        result.put("google_play_rtdn_configured", googlePlayRtdnConfigured);
        result.put("google_play_lifecycle_api_ready", googlePlayConfigured && revenueIngestionConfigured);
        result.put("admob_oauth_configured", admobConfigured);
        result.put("admob_reporting_ready", admobConfigured && revenueIngestionConfigured);
        result.put("google_ad_manager_credentials_configured", adManagerConfigured);
        result.put("google_ad_manager_reporting_ready", adManagerConfigured && revenueIngestionConfigured);
        result.put("unity_ads_credentials_configured", unityConfigured);
        result.put("unity_ads_reporting_ready", unityConfigured && revenueIngestionConfigured);
        result.put("applovin_max_report_key_configured", applovinConfigured);
        result.put("applovin_max_reporting_ready", applovinConfigured && revenueIngestionConfigured);
        result.put("unity_ads_credentials_configured", unityConfigured);
        result.put("unity_ads_reporting_ready", unityConfigured && revenueIngestionConfigured);
        result.put("applovin_max_report_key_configured", applovinConfigured);
        result.put("applovin_max_reporting_ready", applovinConfigured && revenueIngestionConfigured);
        result.put("provider_native_auth_configured", false);
        result.put("note", "Readiness means required server credentials are configured; it does not prove a real provider event has been received.");
        return result;
    }
}
