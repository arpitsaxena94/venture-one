package in.ventureone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/** Verifies purchase tokens directly with Google before recording an event. */
@RestController
@RequestMapping("/api/integrations/google-play")
public class GooglePlayPurchaseController {
    private final GooglePlayPurchaseVerifier verifier;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final String ingestKey;

    public GooglePlayPurchaseController(GooglePlayPurchaseVerifier verifier, JdbcTemplate jdbc,
            ObjectMapper mapper, @Value("${VENTURE_INGEST_API_KEY:}") String ingestKey) {
        this.verifier = verifier;
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.ingestKey = ingestKey == null ? "" : ingestKey;
    }

    @PostMapping("/verify")
    public ResponseEntity<?> verify(
            @RequestHeader(value = "X-Venture-Ingest-Key", required = false) String supplied,
            @RequestBody Map<String, Object> body) throws Exception {
        if (ingestKey.length() < 32 || supplied == null ||
                !MessageDigest.isEqual(ingestKey.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(401).body(Map.of("error", "Invalid integration credentials"));
        }

        String sourceApp = value(body, "source_app");
        String packageName = value(body, "package_name");
        String productId = value(body, "product_id");
        String purchaseToken = value(body, "purchase_token");
        String purchaseType = value(body, "purchase_type").toLowerCase();
        if (sourceApp.isBlank() || sourceApp.length() > 120 || packageName.isBlank() ||
                productId.isBlank() || productId.length() > 200 || purchaseToken.isBlank() ||
                purchaseToken.length() > 4096 ||
                !("product".equals(purchaseType) || "subscription".equals(purchaseType))) {
            return ResponseEntity.badRequest().body(Map.of("error", "source_app, package_name, product_id, purchase_token and purchase_type are required"));
        }

        JsonNode verified = "subscription".equals(purchaseType)
                ? verifier.verifySubscription(packageName, purchaseToken)
                : verifier.verifyProduct(packageName, productId, purchaseToken);

        String verifiedProduct = productId;
        String orderId = "";
        String status;
        Instant occurredAt = Instant.now();
        boolean valid;
        if ("product".equals(purchaseType)) {
            valid = verified.path("purchaseState").asInt(-1) == 0;
            status = valid ? "purchased" : "pending";
            String apiProduct = text(verified.path("productId"));
            if (!apiProduct.isBlank() && !productId.equals(apiProduct)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Verified product ID does not match requested product"));
            }
            orderId = text(verified.path("orderId"));
            long millis = verified.path("purchaseTimeMillis").asLong(0);
            if (millis > 0) occurredAt = Instant.ofEpochMilli(millis);
        } else {
            String state = text(verified.path("subscriptionState"));
            valid = "SUBSCRIPTION_STATE_ACTIVE".equals(state) || "SUBSCRIPTION_STATE_IN_GRACE_PERIOD".equals(state);
            status = valid ? "purchased" : "pending";
            JsonNode items = verified.path("lineItems");
            boolean requestedProductFound = false;
            if (items.isArray()) {
                for (JsonNode item : items) {
                    if (!productId.equals(text(item.path("productId")))) continue;
                    requestedProductFound = true;
                    verifiedProduct = productId;
                    String expiry = text(item.path("expiryTime"));
                    if (!expiry.isBlank() && !Instant.parse(expiry).isAfter(Instant.now())) valid = false;
                }
            }
            if (!requestedProductFound) {
                return ResponseEntity.badRequest().body(Map.of("error", "Requested product is not present in the verified subscription"));
            }
            orderId = text(verified.path("latestOrderId"));
        }

        if (!valid) {
            return ResponseEntity.ok(Map.of("verified", true, "entitled", false, "status", status,
                    "message", "Google Play reports this purchase as pending, canceled, expired, or inactive"));
        }

        String tokenHash = sha256(purchaseToken);
        String eventId = "google-play:" + sha256(packageName + ":" + verifiedProduct + ":" + tokenHash);
        Map<String, Object> stored = new LinkedHashMap<>();
        stored.put("source_app", sourceApp);
        stored.put("provider", "GOOGLE_PLAY");
        stored.put("provider_event_id", eventId);
        stored.put("event_type", "purchase_verified");
        stored.put("product_id", verifiedProduct);
        stored.put("order_id", orderId);
        stored.put("purchase_type", purchaseType);
        stored.put("purchase_token_sha256", tokenHash);
        stored.put("status", status);
        stored.put("revenue_stream", "premium");
        stored.put("amount_minor", null);
        stored.put("currency", "XXX");
        stored.put("occurred_at", occurredAt.toString());

        int inserted = jdbc.update("""
            INSERT INTO venture_revenue_events
              (source_app, provider, provider_event_id, event_type, order_id, payment_id,
               product_id, amount_minor, currency, status, occurred_at, payload, revenue_stream)
            VALUES (?, 'GOOGLE_PLAY', ?, 'purchase_verified', ?, ?, ?, NULL, 'XXX', 'purchased', ?, CAST(? AS jsonb), 'premium')
            ON CONFLICT (provider, provider_event_id) DO NOTHING
            """,
            sourceApp, eventId, blankToNull(orderId), tokenHash, verifiedProduct,
            Timestamp.from(occurredAt), mapper.writeValueAsString(stored));

        return ResponseEntity.ok(Map.of("verified", true, "entitled", true, "duplicate", inserted == 0,
                "product_id", verifiedProduct, "order_id", orderId, "purchase_type", purchaseType,
                "amount_recorded", false,
                "message", "Purchase verified with Google Play. Revenue amount is not inferred from client data."));
    }

    private String value(Map<String, Object> body, String key) {
        Object v = body.get(key);
        return v == null ? "" : String.valueOf(v).trim();
    }
    private String text(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() ? "" : node.asText("").trim();
    }
    private String sha256(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }
    private Object blankToNull(String value) { return value == null || value.isBlank() ? null : value; }
}
