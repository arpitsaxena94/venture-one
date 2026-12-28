package in.ventureone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Stripe webhook receiver. Verifies Stripe-Signature before parsing or persisting. */
@RestController
@RequestMapping("/api/webhooks/stripe")
public class StripeWebhookController {
    private static final long SIGNATURE_TOLERANCE_SECONDS = 300;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final String webhookSecret;

    public StripeWebhookController(JdbcTemplate jdbc, ObjectMapper mapper,
            @Value("${STRIPE_WEBHOOK_SECRET:}") String webhookSecret) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.webhookSecret = webhookSecret == null ? "" : webhookSecret;
    }

    @PostMapping
    public ResponseEntity<?> receive(
            @RequestHeader(value = "Stripe-Signature", required = false) String signature,
            @RequestBody String rawBody) throws Exception {
        if (webhookSecret.isBlank() || signature == null || !validSignature(rawBody, signature, Instant.now().getEpochSecond())) {
            return ResponseEntity.status(401).body(Map.of("error", "Invalid Stripe webhook signature"));
        }

        JsonNode root = mapper.readTree(rawBody);
        String eventId = text(root.path("id"));
        String event = text(root.path("type"));
        JsonNode entity = root.path("data").path("object");
        if (eventId.isBlank() || eventId.length() > 240) {
            return ResponseEntity.badRequest().body(Map.of("error", "Missing or invalid Stripe event id"));
        }

        String status;
        String eventType = event;
        long amountMinor;
        String paymentId;
        if ("payment_intent.succeeded".equals(event)) {
            status = "succeeded";
            amountMinor = entity.path("amount_received").asLong(entity.path("amount").asLong(-1));
            paymentId = text(entity.path("id"));
        } else if ("invoice.paid".equals(event)) {
            status = "succeeded";
            amountMinor = entity.path("amount_paid").asLong(-1);
            paymentId = text(entity.path("payment_intent"));
            if (paymentId.isBlank()) paymentId = text(entity.path("id"));
        } else if ("refund.updated".equals(event) && "succeeded".equals(text(entity.path("status")))) {
            status = "refunded";
            amountMinor = entity.path("amount").asLong(-1);
            paymentId = text(entity.path("payment_intent"));
            if (paymentId.isBlank()) paymentId = text(entity.path("charge"));
        } else {
            return ResponseEntity.ok(Map.of("accepted", false, "ignored", true, "reason", "Unsupported Stripe event"));
        }

        JsonNode metadata = entity.path("metadata");
        if (metadata.isMissingNode() || metadata.isNull() || metadata.isEmpty()) {
            metadata = entity.path("subscription_details").path("metadata");
        }
        String sourceApp = text(metadata.path("source_app"));
        if (sourceApp.isBlank()) sourceApp = text(metadata.path("project_key"));
        String productId = text(metadata.path("product_id"));
        String revenueStream = text(metadata.path("revenue_stream")).toLowerCase();
        if (revenueStream.isBlank()) revenueStream = "premium";
        String currency = text(entity.path("currency")).toUpperCase();

        if (sourceApp.isBlank() || sourceApp.length() > 120 || paymentId.isBlank() ||
                amountMinor < 0 || !currency.matches("[A-Z]{3}") ||
                !("ads".equals(revenueStream) || "premium".equals(revenueStream) || "other".equals(revenueStream))) {
            return ResponseEntity.badRequest().body(Map.of("error", "Stripe event requires valid source_app/project_key metadata, payment reference, amount, currency, and revenue_stream"));
        }

        Map<String, Object> stored = new LinkedHashMap<>();
        stored.put("source_app", sourceApp);
        stored.put("provider", "STRIPE");
        stored.put("provider_event_id", eventId);
        stored.put("event_type", eventType);
        stored.put("payment_id", paymentId);
        stored.put("product_id", productId.isBlank() ? "stripe" : productId);
        stored.put("amount_minor", amountMinor);
        stored.put("currency", currency);
        stored.put("status", status);
        stored.put("revenue_stream", revenueStream);
        stored.put("occurred_at", Instant.now().toString());

        int inserted = jdbc.update("""
            INSERT INTO venture_revenue_events
              (source_app, provider, provider_event_id, event_type, order_id, payment_id,
               product_id, amount_minor, currency, status, occurred_at, payload, revenue_stream)
            VALUES (?, 'STRIPE', ?, ?, NULL, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?)
            ON CONFLICT (provider, provider_event_id) DO NOTHING
            """,
            sourceApp, eventId, eventType, paymentId,
            productId.isBlank() ? "stripe" : productId, amountMinor, currency, status,
            Timestamp.from(Instant.now()), mapper.writeValueAsString(stored), revenueStream);
        return ResponseEntity.ok(Map.of("accepted", true, "duplicate", inserted == 0));
    }

    boolean validSignature(String rawBody, String header, long nowEpochSeconds) throws Exception {
        if (webhookSecret.isBlank()) return false;
        String timestamp = null;
        boolean matched = false;
        for (String part : header.split(",")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length != 2) continue;
            if ("t".equals(pair[0])) timestamp = pair[1];
        }
        if (timestamp == null) return false;
        long signedAt;
        try { signedAt = Long.parseLong(timestamp); }
        catch (NumberFormatException ex) { return false; }
        if (Math.abs(nowEpochSeconds - signedAt) > SIGNATURE_TOLERANCE_SECONDS) return false;

        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal((timestamp + "." + rawBody).getBytes(StandardCharsets.UTF_8));
        StringBuilder expected = new StringBuilder(digest.length * 2);
        for (byte b : digest) expected.append(String.format("%02x", b));
        byte[] expectedBytes = expected.toString().getBytes(StandardCharsets.US_ASCII);
        for (String part : header.split(",")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length == 2 && "v1".equals(pair[0])) {
                matched |= MessageDigest.isEqual(expectedBytes, pair[1].toLowerCase().getBytes(StandardCharsets.US_ASCII));
            }
        }
        return matched;
    }

    private String text(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() ? "" : node.asText("").trim();
    }
}
