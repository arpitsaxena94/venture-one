package in.ventureone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.GoogleCredentials;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriUtils;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Server-side Google Play Developer API verifier. Service-account credentials
 * are loaded only from the server environment and never returned to clients.
 */
@Service
public class GooglePlayPurchaseVerifier {
    private static final String SCOPE = "https://www.googleapis.com/auth/androidpublisher";
    private final String packageName;
    private final GoogleCredentials credentials;
    private final RestTemplate http = new RestTemplate();
    private final ObjectMapper mapper = new ObjectMapper();

    public GooglePlayPurchaseVerifier(
            @Value("${GOOGLE_PLAY_PACKAGE_NAME:}") String packageName,
            @Value("${GOOGLE_PLAY_SERVICE_ACCOUNT_JSON_BASE64:}") String serviceAccountBase64) throws Exception {
        this.packageName = packageName == null ? "" : packageName.trim();
        if (serviceAccountBase64 == null || serviceAccountBase64.isBlank()) {
            this.credentials = null;
        } else {
            byte[] json = Base64.getDecoder().decode(serviceAccountBase64.trim());
            this.credentials = GoogleCredentials.fromStream(new ByteArrayInputStream(json)).createScoped(List.of(SCOPE));
        }
    }

    public boolean isConfigured() {
        return !packageName.isBlank() && credentials != null;
    }

    public JsonNode verifyProduct(String requestedPackage, String productId, String purchaseToken) throws Exception {
        requireConfigured(requestedPackage);
        String url = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/"
                + UriUtils.encodePathSegment(packageName, StandardCharsets.UTF_8)
                + "/purchases/products/"
                + UriUtils.encodePathSegment(productId, StandardCharsets.UTF_8)
                + "/tokens/"
                + UriUtils.encodePathSegment(purchaseToken, StandardCharsets.UTF_8);
        return get(url);
    }

    public JsonNode verifySubscription(String requestedPackage, String purchaseToken) throws Exception {
        requireConfigured(requestedPackage);
        String url = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/"
                + UriUtils.encodePathSegment(packageName, StandardCharsets.UTF_8)
                + "/purchases/subscriptionsv2/tokens/"
                + UriUtils.encodePathSegment(purchaseToken, StandardCharsets.UTF_8);
        return get(url);
    }

    public void acknowledgeProduct(String requestedPackage, String productId, String purchaseToken) throws Exception {
        requireConfigured(requestedPackage);
        String url = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/"
                + UriUtils.encodePathSegment(packageName, StandardCharsets.UTF_8)
                + "/purchases/products/" + UriUtils.encodePathSegment(productId, StandardCharsets.UTF_8)
                + "/tokens/" + UriUtils.encodePathSegment(purchaseToken, StandardCharsets.UTF_8)
                + ":acknowledge";
        post(url, Map.of());
    }

    public void acknowledgeSubscription(String requestedPackage, String subscriptionId, String purchaseToken) throws Exception {
        requireConfigured(requestedPackage);
        String url = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/"
                + UriUtils.encodePathSegment(packageName, StandardCharsets.UTF_8)
                + "/purchases/subscriptions/" + UriUtils.encodePathSegment(subscriptionId, StandardCharsets.UTF_8)
                + "/tokens/" + UriUtils.encodePathSegment(purchaseToken, StandardCharsets.UTF_8)
                + ":acknowledge";
        post(url, Map.of());
    }

    public JsonNode listVoidedPurchases(String requestedPackage, long startTimeMillis, long endTimeMillis,
            Integer productType, String pageToken, int maxResults) throws Exception {
        requireConfigured(requestedPackage);
        if (startTimeMillis <= 0 || endTimeMillis < startTimeMillis || maxResults < 1 || maxResults > 1000) {
            throw new IllegalArgumentException("Invalid voided-purchase query range or page size");
        }
        StringBuilder url = new StringBuilder("https://androidpublisher.googleapis.com/androidpublisher/v3/applications/")
                .append(UriUtils.encodePathSegment(packageName, StandardCharsets.UTF_8))
                .append("/purchases/voidedpurchases?startTime=").append(startTimeMillis)
                .append("&endTime=").append(endTimeMillis).append("&maxResults=").append(maxResults);
        if (productType != null) url.append("&type=").append(productType);
        if (pageToken != null && !pageToken.isBlank()) {
            url.append("&token=").append(UriUtils.encodeQueryParam(pageToken, StandardCharsets.UTF_8));
        }
        return get(url.toString());
    }

    private void post(String url, Map<String, Object> body) throws Exception {
        credentials.refreshIfExpired();
        String accessToken = credentials.getAccessToken() == null
                ? credentials.refreshAccessToken().getTokenValue()
                : credentials.getAccessToken().getTokenValue();
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        headers.setContentType(MediaType.APPLICATION_JSON);
        try {
            http.exchange(url, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404 || ex.getStatusCode().value() == 400) {
                throw new IllegalArgumentException("Google Play rejected the acknowledgement request");
            }
            throw new IllegalStateException("Google Play acknowledgement service returned HTTP " + ex.getStatusCode().value());
        }
    }

    private void requireConfigured(String requestedPackage) {
        if (!isConfigured()) throw new IllegalStateException("Google Play verification is not configured");
        if (!packageName.equals(requestedPackage)) throw new IllegalArgumentException("Package name does not match configured Google Play app");
    }

    private JsonNode get(String url) throws Exception {
        credentials.refreshIfExpired();
        String accessToken = credentials.getAccessToken() == null
                ? credentials.refreshAccessToken().getTokenValue()
                : credentials.getAccessToken().getTokenValue();
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        try {
            ResponseEntity<String> response = http.exchange(url, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            return mapper.readTree(response.getBody());
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404 || ex.getStatusCode().value() == 400) {
                throw new IllegalArgumentException("Google Play did not recognize this purchase token/product");
            }
            throw new IllegalStateException("Google Play verification service returned HTTP " + ex.getStatusCode().value());
        }
    }
}
