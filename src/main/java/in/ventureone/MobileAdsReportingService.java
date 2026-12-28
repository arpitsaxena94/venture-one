package in.ventureone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

/** Read-only publisher revenue reports; no synthetic events or ledger writes. */
@Service
public class MobileAdsReportingService {
    private final String unityOrganizationId;
    private final String unityApiKey;
    private final String applovinReportKey;
    private final RestTemplate http = new RestTemplate();
    private final ObjectMapper mapper = new ObjectMapper();

    public MobileAdsReportingService(
            @Value("${UNITY_ADS_ORGANIZATION_ID:}") String unityOrganizationId,
            @Value("${UNITY_ADS_STATS_API_KEY:}") String unityApiKey,
            @Value("${APPLOVIN_MAX_REPORT_KEY:}") String applovinReportKey) {
        this.unityOrganizationId = clean(unityOrganizationId);
        this.unityApiKey = clean(unityApiKey);
        this.applovinReportKey = clean(applovinReportKey);
    }

    public boolean unityConfigured() { return !unityOrganizationId.isBlank() && !unityApiKey.isBlank(); }
    public boolean applovinConfigured() { return !applovinReportKey.isBlank(); }

    public JsonNode unityReport(LocalDate start, LocalDate end) throws Exception {
        if (!unityConfigured()) throw new IllegalStateException("Unity Ads reporting credentials are not configured");
        validateRange(start, end, 90);
        String url = UriComponentsBuilder.fromHttpUrl("https://monetization.api.unity.com/stats/v1/operate/organizations/{org}")
                .queryParam("fields", "revenue_sum,adrequest_count,available_sum,start_count,view_count")
                .queryParam("groupBy", "game,platform,placement,country")
                .queryParam("scale", "day")
                .queryParam("start", start.atStartOfDay().toInstant(ZoneOffset.UTC).toString())
                .queryParam("end", end.atTime(23, 59, 59).toInstant(ZoneOffset.UTC).toString())
                .encode().buildAndExpand(unityOrganizationId).toUriString();
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Token " + unityApiKey);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        String body = http.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), String.class).getBody();
        JsonNode data = mapper.readTree(body);
        return wrap("UNITY_ADS", null, start, end, data, "Unity Monetization Stats API");
    }

    public JsonNode applovinReport(LocalDate start, LocalDate end) throws Exception {
        if (!applovinConfigured()) throw new IllegalStateException("AppLovin MAX report key is not configured");
        validateRange(start, end, 45);
        String url = UriComponentsBuilder.fromHttpUrl("https://r.applovin.com/maxReport")
                .queryParam("api_key", applovinReportKey)
                .queryParam("start", start.toString())
                .queryParam("end", end.toString())
                .queryParam("format", "json")
                .queryParam("columns", "day,application,package_name,platform,network,impressions,estimated_revenue,ecpm")
                .queryParam("limit", 1000)
                .queryParam("offset", 0)
                .encode().build().toUriString();
        String body = http.getForObject(url, String.class);
        JsonNode data = mapper.readTree(body);
        if (data == null || data.path("code").asInt(200) != 200) {
            throw new IllegalStateException("AppLovin MAX report API returned an unsuccessful response");
        }
        return wrap("APPLOVIN_MAX", "USD", start, end, data.path("results"), "AppLovin MAX Revenue Reporting API");
    }

    private JsonNode wrap(String provider, String currency, LocalDate start, LocalDate end,
                          JsonNode rows, String source) {
        var result = mapper.createObjectNode();
        result.put("provider", provider);
        if (currency != null) result.put("currency", currency);
        result.put("start_date", start.toString());
        result.put("end_date", end.toString());
        result.set("rows", rows);
        result.put("row_count", rows != null && rows.isArray() ? rows.size() : (rows == null || rows.isMissingNode() ? 0 : 1));
        result.put("source", source);
        result.put("ledger_imported", false);
        return result;
    }

    private void validateRange(LocalDate start, LocalDate end, int maxDays) {
        if (start == null || end == null || end.isBefore(start) || end.isAfter(LocalDate.now())
                || start.isBefore(end.minusDays(maxDays - 1L))) {
            throw new IllegalArgumentException("Report date range must be within the provider's last " + maxDays + " days and cannot end in the future");
        }
    }
    private String clean(String value) { return value == null ? "" : value.trim(); }
}
