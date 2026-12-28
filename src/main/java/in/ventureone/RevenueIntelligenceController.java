package in.ventureone;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Financial overview built only from verified, persisted provider events. */
@RestController
@RequestMapping("/api/analytics/revenue")
public class RevenueIntelligenceController {
    private static final Pattern APP_KEY = Pattern.compile("[a-z0-9][a-z0-9-]{0,99}");
    private final JdbcTemplate jdbc;
    private final IntegrationStatusController integrationStatus;

    public RevenueIntelligenceController(JdbcTemplate jdbc, IntegrationStatusController integrationStatus) {
        this.jdbc = jdbc;
        this.integrationStatus = integrationStatus;
    }

    @GetMapping("/overview")
    public Map<String, Object> overview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String sourceApp) {
        String appKey = sourceApp == null ? "" : sourceApp.trim().toLowerCase();
        if (!appKey.isEmpty() && !APP_KEY.matcher(appKey).matches()) {
            throw new IllegalArgumentException("Choose a valid app workspace.");
        }
        LocalDate end = endDate == null ? LocalDate.now() : endDate;
        LocalDate start = startDate == null ? end.minusDays(29) : startDate;
        if (start.isAfter(end) || end.isAfter(LocalDate.now()) || start.isBefore(end.minusDays(364))) {
            throw new IllegalArgumentException("Choose a valid date range within the last 365 days.");
        }
        Timestamp from = Timestamp.valueOf(start.atStartOfDay());
        Timestamp until = Timestamp.valueOf(end.plusDays(1).atStartOfDay());

        List<Map<String, Object>> byProvider = jdbc.queryForList("""
            SELECT source_app, provider, revenue_stream, currency,
                   COUNT(*) AS event_count,
                   COUNT(*) FILTER (WHERE status IN ('captured','succeeded','purchased','earned')) AS paid_events,
                   COUNT(*) FILTER (WHERE status = 'refunded') AS refund_events,
                   SUM(CASE
                     WHEN status = 'refunded' THEN -amount_minor
                     WHEN status IN ('captured','succeeded','purchased','earned') THEN amount_minor
                     ELSE 0 END) AS net_amount_minor,
                   SUM(CASE
                     WHEN status IN ('captured','succeeded','purchased','earned') THEN amount_minor
                     ELSE 0 END) AS gross_amount_minor,
                   SUM(CASE WHEN status = 'refunded' THEN amount_minor ELSE 0 END) AS refunded_amount_minor
            FROM venture_revenue_events
            WHERE occurred_at >= ? AND occurred_at < ?
              AND (? = '' OR regexp_replace(regexp_replace(lower(source_app), '[^a-z0-9]+', '-', 'g'), '(^-|-$)', '', 'g') = ?)
            GROUP BY source_app, provider, revenue_stream, currency
            ORDER BY currency, revenue_stream, source_app, provider
            """, from, until, appKey, appKey);

        List<Map<String, Object>> totals = jdbc.queryForList("""
            SELECT currency, revenue_stream,
                   COUNT(*) FILTER (WHERE status IN ('captured','succeeded','purchased','earned')) AS paid_events,
                   COUNT(*) FILTER (WHERE status = 'refunded') AS refund_events,
                   SUM(CASE
                     WHEN status = 'refunded' THEN -amount_minor
                     WHEN status IN ('captured','succeeded','purchased','earned') THEN amount_minor
                     ELSE 0 END) AS net_amount_minor
            FROM venture_revenue_events
            WHERE occurred_at >= ? AND occurred_at < ?
              AND (? = '' OR regexp_replace(regexp_replace(lower(source_app), '[^a-z0-9]+', '-', 'g'), '(^-|-$)', '', 'g') = ?)
            GROUP BY currency, revenue_stream ORDER BY currency, revenue_stream
            """, from, until, appKey, appKey);

        List<Map<String, Object>> daily = jdbc.queryForList("""
            SELECT TO_CHAR(DATE(occurred_at), 'YYYY-MM-DD') AS day,
                   currency, revenue_stream,
                   SUM(CASE
                     WHEN status = 'refunded' THEN -amount_minor
                     WHEN status IN ('captured','succeeded','purchased','earned') THEN amount_minor
                     ELSE 0 END) AS net_amount_minor,
                   COUNT(*) AS event_count
            FROM venture_revenue_events
            WHERE occurred_at >= ? AND occurred_at < ?
              AND (? = '' OR regexp_replace(regexp_replace(lower(source_app), '[^a-z0-9]+', '-', 'g'), '(^-|-$)', '', 'g') = ?)
            GROUP BY DATE(occurred_at), currency, revenue_stream
            ORDER BY DATE(occurred_at), currency, revenue_stream
            """, from, until, appKey, appKey);

        Integer missingTimestampEvents = jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM venture_revenue_events
                WHERE occurred_at IS NULL
                  AND (? = '' OR regexp_replace(regexp_replace(lower(source_app), '[^a-z0-9]+', '-', 'g'), '(^-|-$)', '', 'g') = ?)
                """, Integer.class, appKey, appKey);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("start_date", start.toString());
        result.put("end_date", end.toString());
        result.put("source_app_filter", appKey.isEmpty() ? "all apps" : appKey);
        result.put("currency_note", "Amounts are grouped by currency; do not add different currencies together.");
        result.put("totals", totals);
        result.put("provider_breakdown", byProvider);
        result.put("daily_trend", daily);
        result.put("events_without_timestamp", missingTimestampEvents == null ? 0 : missingTimestampEvents);
        result.put("provider_readiness", integrationStatus.status());
        result.put("reconciliation_note", "Only persisted verified payment and ad events are included. Live ad-network report adapters are read-only and are not imported into this ledger; estimated provider reports are therefore not presented as settled revenue or reconciled totals.");
        return result;
    }
}
