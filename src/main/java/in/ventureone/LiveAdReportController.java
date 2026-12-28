package in.ventureone;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Read-only live ad network reports; estimated amounts are never merged into payment ledger. */
@RestController
@RequestMapping("/api/analytics/revenue")
public class LiveAdReportController {
    private final GoogleAdsReportingService google;
    private final MobileAdsReportingService mobile;

    public LiveAdReportController(GoogleAdsReportingService google, MobileAdsReportingService mobile) {
        this.google = google;
        this.mobile = mobile;
    }

    @GetMapping("/provider-reports")
    public Map<String, Object> reports(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate start = startDate == null ? end.minusDays(29) : startDate;
        if (start.isAfter(end) || end.isAfter(LocalDate.now()) || start.isBefore(end.minusDays(44))) {
            throw new IllegalArgumentException("Choose a valid report date range within the last 45 days.");
        }

        List<Map<String, Object>> reports = new ArrayList<>();
        reports.add(fetch("ADMOB", "USD", google.admobConfigured(), () -> google.admobReport(start, end)));
        reports.add(fetch("UNITY_ADS", null, mobile.unityConfigured(), () -> mobile.unityReport(start, end)));
        reports.add(fetch("APPLOVIN_MAX", "USD", mobile.applovinConfigured(), () -> mobile.applovinReport(start, end)));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("start_date", start.toString());
        result.put("end_date", end.toString());
        result.put("report_type", "provider_estimates_not_settlement");
        result.put("ledger_imported", false);
        result.put("currency_note", "Provider reports retain their provider-reported currency. Different currencies are not added together.");
        result.put("reports", reports);
        result.put("note", "These are live, read-only ad network reports. Estimates, eCPM and impressions are not payment settlements and are not imported into venture_revenue_events.");
        return result;
    }


    @PostMapping("/google-ad-manager/run")
    public Map<String, Object> runGoogleAdManagerReport() throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("provider", "GOOGLE_AD_MANAGER");
        result.put("estimated", true);
        result.put("ledger_imported", false);
        if (!google.adManagerConfigured()) {
            result.put("status", "NOT_CONFIGURED");
            result.put("message", "Google Ad Manager credentials and saved report ID are not configured.");
            return result;
        }
        try {
            JsonNode data = google.runAdManagerReport();
            result.put("status", "RUNNING");
            result.put("data", data);
        } catch (Exception ex) {
            result.put("status", "ERROR");
            result.put("message", safeMessage(ex));
        }
        return result;
    }

    @GetMapping("/google-ad-manager/runs/{operationId}")
    public Map<String, Object> getGoogleAdManagerReport(@PathVariable String operationId,
            @RequestParam(required = false) String pageToken) throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("provider", "GOOGLE_AD_MANAGER");
        result.put("estimated", true);
        result.put("ledger_imported", false);
        if (!google.adManagerConfigured()) {
            result.put("status", "NOT_CONFIGURED");
            result.put("message", "Google Ad Manager credentials are not configured.");
            return result;
        }
        try {
            JsonNode data = google.getAdManagerReportRun(operationId, pageToken);
            result.put("status", data.path("status").asText("RUNNING"));
            result.put("data", data);
        } catch (Exception ex) {
            result.put("status", "ERROR");
            result.put("message", safeMessage(ex));
        }
        return result;
    }

    private Map<String, Object> fetch(String provider, String currency, boolean configured, ReportCall call) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("provider", provider);
        item.put("configured", configured);
        item.put("estimated", true);
        item.put("ledger_imported", false);
        if (currency != null) item.put("currency", currency);
        if (!configured) {
            item.put("status", "NOT_CONFIGURED");
            item.put("message", "Provider credentials are not configured.");
            return item;
        }
        try {
            JsonNode data = call.run();
            item.put("status", "AVAILABLE");
            item.put("data", data);
        } catch (Exception ex) {
            item.put("status", "ERROR");
            item.put("message", safeMessage(ex));
        }
        return item;
    }

    private String safeMessage(Exception ex) {
        String message = ex.getMessage();
        if (message == null || message.isBlank()) return "Provider report request failed.";
        // Never return request URLs, headers, or provider credential material.
        return message.replaceAll("(?i)(api[_-]?key|token|secret|authorization)=?[^\\s&]*", "$1=[redacted]")
                .replaceAll("https?://[^\\s]+", "provider endpoint");
    }

    @FunctionalInterface private interface ReportCall { JsonNode run() throws Exception; }
}
