package in.ventureone;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class BooksAndRevenueController {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    public BooksAndRevenueController(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc=jdbc; this.mapper=mapper;
    }

    @GetMapping("/books/reports/overview")
    public Map<String,Object> booksOverview() {
        List<Map<String,Object>> tx=jdbc.queryForList("""
          SELECT COALESCE(payment_currency,list_price_currency,'Unknown') AS currency,
                 COALESCE(SUM(publisher_revenue),0) AS publisher_revenue,COUNT(*) AS transaction_count
          FROM books_sales_transactions GROUP BY COALESCE(payment_currency,list_price_currency,'Unknown') ORDER BY 1
          """);
        List<Map<String,Object>> titles=jdbc.queryForList("""
          SELECT title,author,country_of_sale,COALESCE(payment_currency,list_price_currency,'Unknown') AS currency,
                 SUM(COALESCE(quantity,0)) AS net_units,SUM(COALESCE(publisher_revenue,0)) AS publisher_revenue
          FROM books_sales_transactions GROUP BY title,author,country_of_sale,COALESCE(payment_currency,list_price_currency,'Unknown')
          ORDER BY SUM(COALESCE(publisher_revenue,0)) DESC LIMIT 100
          """);
        List<Map<String,Object>> st=jdbc.queryForList("""
          SELECT earnings_currency AS currency,COALESCE(SUM(units_purchased),0) AS units_purchased,
                 COALESCE(SUM(units_refunded),0) AS units_refunded,COALESCE(SUM(net_units_sold),0) AS net_units_sold,
                 COALESCE(SUM(publisher_earnings),0) AS publisher_earnings,COUNT(*) AS title_country_rows
          FROM books_sales_summary GROUP BY earnings_currency ORDER BY earnings_currency
          """);
        List<Map<String,Object>> stitles=jdbc.queryForList("""
          SELECT title,author,country_of_sale,earnings_currency AS currency,
                 units_purchased,units_refunded,net_units_sold,publisher_earnings
          FROM books_sales_summary ORDER BY publisher_earnings DESC NULLS LAST LIMIT 200
          """);
        List<Map<String,Object>> imports=jdbc.queryForList("""
          SELECT id,report_type,file_name,imported_at,row_count,inserted_count,status,message
          FROM books_report_imports ORDER BY imported_at DESC,id DESC LIMIT 50
          """);
        return Map.of("transaction_totals_by_currency",tx,"title_breakdown",titles,
          "sales_summary_totals",st,"sales_summary_titles",stitles,"imports",imports,
          "accounting_note","Publisher report activity only. Summary and transaction exports are kept separate and are not added together; neither is proof of a payout.");
    }

    @PostMapping(value="/books/reports/import", consumes="multipart/form-data")
    public ResponseEntity<?> importBooks(@RequestParam("file") MultipartFile file,
          @RequestParam("reportType") String reportType,
          @RequestParam(value="reportStart",required=false) String reportStart,
          @RequestParam(value="reportEndExclusive",required=false) String reportEnd) throws Exception {
        if(file.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error","Choose a non-empty report file"));
        if(!Set.of("transactions","summary").contains(reportType)) return ResponseEntity.badRequest().body(Map.of("error","Unsupported report type"));
        byte[] bytes=file.getBytes();
        String checksum=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        List<Map<String,String>> rows=parseDelimited(new String(bytes,StandardCharsets.UTF_8));
        if(rows.isEmpty()) return ResponseEntity.badRequest().body(Map.of("error","No data rows found in report"));
        List<Long> existingRows=jdbc.query("SELECT id FROM books_report_imports WHERE report_type=? AND checksum_sha256=? LIMIT 1",(rs,n)->rs.getLong(1),reportType,checksum);
        if(!existingRows.isEmpty()) return ResponseEntity.ok(Map.of("status","duplicate","import_id",existingRows.get(0),"inserted",0,"duplicates_skipped",rows.size()));
        long importId=jdbc.queryForObject("""
          INSERT INTO books_report_imports(report_type,file_name,checksum_sha256,row_count,inserted_count,status)
          VALUES(?,?,?,?,0,'processing') RETURNING id
          """,Long.class,reportType,file.getOriginalFilename()==null?"books-report":file.getOriginalFilename(),checksum,rows.size());
        int inserted=0;
        try {
          if("transactions".equals(reportType)) {
            for(Map<String,String> row:rows) {
              String transactionId=get(row,"Transaction ID","Transaction Id","Order ID","TransactionID");
              if(transactionId.isBlank()) continue;
              inserted+=jdbc.update("""
                INSERT INTO books_sales_transactions(transaction_id,import_id,transaction_date,product,transaction_type,
                  preorder,quantity,primary_isbn,imprint_name,title,author,list_price_currency,list_price,country_of_sale,
                  publisher_revenue_percent,publisher_revenue,payment_currency,payment_amount,conversion_rate)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                ON CONFLICT(transaction_id) DO NOTHING
                """,transactionId,importId,date(get(row,"Transaction Date","Date")),get(row,"Product"),get(row,"Type","Transaction Type"),
                get(row,"Preorder","Pre-order"),integer(get(row,"Quantity")),get(row,"Primary ISBN","ISBN"),get(row,"Imprint Name"),
                get(row,"Title"),get(row,"Author"),get(row,"List Price Currency"),decimal(get(row,"List Price")),
                get(row,"Country of Sale","Country"),decimal(get(row,"Publisher Revenue %","Publisher Revenue Percent")),
                decimal(get(row,"Publisher Revenue")),get(row,"Payment Currency","Currency"),decimal(get(row,"Payment Amount")),
                decimal(get(row,"Conversion Rate")));
            }
          } else {
            for(Map<String,String> row:rows) {
              inserted+=jdbc.update("""
                INSERT INTO books_sales_summary(import_id,report_start,report_end_exclusive,title,author,primary_isbn,
                  country_of_sale,units_purchased,units_refunded,net_units_sold,publisher_earnings,earnings_currency)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?)
                """,importId,date(reportStart),date(reportEnd),get(row,"Title"),get(row,"Author"),get(row,"Primary ISBN","ISBN"),
                get(row,"Country of Sale","Country"),integer(get(row,"Units Purchased","Quantity Purchased")),
                integer(get(row,"Units Refunded","Quantity Refunded")),integer(get(row,"Net Units Sold")),
                decimal(get(row,"Publisher Earnings","Earnings")),get(row,"Currency","Earnings Currency"));
            }
          }
          jdbc.update("UPDATE books_report_imports SET inserted_count=?,status='completed',message=? WHERE id=?",
            inserted,Math.max(0,rows.size()-inserted)+" duplicate or skipped rows",importId);
          return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("status","completed","import_id",importId,"inserted",inserted,"duplicates_skipped",Math.max(0,rows.size()-inserted)));
        } catch(Exception ex) {
          jdbc.update("UPDATE books_report_imports SET inserted_count=?,status='failed',message=? WHERE id=?",inserted,ex.getMessage(),importId);
          throw ex;
        }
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
          """,Timestamp.valueOf(start.atStartOfDay()),Date.valueOf(end),app,app);
        List<Map<String,Object>> providers=jdbc.queryForList("""
          SELECT source_app,provider,revenue_stream,currency,COUNT(*) AS event_count,
            COALESCE(SUM(CASE WHEN lower(status) IN ('paid','captured','succeeded','earned','completed') THEN COALESCE(amount_minor,0)
              WHEN lower(status) IN ('refunded','refund','chargeback','reversed') THEN -COALESCE(amount_minor,0) ELSE 0 END),0) AS net_amount_minor
          FROM venture_revenue_events WHERE occurred_at >= ? AND occurred_at < (?::date + INTERVAL '1 day')
            AND (?='' OR source_app=?) GROUP BY source_app,provider,revenue_stream,currency
          ORDER BY source_app,provider,currency
          """,Timestamp.valueOf(start.atStartOfDay()),Date.valueOf(end),app,app);
        List<Map<String,Object>> daily=jdbc.queryForList("""
          SELECT to_char(occurred_at AT TIME ZONE 'UTC','YYYY-MM-DD') AS day,revenue_stream,currency,
            COALESCE(SUM(CASE WHEN lower(status) IN ('paid','captured','succeeded','earned','completed') THEN COALESCE(amount_minor,0)
              WHEN lower(status) IN ('refunded','refund','chargeback','reversed') THEN -COALESCE(amount_minor,0) ELSE 0 END),0) AS net_amount_minor,
            COUNT(*) AS event_count
          FROM venture_revenue_events WHERE occurred_at >= ? AND occurred_at < (?::date + INTERVAL '1 day')
            AND (?='' OR source_app=?) GROUP BY 1,2,3 ORDER BY 1
          """,Timestamp.valueOf(start.atStartOfDay()),Date.valueOf(end),app,app);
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

    private static String get(Map<String,String> row,String... keys) {
      for(String key:keys){String v=row.get(norm(key));if(v!=null)return v.trim();}
      return "";
    }
    private static String norm(String s){return s.replaceAll("[^A-Za-z0-9]","").toLowerCase(Locale.ROOT);}
    private static BigDecimal decimal(String s){if(s==null||s.isBlank())return null;String v=s.replace(",","").replace("$","").replace("₹","").trim();try{return new BigDecimal(v);}catch(Exception e){return null;}}
    private static Integer integer(String s){BigDecimal d=decimal(s);return d==null?null:d.intValue();}
    private static Date date(String s){if(s==null||s.isBlank())return null;try{return Date.valueOf(LocalDate.parse(s.trim()));}catch(Exception e){try{return Date.valueOf(java.time.LocalDate.parse(s.trim(),java.time.format.DateTimeFormatter.ofPattern("M/d/uuuu")));}catch(Exception ignored){return null;}}}
    private static List<Map<String,String>> parseDelimited(String content) throws IOException {
      String first=content.lines().filter(x->!x.isBlank()).findFirst().orElse("");
      char delimiter=first.contains("\t")?'\t':',';
      List<List<String>> records=new ArrayList<>();List<String> row=new ArrayList<>();StringBuilder cell=new StringBuilder();boolean quoted=false;
      for(int i=0;i<content.length();i++){char c=content.charAt(i);
        if(c=='"'){if(quoted&&i+1<content.length()&&content.charAt(i+1)=='"'){cell.append('"');i++;}else quoted=!quoted;}
        else if(c==delimiter&&!quoted){row.add(cell.toString());cell.setLength(0);}
        else if((c=='\n'||c=='\r')&&!quoted){if(c=='\r'&&i+1<content.length()&&content.charAt(i+1)=='\n')i++;row.add(cell.toString());cell.setLength(0);if(row.stream().anyMatch(x->!x.isBlank()))records.add(row);row=new ArrayList<>();}
        else cell.append(c);
      }
      row.add(cell.toString());if(row.stream().anyMatch(x->!x.isBlank()))records.add(row);
      if(records.size()<2)return List.of();
      List<String> headers=records.get(0).stream().map(String::trim).toList();
      List<Map<String,String>> out=new ArrayList<>();
      for(int i=1;i<records.size();i++){List<String> values=records.get(i);Map<String,String> map=new HashMap<>();for(int j=0;j<headers.size();j++)map.put(norm(headers.get(j)),j<values.size()?values.get(j).trim():"");out.add(map);}
      return out;
    }
}
