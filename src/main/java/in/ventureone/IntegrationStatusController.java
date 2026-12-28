package in.ventureone;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reports server-side ingestion readiness without exposing secret values.
 * Shared ingestion keys do not prove provider authentication or event delivery.
 */
@RestController
public class IntegrationStatusController {
    private final boolean visitorIngestionConfigured;
    private final boolean revenueIngestionConfigured;
    private final boolean razorpayWebhookConfigured;

    public IntegrationStatusController(
            @Value("${VENTURE_ANALYTICS_INGEST_API_KEY:}") String visitorKey,
            @Value("${VENTURE_INGEST_API_KEY:}") String revenueKey,
            @Value("${RAZORPAY_WEBHOOK_SECRET:}") String razorpayWebhookSecret) {
        this.visitorIngestionConfigured = visitorKey != null && visitorKey.length() >= 32;
        this.revenueIngestionConfigured = revenueKey != null && revenueKey.length() >= 32;
        this.razorpayWebhookConfigured = razorpayWebhookSecret != null && !razorpayWebhookSecret.isBlank();
    }

    @GetMapping("/api/integrations/status")
    public Map<String, Object> status() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("visitor_ingestion_configured", visitorIngestionConfigured);
        result.put("revenue_ingestion_configured", revenueIngestionConfigured);
        result.put("razorpay_webhook_secret_configured", razorpayWebhookConfigured);
        result.put("razorpay_webhook_ready", razorpayWebhookConfigured && revenueIngestionConfigured);
        result.put("provider_native_auth_configured", false);
        result.put("note", "Razorpay webhook readiness requires its webhook secret and the shared revenue ingestion key; other provider connections remain separate.");
        return result;
    }
}
