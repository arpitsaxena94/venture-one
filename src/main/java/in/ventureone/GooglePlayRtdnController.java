package in.ventureone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.TokenVerifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

/**
 * Authenticated Google Play Real-time Developer Notifications (Pub/Sub push)
 * receiver. Notifications are state-change hints, not proof of payment.
 */
@RestController
@RequestMapping("/api/webhooks/google-play")
public class GooglePlayRtdnController {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final GooglePlayPurchaseVerifier verifier;
    private final String packageName;
    private final String audience;
    private final String serviceAccountEmail;
    private final TokenVerifier tokenVerifier;

    public GooglePlayRtdnController(JdbcTemplate jdbc, ObjectMapper mapper,
            GooglePlayPurchaseVerifier verifier,
            @Value("${GOOGLE_PLAY_PACKAGE_NAME:}") String packageName,
            @Value("${GOOGLE_PLAY_PUBSUB_AUDIENCE:}") String audience,
            @Value("${GOOGLE_PLAY_PUBSUB_SERVICE_ACCOUNT_EMAIL:}") String serviceAccountEmail) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.verifier = verifier;
        this.packageName = packageName == null ? "" : packageName.trim();
        this.audience = audience == null ? "" : audience.trim();
        this.serviceAccountEmail = serviceAccountEmail == null ? "" : serviceAccountEmail.trim();
        this.tokenVerifier = this.audience.isBlank() ? null : TokenVerifier.newBuilder()
                .setAudience(this.audience).setIssuer("https://accounts.google.com").build();
    }

    @PostMapping("/rtdn")
    public ResponseEntity<?> receive(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody Map<String, Object> envelope) {
        if (tokenVerifier == null || serviceAccountEmail.isBlank() || !verifier.isConfigured()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "Google Play RTDN is not configured"));
        }
        try {
            String jwt = authorization != null && authorization.startsWith("Bearer ")
                    ? authorization.substring(7).trim() : "";
            if (jwt.isBlank()) return unauthorized();
            var signed = tokenVerifier.verify(jwt);
            var claims = signed.getPayload();
            Object email = claims.get("email");
            Object emailVerified = claims.get("email_verified");
            if (email == null || !serviceAccountEmail.equalsIgnoreCase(String.valueOf(email))
                    || !Boolean.parseBoolean(String.valueOf(emailVerified))) return unauthorized();

            JsonNode message = mapper.valueToTree(envelope).path("message");
            String messageId = message.path("messageId").asText("").trim();
            String encodedData = message.path("data").asText("").trim();
            if (messageId.isBlank() || messageId.length() > 200 || encodedData.isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Invalid Pub/Sub push envelope"));
            }
            JsonNode notification = mapper.readTree(Base64.getDecoder().decode(encodedData));
            if (notification.has("testNotification")) {
                return ResponseEntity.ok(Map.of("acknowledged", true, "test_notification", true));
            }
            String incomingPackage = notification.path("packageName").asText("");
            if (incomingPackage.isBlank() || !packageName.equals(incomingPackage)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Package name does not match configured app"));
            }
            JsonNode sub = notification.path("subscriptionNotification");
            JsonNode product = notification.path("oneTimeProductNotification");
            String purchaseToken = sub.path("purchaseToken").asText("");
            String productId = sub.path("subscriptionId").asText("");
            String kind = "subscription";
            int notificationType = sub.path("notificationType").asInt(-1);
            if (purchaseToken.isBlank() || productId.isBlank()) {
                purchaseToken = product.path("purchaseToken").asText("");
                productId = product.path("sku").asText("");
                notificationType = product.path("notificationType").asInt(-1);
                kind = "product";
            }
            if (purchaseToken.isBlank() || purchaseToken.length() > 4096
                    || productId.isBlank() || productId.length() > 200) {
                return ResponseEntity.badRequest().body(Map.of("error", "Unsupported or incomplete RTDN payload"));
            }

            // RTDN is only a hint. Re-query Google before recording its latest state.
            JsonNode verified = "subscription".equals(kind)
                    ? verifier.verifySubscription(packageName, purchaseToken)
                    : verifier.verifyProduct(packageName, productId, purchaseToken);
            String purchaseState;
            String orderId;
            if ("subscription".equals(kind)) {
                purchaseState = verified.path("subscriptionState").asText("UNKNOWN");
                orderId = verified.path("latestOrderId").asText("");
                boolean productFound = false;
                JsonNode items = verified.path("lineItems");
                if (items.isArray()) for (JsonNode item : items) {
                    if (productId.equals(item.path("productId").asText(""))) {
                        productFound = true;
                        String expiry = item.path("expiryTime").asText("");
                        if (!expiry.isBlank() && !Instant.parse(expiry).isAfter(Instant.now())) {
                            purchaseState = "EXPIRED";
                        }
                    }
                }
                if (!productFound) purchaseState = "PRODUCT_NOT_PRESENT";
            } else {
                int state = verified.path("purchaseState").asInt(-1);
                purchaseState = state == 0 ? "PURCHASED" : state == 1 ? "CANCELED" : "PENDING_OR_UNKNOWN";
                orderId = verified.path("orderId").asText("");
                String apiProduct = verified.path("productId").asText("");
                if (!apiProduct.isBlank() && !productId.equals(apiProduct)) {
                    return ResponseEntity.badRequest().body(Map.of("error", "Verified product does not match notification"));
                }
            }

            ensureTable();
            String tokenHash = sha256(purchaseToken);
            String eventType = "subscription".equals(kind)
                    ? "subscription_notification_" + notificationType
                    : "one_time_product_notification_" + notificationType;
            String occurredAt = notification.path("eventTimeMillis").asText("");
            Instant eventTime = occurredAt.matches("\\d{1,20}") && Long.parseLong(occurredAt) > 0
                    ? Instant.ofEpochMilli(Long.parseLong(occurredAt)) : Instant.now();
            int inserted = jdbc.update("""
                INSERT INTO venture_google_play_notifications
                  (message_id, package_name, product_id, notification_kind, notification_type,
                   purchase_token_sha256, purchase_state, order_id, event_time, received_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (message_id) DO NOTHING
                """, messageId, packageName, productId, kind, notificationType, tokenHash,
                    purchaseState, orderId.isBlank() ? null : orderId,
                    java.sql.Timestamp.from(eventTime));
            return ResponseEntity.ok(Map.of("acknowledged", true, "duplicate", inserted == 0,
                    "purchase_state_refreshed", true, "purchase_state", purchaseState,
                    "notification_type", notificationType));
        } catch (TokenVerifier.VerificationException | IllegalArgumentException ex) {
            return unauthorized();
        } catch (Exception ex) {
            // Non-2xx makes Pub/Sub retry transient processing failures.
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "RTDN processing failed; Pub/Sub may retry"));
        }
    }

    private void ensureTable() {
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS venture_google_play_notifications (
              message_id VARCHAR(200) PRIMARY KEY,
              package_name VARCHAR(255) NOT NULL,
              product_id VARCHAR(200) NOT NULL,
              notification_kind VARCHAR(32) NOT NULL,
              notification_type INTEGER NOT NULL,
              purchase_token_sha256 CHAR(64) NOT NULL,
              purchase_state VARCHAR(80) NOT NULL,
              order_id VARCHAR(255),
              event_time TIMESTAMPTZ NOT NULL,
              received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
            )
            """);
    }

    private ResponseEntity<?> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Invalid Pub/Sub identity token"));
    }

    private String sha256(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
    }
}
