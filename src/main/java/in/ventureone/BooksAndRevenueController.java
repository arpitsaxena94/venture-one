package in.ventureone;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class BooksAndRevenueController {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    public BooksAndRevenueController(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc=jdbc; this.mapper=mapper;
    }

    @GetMapping("/analytics/revenue/overview")
    public Map<String,Object> revenueOverview(@RequestParam String startDate,@RequestParam String endDate,
          @RequestParam(required=false) String sourceApp) {
        LocalDate start=LocalDate.parse(startDate), end=LocalDate.parse(endDate);
        if(end.isBefore(start)) throw new IllegalArgumentException("endDate must be on or after startDate");
        String app=sourceApp==null?"":sourceApp;
        List<Map<String,Object>> totals=jdbc.queryForList("""
          SELECT revenue_stream,currency,
            COALESCE(SUM(CASE WHEN lower(status) IN ('paid','captured','succeeded','earned','completed') THEN COALESCE(amount_minor,0)
                              WHEN lower(status) IN ('refunded','refund','chargeback','reversed') THEN -COALESCE(amount_minor,0) ELSE 0 END),0) AS net_amount_minor,
            COUNT(*) FILTER (WHERE lower(status) IN ('paid','captured','succeeded','earned','completed')) AS paid_events,
            COUNT(*) FILTER (WHERE lower(status) IN ('refunded','refund','chargeback','reversed')) AS refund_events
          FROM venture_revenue_events
          WHERE occurred_at >= ? AND occurred_at < (?::date + INTERVAL '1 day')
            AND (?='' OR source_app=?)
          GROUP BY revenue_stream,currency ORDER BY revenue_stream,currency
          """,Timestamp.valueOf(start.atStartOfDay()),java.sql.Date.valueOf(end),app,app);
        List<Map<String,Object>> providers=jdbc.queryForList("""
          SELECT source_app,provider,revenue_stream,currency,COUNT(*) AS event_count,
            COALESCE(SUM(CASE WHEN lower(status) IN ('paid','captured','succeeded','earned','completed') THEN COALESCE(amount_minor,0)
              WHEN lower(status) IN ('refunded','refund','chargeback','reversed') THEN -COALESCE(amount_minor,0) ELSE 0 END),0) AS net_amount_minor
          FROM venture_revenue_events WHERE occurred_at >= ? AND occurred_at < (?::date + INTERVAL '1 day')
            AND (?='' OR source_app=?) GROUP BY source_app,provider,revenue_stream,currency
          ORDER BY source_app,provider,currency
          """,Timestamp.valueOf(start.atStartOfDay()),java.sql.Date.valueOf(end),app,app);
        List<Map<String,Object>> daily=jdbc.queryForList("""
          SELECT to_char(occurred_at AT TIME ZONE 'UTC','YYYY-MM-DD') AS day,revenue_stream,currency,
            COALESCE(SUM(CASE WHEN lower(status) IN ('paid','captured','succeeded','earned','completed') THEN COALESCE(amount_minor,0)
              WHEN lower(status) IN ('refunded','refund','chargeback','reversed') THEN -COALESCE(amount_minor,0) ELSE 0 END),0) AS net_amount_minor,
            COUNT(*) AS event_count
          FROM venture_revenue_events WHERE occurred_at >= ? AND occurred_at < (?::date + INTERVAL '1 day')
            AND (?='' OR source_app=?) GROUP BY 1,2,3 ORDER BY 1
          """,Timestamp.valueOf(start.atStartOfDay()),java.sql.Date.valueOf(end),app,app);
        Long noTime=jdbc.queryForObject("SELECT COUNT(*) FROM venture_revenue_events WHERE occurred_at IS NULL AND (?='' OR source_app=?)",Long.class,app,app);
        return Map.of("start_date",start.toString(),"end_date",end.toString(),"source_app_filter",app,
          "totals",totals,"provider_breakdown",providers,"daily_trend",daily,
          "events_without_timestamp",noTime==null?0:noTime,
          "provider_readiness",Map.of("razorpay_webhook_ready",false,"stripe_webhook_ready",false,
            "google_play_purchase_verification_ready",false,"admob_reporting_ready",false,
            "google_ad_manager_reporting_ready",false,"unity_ads_reporting_ready",false,"applovin_max_reporting_ready",false),
          "reconciliation_note","Only events received and verified by the backend are included. Missing provider feeds are not treated as zero.");
    }

    @GetMapping("/integrations/revenue/summary")
    public List<Map<String,Object>> revenueSummary() {
      return jdbc.queryForList("""
        SELECT source_app,provider,status,COUNT(*) AS transaction_count,currency,
          SUM(amount_minor) AS amount_minor
        FROM venture_revenue_events GROUP BY source_app,provider,status,currency
        ORDER BY source_app,provider,status,currency
        """);
    }

    @PostMapping("/integrations/revenue/events")
    public ResponseEntity<?> ingestRevenueEvent(@RequestBody Map<String,Object> body) throws Exception {
      for(String key:List.of("sourceApp","provider","providerEventId","eventType","currency","status"))
        if(body.get(key)==null||body.get(key).toString().isBlank())
          return ResponseEntity.badRequest().body(Map.of("error",key+" is required"));
      String payload=mapper.writeValueAsString(body.getOrDefault("payload",body));
      int n=jdbc.update("""
        INSERT INTO venture_revenue_events(source_app,provider,provider_event_id,event_type,order_id,payment_id,
          product_id,amount_minor,currency,status,occurred_at,payload,revenue_stream)
        VALUES(?,?,?,?,?,?,?,?,?,?,?::timestamptz,?::jsonb,?)
        ON CONFLICT(provider,provider_event_id) DO NOTHING
        """,body.get("sourceApp"),body.get("provider"),body.get("providerEventId"),body.get("eventType"),
          body.get("orderId"),body.get("paymentId"),body.get("productId"),body.get("amountMinor"),body.get("currency"),
          body.get("status"),body.get("occurredAt"),payload,body.getOrDefault("revenueStream","other"));
      return ResponseEntity.status(n==0?HttpStatus.OK:HttpStatus.CREATED).body(Map.of("accepted",true,"duplicate",n==0));
    }


}
