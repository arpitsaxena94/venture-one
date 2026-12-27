package in.ventureone;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/integrations/revenue")
public class RevenueIngestionController {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final String ingestKey;

    public RevenueIngestionController(JdbcTemplate jdbc, ObjectMapper mapper,
            @Value("${VENTURE_INGEST_API_KEY:}") String ingestKey) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.ingestKey = ingestKey == null ? "" : ingestKey;
    }

    @PostMapping("/events")
    public ResponseEntity<?> ingest(@RequestHeader(value = "X-Venture-Ingest-Key", required = false) String supplied,
                                    @RequestBody Map<String, Object> body) throws Exception {
        if (ingestKey.length() < 32 || supplied == null ||
                !MessageDigest.isEqual(ingestKey.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(401).body(Map.of("error", "Invalid integration credentials"));
        }
        String app = value(body, "source_app");
        String provider = value(body, "provider").toUpperCase();
        String eventId = value(body, "provider_event_id");
        String eventType = value(body, "event_type");
        String revenueStream = value(body, "revenue_stream").toLowerCase();
        if (revenueStream.isBlank()) revenueStream = "other";
        String status = value(body, "status").toLowerCase();
        String currency = value(body, "currency").toUpperCase();
        Long amountMinor = optionalNumber(body.get("amount_minor"));
        if (app.isBlank() || app.length() > 120 || eventId.isBlank() || eventId.length() > 240 ||
                !("RAZORPAY".equals(provider) || "GOOGLE_PLAY".equals(provider) || "STRIPE".equals(provider) || "ADMOB".equals(provider) || "GOOGLE_AD_MANAGER".equals(provider) || "UNITY_ADS".equals(provider) || "APPLOVIN".equals(provider)) ||
                !("ads".equals(revenueStream) || "premium".equals(revenueStream) || "other".equals(revenueStream)) ||
                !("captured".equals(status) || "succeeded".equals(status) || "purchased".equals(status) || "earned".equals(status) || "refunded".equals(status)) ||
                !currency.matches("[A-Z]{3}") || (amountMinor != null && amountMinor < 0)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid verified revenue event"));
        }
        String json = mapper.writeValueAsString(body);
        Timestamp when = null;
        Object occurred = body.get("occurred_at");
        if (occurred instanceof String s && !s.isBlank()) when = Timestamp.from(Instant.parse(s));
        int inserted = jdbc.update("""
            INSERT INTO venture_revenue_events
              (source_app, provider, provider_event_id, event_type, order_id, payment_id,
               product_id, amount_minor, currency, status, occurred_at, payload, revenue_stream)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?)
            ON CONFLICT (provider, provider_event_id) DO NOTHING
            """,
            app, provider, eventId, eventType, nullable(body.get("order_id")),
            nullable(body.get("payment_id")), nullable(body.get("product_id")),
            amountMinor, currency, status, when, json, revenueStream);
        return ResponseEntity.ok(Map.of("accepted", true, "duplicate", inserted == 0));
    }

    @GetMapping("/summary")
    public ResponseEntity<?> summary() {
        return ResponseEntity.ok(jdbc.queryForList("""
            SELECT source_app, provider, revenue_stream, currency, status, COUNT(*) AS transaction_count,
                   SUM(amount_minor) AS amount_minor
            FROM venture_revenue_events
            GROUP BY source_app, provider, revenue_stream, currency, status
            ORDER BY source_app, provider, revenue_stream, currency, status
            """));
    }

    private String value(Map<String, Object> body, String key) {
        Object v = body.get(key);
        return v == null ? "" : String.valueOf(v).trim();
    }
    private Long optionalNumber(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return null;
        if (v instanceof Number n) return n.longValue();
        try { return Long.parseLong(String.valueOf(v)); }
        catch (Exception ex) { return -1L; }
    }
    private Object nullable(Object v) {
        if (v == null || String.valueOf(v).isBlank()) return null;
        return String.valueOf(v);
    }
}
