package in.ventureone;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Explicit post-entitlement acknowledgement and read-only voided-purchase reconciliation. */
@RestController
@RequestMapping("/api/integrations/google-play")
public class GooglePlayLifecycleController {
    private final GooglePlayPurchaseVerifier verifier;
    private final JdbcTemplate jdbc;
    private final String ingestKey;

    public GooglePlayLifecycleController(GooglePlayPurchaseVerifier verifier, JdbcTemplate jdbc,
            @Value("${VENTURE_INGEST_API_KEY:}") String ingestKey) {
        this.verifier = verifier;
        this.jdbc = jdbc;
        this.ingestKey = ingestKey == null ? "" : ingestKey;
    }

    @PostMapping("/acknowledge")
    public ResponseEntity<?> acknowledge(
            @RequestHeader(value = "X-Venture-Ingest-Key", required = false) String supplied,
            @RequestBody Map<String, Object> body) throws Exception {
        if (!authorized(supplied)) return unauthorized();
        String packageName = value(body, "package_name");
        String productId = value(body, "product_id");
        String purchaseToken = value(body, "purchase_token");
        String purchaseType = value(body, "purchase_type").toLowerCase();
        boolean entitlementGranted = Boolean.TRUE.equals(body.get("entitlement_granted"));
        if (!entitlementGranted) return ResponseEntity.badRequest()
                .body(Map.of("error", "entitlement_granted=true is required; grant entitlement before acknowledgement"));
        if (packageName.isBlank() || productId.isBlank() || productId.length() > 200
                || purchaseToken.isBlank() || purchaseToken.length() > 4096
                || !("product".equals(purchaseType) || "subscription".equals(purchaseType))) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid package, product, token, or purchase type"));
        }

        JsonNode verified = "product".equals(purchaseType)
                ? verifier.verifyProduct(packageName, productId, purchaseToken)
                : verifier.verifySubscription(packageName, purchaseToken);
        if ("product".equals(purchaseType)) {
            if (verified.path("purchaseState").asInt(-1) != 0) {
                return ResponseEntity.unprocessableEntity().body(Map.of("error", "Only a completed purchase can be acknowledged"));
            }
            String verifiedProduct = verified.path("productId").asText("");
            if (!verifiedProduct.isBlank() && !productId.equals(verifiedProduct)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Verified product does not match request"));
            }
            if (verified.path("acknowledgementState").asInt(0) == 1) {
                return ResponseEntity.ok(Map.of("acknowledged", true, "already_acknowledged", true));
            }
            verifier.acknowledgeProduct(packageName, productId, purchaseToken);
        } else {
            String state = verified.path("subscriptionState").asText("");
            if (!("SUBSCRIPTION_STATE_ACTIVE".equals(state)
                    || "SUBSCRIPTION_STATE_IN_GRACE_PERIOD".equals(state))) {
                return ResponseEntity.unprocessableEntity().body(Map.of("error", "Only active or grace-period subscriptions can be acknowledged"));
            }
            boolean productFound = false;
            JsonNode items = verified.path("lineItems");
            if (items.isArray()) for (JsonNode item : items) {
                if (productId.equals(item.path("productId").asText(""))) productFound = true;
            }
            if (!productFound) return ResponseEntity.badRequest().body(Map.of("error", "Product is not present in verified subscription"));
            if ("ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED".equals(
                    verified.path("acknowledgementState").asText(""))) {
                return ResponseEntity.ok(Map.of("acknowledged", true, "already_acknowledged", true));
            }
            verifier.acknowledgeSubscription(packageName, productId, purchaseToken);
        }
        return ResponseEntity.ok(Map.of("acknowledged", true, "already_acknowledged", false,
                "purchase_type", purchaseType, "product_id", productId));
    }

    @GetMapping("/voided-purchases")
    public ResponseEntity<?> reconcileVoidedPurchases(
            @RequestHeader(value = "X-Venture-Ingest-Key", required = false) String supplied,
            @RequestParam("package_name") String packageName,
            @RequestParam("start_time_millis") long startTimeMillis,
            @RequestParam("end_time_millis") long endTimeMillis,
            @RequestParam(value = "product_type", required = false) Integer productType,
            @RequestParam(value = "page_token", required = false) String pageToken,
            @RequestParam(value = "max_results", defaultValue = "1000") int maxResults) throws Exception {
        if (!authorized(supplied)) return unauthorized();
        if (productType != null && productType != 1 && productType != 2) {
            return ResponseEntity.badRequest().body(Map.of("error", "product_type must be 1 (in-app) or 2 (subscription)"));
        }
        if (pageToken != null && pageToken.length() > 2048) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid page token"));
        }
        JsonNode result = verifier.listVoidedPurchases(packageName, startTimeMillis, endTimeMillis,
                productType, pageToken, maxResults);
        ensureVoidedTable();
        List<Map<String, Object>> items = new ArrayList<>();
        JsonNode purchases = result.path("voidedPurchases");
        if (purchases.isArray()) for (JsonNode purchase : purchases) {
            String token = purchase.path("purchaseToken").asText("");
            String orderId = purchase.path("orderId").asText("");
            String productId = purchase.path("productId").asText("");
            long voidedMillis = purchase.path("voidedTimeMillis").asLong(0);
            if (token.isBlank() || voidedMillis <= 0) continue;
            String tokenHash = sha256(token);
            String recordId = sha256(packageName + ":" + tokenHash + ":" + orderId + ":" + voidedMillis);
            int inserted = jdbc.update("""
                INSERT INTO venture_google_play_voided_purchases
                  (record_id, package_name, product_id, order_id, purchase_token_sha256,
                   product_type, voided_reason, voided_at, first_seen_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                ON CONFLICT (record_id) DO NOTHING
                """, recordId, packageName, blankToNull(productId), blankToNull(orderId), tokenHash,
                    purchase.path("productType").asInt(0), purchase.path("voidedReason").asInt(-1),
                    java.sql.Timestamp.from(Instant.ofEpochMilli(voidedMillis)));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("product_id", productId);
            item.put("order_id", orderId);
            item.put("voided_time_millis", voidedMillis);
            item.put("product_type", purchase.path("productType").asInt(0));
            item.put("voided_reason", purchase.path("voidedReason").asInt(-1));
            item.put("duplicate", inserted == 0);
            items.add(item);
        }
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("reconciled_count", items.size());
        response.put("voided_purchases", items);
        response.put("next_page_token", result.path("token").asText(""));
        response.put("revenue_adjusted", false);
        response.put("note", "Voided purchases are recorded in a separate ledger. No refund amount is inferred and existing revenue rows are not modified.");
        return ResponseEntity.ok(response);
    }

    private void ensureVoidedTable() {
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS venture_google_play_voided_purchases (
              record_id CHAR(64) PRIMARY KEY,
              package_name VARCHAR(255) NOT NULL,
              product_id VARCHAR(200),
              order_id VARCHAR(255),
              purchase_token_sha256 CHAR(64) NOT NULL,
              product_type INTEGER NOT NULL,
              refund_type INTEGER NOT NULL,
              voided_at TIMESTAMPTZ NOT NULL,
              first_seen_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
            )
            """);
    }
    private boolean authorized(String supplied) {
        return ingestKey.length() >= 32 && supplied != null
                && MessageDigest.isEqual(ingestKey.getBytes(StandardCharsets.UTF_8),
                    supplied.getBytes(StandardCharsets.UTF_8));
    }
    private ResponseEntity<?> unauthorized() {
        return ResponseEntity.status(401).body(Map.of("error", "Invalid integration credentials"));
    }
    private String value(Map<String, Object> body, String key) {
        Object v = body.get(key);
        return v == null ? "" : String.valueOf(v).trim();
    }
    private String sha256(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
    }
    private Object blankToNull(String value) { return value == null || value.isBlank() ? null : value; }
}
