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

/**
 * Verifies Razorpay's webhook signature over the exact raw request body before
 * persisting a payment/refund event. The webhook secret is optional at deploy
 * time; the endpoint rejects all requests until it is configured.
 */
@RestController
@RequestMapping("/api/webhooks/razorpay")
public class RazorpayWebhookController {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final String webhookSecret;

    public RazorpayWebhookController(JdbcTemplate jdbc, ObjectMapper mapper,
            @Value("${RAZORPAY_WEBHOOK_SECRET:}") String webhookSecret) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.webhookSecret = webhookSecret == null ? "" : webhookSecret;
    }

    @PostMapping
    public ResponseEntity<?> receive(
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
            @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventId,
            @RequestBody String rawBody) throws Exception {
        if (webhookSecret.isBlank() || signature == null || !validSignature(rawBody, signature)) {
            return ResponseEntity.status(401).body(Map.of("error", "Invalid webhook signature"));
        }
        if (eventId == null || eventId.isBlank() || eventId.length() > 240) {
            return ResponseEntity.badRequest().body(Map.of("error", "Missing or invalid Razorpay event id"));
        }

        JsonNode root = mapper.readTree(rawBody);
        String event = text(root.path("event"));
        JsonNode entity;
        String status;
        String eventType;
        String revenueStream = "premium";
        if ("payment.captured".equals(event)) {
            entity = root.path("payload").path("payment").path("entity");
            status = "captured";
            eventType = event;
        } else if ("refund.processed".equals(event)) {
            entity = root.path("payload").path("refund").path("entity");
            status = "refunded";
            eventType = event;
        } else {
            return ResponseEntity.ok(Map.of("accepted", false, "ignored", true, "reason", "Unsupported Razorpay event"));
        }

        JsonNode notes = entity.path("notes");
        String sourceApp = text(notes.path("source_app"));
        if (sourceApp.isBlank()) sourceApp = text(notes.path("project_key"));
        String productId = text(notes.path("product_id"));
        String streamNote = text(notes.path("revenue_stream"));
        if (!streamNote.isBlank()) revenueStream = streamNote.toLowerCase();
        String paymentId = "refund.processed".equals(event)
                ? text(entity.path("payment_id")) : text(entity.path("id"));
        String orderId = text(entity.path("order_id"));
        String currency = text(entity.path("currency")).toUpperCase();
        long amountMinor = entity.path("amount").asLong(-1L);

        if (sourceApp.isBlank() || sourceApp.length() > 120 || paymentId.isBlank() ||
                !currency.matches("[A-Z]{3}") || amountMinor < 0 ||
                !("ads".equals(revenueStream) || "premium".equals(revenueStream) || "other".equals(revenueStream))) {
            return ResponseEntity.badRequest().body(Map.of("error", "Razorpay event is missing valid source_app, payment, amount, currency, or revenue_stream notes"));
        }

        Map<String, Object> stored = new LinkedHashMap<>();
        stored.put("source_app", sourceApp);
        stored.put("provider", "RAZORPAY");
        stored.put("provider_event_id", eventId);
        stored.put("event_type", eventType);
        stored.put("order_id", orderId);
        stored.put("payment_id", paymentId);
        stored.put("product_id", productId.isBlank() ? "razorpay" : productId);
        stored.put("amount_minor", amountMinor);
        stored.put("currency", currency);
        stored.put("status", status);
        stored.put("revenue_stream", revenueStream);
        stored.put("occurred_at", Instant.now().toString());

        int inserted = jdbc.update("""
            INSERT INTO venture_revenue_events
              (source_app, provider, provider_event_id, event_type, order_id, payment_id,
               product_id, amount_minor, currency, status, occurred_at, payload, revenue_stream)
            VALUES (?, 'RAZORPAY', ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?)
            ON CONFLICT (provider, provider_event_id) DO NOTHING
            """,
            sourceApp, eventId, eventType, blankToNull(orderId), paymentId,
            productId.isBlank() ? "razorpay" : productId, amountMinor, currency, status,
            Timestamp.from(Instant.now()), mapper.writeValueAsString(stored), revenueStream);
        return ResponseEntity.ok(Map.of("accepted", true, "duplicate", inserted == 0));
    }

    boolean validSignature(String rawBody, String suppliedSignature) throws Exception {
        if (webhookSecret.isBlank()) return false;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal(rawBody.getBytes(StandardCharsets.UTF_8));
        StringBuilder expected = new StringBuilder(digest.length * 2);
        for (byte b : digest) expected.append(String.format("%02x", b));
        return MessageDigest.isEqual(expected.toString().getBytes(StandardCharsets.US_ASCII),
                suppliedSignature.trim().toLowerCase().getBytes(StandardCharsets.US_ASCII));
    }

    private String text(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() ? "" : node.asText("").trim();
    }
    private Object blankToNull(String value) { return value == null || value.isBlank() ? null : value; }
}
