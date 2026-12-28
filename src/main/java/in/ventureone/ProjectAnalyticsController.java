package in.ventureone;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@RestController
public class ProjectAnalyticsController {
    private static final Pattern KEY = Pattern.compile("[a-z0-9][a-z0-9-]{0,99}");
    private static final Pattern HASH = Pattern.compile("[a-fA-F0-9]{64}");
    private final JdbcTemplate jdbc;
    private final String ingestKey;

    public ProjectAnalyticsController(JdbcTemplate jdbc,
            @Value("${VENTURE_ANALYTICS_INGEST_API_KEY:}") String ingestKey) {
        this.jdbc = jdbc;
        this.ingestKey = ingestKey == null ? "" : ingestKey;
    }

    @PostMapping("/api/integrations/analytics/visitors")
    public ResponseEntity<?> ingestVisitor(
            @RequestHeader(value = "X-Venture-Analytics-Key", required = false) String supplied,
            @RequestBody Map<String, Object> body) {
        if (ingestKey.length() < 32 || supplied == null ||
                !MessageDigest.isEqual(ingestKey.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(401).body(Map.of("error", "Invalid analytics integration credentials"));
        }
        String app = value(body, "source_app");
        String eventId = value(body, "event_id");
        String visitorHash = value(body, "visitor_hash");
        String path = value(body, "page_path");
        String referrer = value(body, "referrer_host");
        String projectKey = normalizeKey(value(body, "project_key").isBlank() ? app : value(body, "project_key"));
        if (app.isBlank() || app.length() > 120 || eventId.isBlank() || eventId.length() > 200 ||
                !HASH.matcher(visitorHash).matches() || !KEY.matcher(projectKey).matches() ||
                path.length() > 500 || referrer.length() > 180) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid visitor analytics event"));
        }
        Timestamp occurredAt = Timestamp.from(Instant.now());
        String occurred = value(body, "occurred_at");
        if (!occurred.isBlank()) {
            try { occurredAt = Timestamp.from(Instant.parse(occurred)); }
            catch (Exception ex) { return ResponseEntity.badRequest().body(Map.of("error", "occurred_at must be ISO-8601")); }
        }
        int inserted = jdbc.update("""
            INSERT INTO venture_visitor_events
              (source_app, project_key, event_id, visitor_hash, page_path, referrer_host, occurred_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (source_app, event_id) DO NOTHING
            """, app, projectKey, eventId, visitorHash.toLowerCase(), path.isBlank() ? "/" : path, referrer, occurredAt);
        return ResponseEntity.ok(Map.of("accepted", true, "duplicate", inserted == 0));
    }

    @GetMapping("/api/analytics/projects/{projectKey}")
    public ResponseEntity<?> projectAnalytics(@PathVariable String projectKey) {
        String key = projectKey == null ? "" : projectKey.trim().toLowerCase();
        if (!KEY.matcher(key).matches()) return ResponseEntity.badRequest().body(Map.of("error", "Invalid project key"));

        Map<String, Object> visitors = jdbc.queryForMap("""
            SELECT COUNT(*) AS event_count,
                   COUNT(DISTINCT visitor_hash) AS visitors_all_time,
                   COUNT(*) FILTER (WHERE occurred_at >= CURRENT_DATE) AS pageviews_today,
                   COUNT(*) FILTER (WHERE occurred_at >= NOW() - INTERVAL '7 days') AS pageviews_7d,
                   COUNT(*) FILTER (WHERE occurred_at >= NOW() - INTERVAL '30 days') AS pageviews_30d,
                   COUNT(DISTINCT visitor_hash) FILTER (WHERE occurred_at >= CURRENT_DATE) AS visitors_today,
                   COUNT(DISTINCT visitor_hash) FILTER (WHERE occurred_at >= NOW() - INTERVAL '7 days') AS visitors_7d,
                   COUNT(DISTINCT visitor_hash) FILTER (WHERE occurred_at >= NOW() - INTERVAL '30 days') AS visitors_30d,
                   MAX(occurred_at) AS last_visit
            FROM venture_visitor_events WHERE project_key = ?
            """, key);
        List<Map<String, Object>> recent = jdbc.queryForList("""
            SELECT visitor_ref, page_path, referrer_host, occurred_at FROM (
              SELECT DISTINCT ON (visitor_hash) LEFT(visitor_hash, 10) AS visitor_ref,
                     page_path, referrer_host, occurred_at
              FROM venture_visitor_events WHERE project_key = ?
              ORDER BY visitor_hash, occurred_at DESC
            ) latest_visits ORDER BY occurred_at DESC LIMIT 20
            """, key);
        List<Map<String, Object>> trend = jdbc.queryForList("""
            SELECT TO_CHAR(days.day_bucket, 'YYYY-MM-DD') AS day,
                   COUNT(DISTINCT events.visitor_hash) AS visitors,
                   COUNT(events.event_id) AS pageviews
            FROM generate_series(
              CURRENT_DATE - INTERVAL '13 days',
              CURRENT_DATE,
              INTERVAL '1 day'
            ) AS days(day_bucket)
            LEFT JOIN venture_visitor_events events
              ON events.project_key = ?
             AND events.occurred_at >= days.day_bucket
             AND events.occurred_at < days.day_bucket + INTERVAL '1 day'
            GROUP BY days.day_bucket
            ORDER BY days.day_bucket
            """, key);
        List<Map<String, Object>> revenue = jdbc.queryForList("""
            SELECT revenue_stream, provider, currency,
                   SUM(CASE WHEN status = 'refunded' THEN -COALESCE(amount_minor,0) ELSE COALESCE(amount_minor,0) END) AS net_amount_minor,
                   COUNT(*) FILTER (WHERE status IN ('captured','succeeded','purchased','earned')) AS paid_events,
                   COUNT(*) FILTER (WHERE status = 'refunded') AS refunds
            FROM venture_revenue_events
            WHERE regexp_replace(lower(source_app), '[^a-z0-9]+', '-', 'g') = ?
            GROUP BY revenue_stream, provider, currency
            ORDER BY revenue_stream, provider, currency
            """, key);
        List<Map<String, Object>> dailyRevenue = jdbc.queryForList("""
            WITH days AS (
              SELECT generate_series(
                CURRENT_DATE - INTERVAL '13 days',
                CURRENT_DATE,
                INTERVAL '1 day'
              ) AS day_bucket
            ), streams AS (
              SELECT DISTINCT currency, revenue_stream
              FROM venture_revenue_events
              WHERE regexp_replace(regexp_replace(lower(source_app), '[^a-z0-9]+', '-', 'g'), '(^-|-$)', '', 'g') = ?
                AND occurred_at >= CURRENT_DATE - INTERVAL '13 days'
            )
            SELECT TO_CHAR(days.day_bucket, 'YYYY-MM-DD') AS day,
                   streams.currency,
                   streams.revenue_stream,
                   COALESCE(SUM(CASE
                     WHEN events.status = 'refunded' THEN -COALESCE(events.amount_minor, 0)
                     WHEN events.status IN ('captured','succeeded','purchased','earned') THEN COALESCE(events.amount_minor, 0)
                     ELSE 0 END), 0) AS net_amount_minor,
                   COUNT(events.event_id) AS event_count
            FROM days
            CROSS JOIN streams
            LEFT JOIN venture_revenue_events events
              ON events.source_app IS NOT NULL
             AND regexp_replace(regexp_replace(lower(events.source_app), '[^a-z0-9]+', '-', 'g'), '(^-|-$)', '', 'g') = ?
             AND events.currency = streams.currency
             AND events.revenue_stream = streams.revenue_stream
             AND events.occurred_at >= days.day_bucket
             AND events.occurred_at < days.day_bucket + INTERVAL '1 day'
            GROUP BY days.day_bucket, streams.currency, streams.revenue_stream
            ORDER BY days.day_bucket, streams.currency, streams.revenue_stream
            """, key, key);

        if (((Number) visitors.get("event_count")).longValue() == 0) {
            visitors.put("pageviews_30d", null);
            visitors.put("visitors_30d", null);
            visitors.put("visitors_7d", null);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("project_key", key);
        result.put("visitors", visitors);
        result.put("visitor_trend", trend);
        result.put("recent_visitors", recent);
        result.put("revenue", revenue);
        result.put("daily_revenue_trend", dailyRevenue);
        result.put("data_note", "Only ingested, verified events are included. Missing integrations are unknown, not zero.");
        return ResponseEntity.ok(result);
    }

    private String value(Map<String, Object> body, String key) {
        Object v = body.get(key);
        return v == null ? "" : String.valueOf(v).trim();
    }
    private String normalizeKey(String value) {
        return value == null ? "" : value.trim().toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }
}
