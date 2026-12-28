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

    public IntegrationStatusController(
            @Value("${VENTURE_ANALYTICS_INGEST_API_KEY:}") String visitorKey,
            @Value("${VENTURE_INGEST_API_KEY:}") String revenueKey,
            @Value("${RAZORPAY_WEBHOOK_SECRET:}") String razorpayWebhookSecret,
            @Value("${STRIPE_WEBHOOK_SECRET:}") String stripeWebhookSecret,
            @Value("${GOOGLE_PLAY_PACKAGE_NAME:}") String googlePlayPackageName,
            @Value("${GOOGLE_PLAY_SERVICE_ACCOUNT_JSON_BASE64:}") String googlePlayServiceAccount,
            @Value("${GOOGLE_PLAY_PUBSUB_AUDIENCE:}") String googlePlayPubSubAudience,
            @Value("${GOOGLE_PLAY_PUBSUB_SERVICE_ACCOUNT_EMAIL:}") String googlePlayPubSubEmail) {
        this.visitorIngestionConfigured = visitorKey != null && visitorKey.length() >= 32;
        this.revenueIngestionConfigured = revenueKey != null && revenueKey.length() >= 32;
        this.razorpayWebhookConfigured = razorpayWebhookSecret != null && !razorpayWebhookSecret.isBlank();
        this.stripeWebhookConfigured = stripeWebhookSecret != null && !stripeWebhookSecret.isBlank();
        this.googlePlayConfigured = googlePlayPackageName != null && !googlePlayPackageName.isBlank()
                && googlePlayServiceAccount != null && !googlePlayServiceAccount.isBlank();
        this.googlePlayRtdnConfigured = this.googlePlayConfigured
                && googlePlayPubSubAudience != null && !googlePlayPubSubAudience.isBlank()
                && googlePlayPubSubEmail != null && !googlePlayPubSubEmail.isBlank();
    }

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
        result.put("provider_native_auth_configured", false);
        result.put("note", "Readiness means required server credentials are configured; it does not prove a real provider event has been received.");
        return result;
    }
}
