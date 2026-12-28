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

    public IntegrationStatusController(
            @Value("${VENTURE_ANALYTICS_INGEST_API_KEY:}") String visitorKey,
            @Value("${VENTURE_INGEST_API_KEY:}") String revenueKey,
            @Value("${RAZORPAY_WEBHOOK_SECRET:}") String razorpayWebhookSecret,
            @Value("${STRIPE_WEBHOOK_SECRET:}") String stripeWebhookSecret) {
        this.visitorIngestionConfigured = visitorKey != null && visitorKey.length() >= 32;
        this.revenueIngestionConfigured = revenueKey != null && revenueKey.length() >= 32;
        this.razorpayWebhookConfigured = razorpayWebhookSecret != null && !razorpayWebhookSecret.isBlank();
        this.stripeWebhookConfigured = stripeWebhookSecret != null && !stripeWebhookSecret.isBlank();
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
        result.put("provider_native_auth_configured", false);
        result.put("note", "Webhook readiness means a signing secret is configured; it does not prove a provider event has been delivered.");
        return result;
    }
}
