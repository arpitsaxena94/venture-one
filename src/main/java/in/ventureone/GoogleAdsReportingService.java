package in.ventureone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.UserCredentials;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriUtils;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** Read-only reporting adapters. These endpoints never write synthetic revenue events. */
@Service
public class GoogleAdsReportingService {
    private static final String ADMOB_SCOPE = "https://www.googleapis.com/auth/admob.report";
    private static final String AD_MANAGER_SCOPE = "https://www.googleapis.com/auth/admanager.readonly";
    private final String admobPublisherId;
    private final String adManagerNetworkCode;
    private final String adManagerReportId;
    private final UserCredentials admobCredentials;
    private final GoogleCredentials adManagerCredentials;
    private final RestTemplate http = new RestTemplate();
    private final ObjectMapper mapper = new ObjectMapper();

    public GoogleAdsReportingService(
            @Value("${GOOGLE_ADMOB_PUBLISHER_ID:}") String admobPublisherId,
            @Value("${GOOGLE_ADMOB_OAUTH_CLIENT_ID:}") String admobClientId,
            @Value("${GOOGLE_ADMOB_OAUTH_CLIENT_SECRET:}") String admobClientSecret,
            @Value("${GOOGLE_ADMOB_OAUTH_REFRESH_TOKEN:}") String admobRefreshToken,
            @Value("${GOOGLE_AD_MANAGER_NETWORK_CODE:}") String adManagerNetworkCode,
            @Value("${GOOGLE_AD_MANAGER_REPORT_ID:}") String adManagerReportId,
            @Value("${GOOGLE_AD_MANAGER_SERVICE_ACCOUNT_JSON_BASE64:}") String adManagerServiceAccount) throws Exception {
        this.admobPublisherId = clean(admobPublisherId);
        this.adManagerNetworkCode = clean(adManagerNetworkCode);
        this.adManagerReportId = clean(adManagerReportId);
        this.admobCredentials = !blank(admobClientId) && !blank(admobClientSecret) && !blank(admobRefreshToken)
                ? UserCredentials.newBuilder().setClientId(admobClientId.trim())
                    .setClientSecret(admobClientSecret.trim()).setRefreshToken(admobRefreshToken.trim()).build()
                    : null;
        if (!blank(adManagerServiceAccount)) {
            byte[] json = Base64.getDecoder().decode(adManagerServiceAccount.trim());
            this.adManagerCredentials = GoogleCredentials.fromStream(new ByteArrayInputStream(json))
                    .createScoped(List.of(AD_MANAGER_SCOPE));
        } else this.adManagerCredentials = null;
    }

    public boolean admobConfigured() {
        return !admobPublisherId.isBlank() && admobCredentials != null;
    }
    public boolean adManagerConfigured() {
        return !adManagerNetworkCode.isBlank() && !adManagerReportId.isBlank() && adManagerCredentials != null;
    }

    public JsonNode admobReport(LocalDate start, LocalDate end) throws Exception {
        if (!admobConfigured()) throw new IllegalStateException("AdMob reporting credentials are not configured");
        validateRange(start, end);
        String parent = "accounts/" + UriUtils.encodePathSegment(admobPublisherId, StandardCharsets.UTF_8);
        ObjectNode spec = mapper.createObjectNode();
        ObjectNode range = spec.putObject("dateRange");
        writeDate(range.putObject("startDate"), start);
        writeDate(range.putObject("endDate"), end);
        spec.putArray("dimensions").add("DATE").add("APP");
        spec.putArray("metrics").add("ESTIMATED_EARNINGS").add("IMPRESSIONS").add("CLICKS");
        ObjectNode localization = spec.putObject("localizationSettings");
        localization.put("currencyCode", "USD");
        localization.put("languageCode", "en-US");
        ObjectNode request = mapper.createObjectNode();\n        request.set("reportSpec", spec);
        String url = "https://admob.googleapis.com/v1/" + parent + "/networkReport:generate";
        ResponseEntity<String> response = http.exchange(url, HttpMethod.POST,
                new HttpEntity<>(request, googleHeaders(admobCredentials)), String.class);
        ArrayNode rows = mapper.createArrayNode();
        JsonNode parsed = mapper.readTree(response.getBody());
        if (parsed != null && parsed.isArray()) {
            for (JsonNode part : parsed) if (part.has("row")) rows.add(part.get("row"));
        } else if (parsed != null && parsed.has("row")) rows.add(parsed.get("row"));
        ObjectNode result = mapper.createObjectNode();
        result.put("provider", "ADMOB");
        result.put("currency", "USD");
        result.put("start_date", start.toString());
        result.put("end_date", end.toString());
        result.put("row_count", rows.size());
        result.set("rows", rows);
        result.put("source", "Google AdMob Network Report API");
        return result;
    }

    public JsonNode runAdManagerReport() throws Exception {
        if (!adManagerConfigured()) throw new IllegalStateException("Google Ad Manager reporting credentials are not configured");
        String resource = "networks/" + UriUtils.encodePathSegment(adManagerNetworkCode, StandardCharsets.UTF_8)
                + "/reports/" + UriUtils.encodePathSegment(adManagerReportId, StandardCharsets.UTF_8);
        String url = "https://admanager.googleapis.com/v1/" + resource + ":run";
        JsonNode started = mapper.readTree(http.exchange(url, HttpMethod.POST,
                new HttpEntity<>(mapper.createObjectNode(), googleHeaders(adManagerCredentials)), String.class).getBody());
        String operation = started.path("name").asText("");
        if (operation.isBlank() || !operation.startsWith("networks/" + adManagerNetworkCode + "/operations/reports/runs/")) {
            throw new IllegalStateException("Google Ad Manager returned an invalid report operation");
        }
        ObjectNode response = mapper.createObjectNode();
        response.put("provider", "GOOGLE_AD_MANAGER");
        response.put("operation", operation);
        response.put("status", "RUNNING");
        response.put("poll_endpoint", "/api/integrations/google-ad-manager/report/runs/"
                + operation.substring(operation.lastIndexOf('/') + 1));
        response.put("source", "Google Ad Manager Interactive Reports API");
        return response;
    }

    public JsonNode getAdManagerReportRun(String operationId, String pageToken) throws Exception {
        if (!adManagerConfigured()) throw new IllegalStateException("Google Ad Manager reporting credentials are not configured");
        if (operationId == null || !operationId.matches("[A-Za-z0-9_-]{1,80}")) {
            throw new IllegalArgumentException("Invalid report operation ID");
        }
        String operation = "networks/" + adManagerNetworkCode + "/operations/reports/runs/" + operationId;
        JsonNode status = mapper.readTree(http.exchange("https://admanager.googleapis.com/v1/" + operation,
                HttpMethod.GET, new HttpEntity<>(googleHeaders(adManagerCredentials)), String.class).getBody());
        ObjectNode result = mapper.createObjectNode();
        result.put("provider", "GOOGLE_AD_MANAGER");
        result.put("done", status.path("done").asBoolean(false));
        if (!status.path("done").asBoolean(false)) {
            result.set("metadata", status.path("metadata"));
            result.put("status", "RUNNING");
            return result;
        }
        if (status.has("error")) {
            result.set("error", status.get("error"));
            result.put("status", "FAILED");
            return result;
        }
        String resultName = status.path("response").path("reportResult").asText("");
        String expectedPrefix = "networks/" + adManagerNetworkCode + "/reports/" + adManagerReportId + "/results/";
        if (!resultName.startsWith(expectedPrefix)) throw new IllegalStateException("Google Ad Manager returned an unexpected report result");
        String rowsUrl = "https://admanager.googleapis.com/v1/" + resultName + ":fetchRows?pageSize=1000";
        if (pageToken != null && !pageToken.isBlank()) {
            rowsUrl += "&pageToken=" + UriUtils.encodeQueryParam(pageToken, StandardCharsets.UTF_8);
        }
        JsonNode rows = mapper.readTree(http.exchange(rowsUrl, HttpMethod.GET,
                new HttpEntity<>(googleHeaders(adManagerCredentials)), String.class).getBody());
        result.put("status", "COMPLETED");
        result.put("result_resource", resultName);
        result.set("report_rows", rows.path("rows"));
        result.put("next_page_token", rows.path("nextPageToken").asText(""));
        result.put("source", "Google Ad Manager Interactive Reports API");
        return result;
    }

    private HttpHeaders googleHeaders(GoogleCredentials credentials) throws Exception {
        credentials.refreshIfExpired();
        if (credentials.getAccessToken() == null) credentials.refreshAccessToken();
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(credentials.getAccessToken().getTokenValue());
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        return headers;
    }
    private void validateRange(LocalDate start, LocalDate end) {
        if (start == null || end == null || end.isBefore(start) || end.isAfter(LocalDate.now())
                || start.isBefore(end.minusDays(90))) throw new IllegalArgumentException("Report date range must be within the last 90 days and cannot end in the future");
    }
    private void writeDate(ObjectNode node, LocalDate date) {
        node.put("year", date.getYear()); node.put("month", date.getMonthValue()); node.put("day", date.getDayOfMonth());
    }
    private boolean blank(String value) { return value == null || value.isBlank(); }
    private String clean(String value) { return value == null ? "" : value.trim(); }
}
