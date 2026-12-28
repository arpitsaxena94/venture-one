package in.ventureone;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reports server-side ingestion readiness without exposing secret values.
 * A configured shared ingestion key is not proof that a third-party provider
 * account is authenticated or that its webhook/report feed is active.
 */
@RestController
public class IntegrationStatusController {
    private final boolean visitorIngestionConfigured;
    private final boolean revenueIngestionConfigured;

    public IntegrationStatusController(
            @Value("${VENTURE_ANALYTICS_INGEST_API_KEY:}") String visitorKey,
            @Value("${VENTURE_INGEST_API_KEY:}") String revenueKey) {
        this.visitorIngestionConfigured = visitorKey != null && visitorKey.length() >= 32;
        this.revenueIngestionConfigured = revenueKey != null && revenueKey.length() >= 32;
    }

    @GetMapping("/api/integrations/status")
    public Map<String, Object> status() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("visitor_ingestion_configured", visitorIngestionConfigured);
        result.put("revenue_ingestion_configured", revenueIngestionConfigured);
        result.put("provider_native_auth_configured", false);
        result.put("note", "Ingestion-key readiness is separate from provider account authentication and event delivery.");
        return result;
    }
}
