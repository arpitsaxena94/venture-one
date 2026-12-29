package in.ventureone;

import jakarta.annotation.PostConstruct;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;

/**
 * Google Play Books publisher reporting. This is deliberately separate from
 * Google Play Billing app purchases and from the verified revenue-event ledger.
 */
@RestController
@RequestMapping("/api/books")
public class GooglePlayBooksReportingController {
    private static final long MAX_BYTES = 10L * 1024 * 1024;
    private final JdbcTemplate jdbc;

    public GooglePlayBooksReportingController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @PostConstruct
    void ensureSchema() {
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS books_report_imports (
              id BIGSERIAL PRIMARY KEY, report_type VARCHAR(24) NOT NULL,
              file_name VARCHAR(255) NOT NULL, checksum_sha256 CHAR(64) NOT NULL,
              imported_at TIMESTAMPTZ NOT NULL DEFAULT now(),
              row_count INTEGER NOT NULL DEFAULT 0, inserted_count INTEGER NOT NULL DEFAULT 0,
              status VARCHAR(24) NOT NULL, message TEXT,
              UNIQUE(report_type, checksum_sha256)
            )
            """);
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS books_sales_transactions (
              transaction_id VARCHAR(180) PRIMARY KEY,
              import_id BIGINT NOT NULL REFERENCES books_report_imports(id),
              transaction_date DATE, product VARCHAR(80), transaction_type VARCHAR(40),
              preorder VARCHAR(40), quantity INTEGER, primary_isbn VARCHAR(40),
              imprint_name VARCHAR(255), title TEXT, author TEXT,
              list_price_currency VARCHAR(8), list_price NUMERIC(20,6),
              country_of_sale VARCHAR(100), publisher_revenue_percent NUMERIC(12,6),
              publisher_revenue NUMERIC(20,6), payment_currency VARCHAR(8),
              payment_amount NUMERIC(20,6), conversion_rate NUMERIC(20,10),
              imported_at TIMESTAMPTZ NOT NULL DEFAULT now()
            )
            """);
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS books_sales_summary (
              id BIGSERIAL PRIMARY KEY, import_id BIGINT NOT NULL REFERENCES books_report_imports(id),
              report_start DATE, report_end_exclusive DATE, title TEXT, author TEXT,
              primary_isbn VARCHAR(40), country_of_sale VARCHAR(100),
              units_purchased INTEGER, units_refunded INTEGER, net_units_sold INTEGER,
              publisher_earnings NUMERIC(20,6), earnings_currency VARCHAR(8),
              UNIQUE(import_id, primary_isbn, country_of_sale, earnings_currency)
            )
            """);
    }

    @PostMapping(value="/reports/import", consumes="multipart/form-data")
    @Transactional
    public Map<String,Object> importReport(@RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue="transactions") String reportType,
            @RequestParam(required=false) LocalDate reportStart,
            @RequestParam(required=false) LocalDate reportEndExclusive) {
        if (file == null || file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a non-empty Google Play Books report file.");
        if (file.getSize() > MAX_BYTES) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Report file must be 10 MB or smaller.");
        String type = reportType.trim().toLowerCase(Locale.ROOT);
        if (!Set.of("transactions","summary").contains(type)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reportType must be transactions or summary.");
        if (reportStart != null && reportEndExclusive != null && !reportStart.isBefore(reportEndExclusive))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Report end date is exclusive and must be after the start date.");

        try {
            byte[] bytes = file.getBytes();
            String checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            List<List<String>> rows = readDelimited(bytes);
            if (rows.size() < 2) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The report must contain a header and at least one data row.");
            Map<String,Integer> h = header(rows.get(0));
            List<String> required = type.equals("transactions")
                    ? List.of("id","transaction date","product","type","qty","primary isbn","publisher revenue","payment currency","payment amount")
                    : List.of("title","author","primary isbn","country of sale","units purchased","units refunded","net units sold","total publisher earnings");
            for (String key : required) if (!h.containsKey(key))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing required Google Play Books column: " + key);

            List<List<String>> data = rows.subList(1, rows.size());
            Long existing = jdbc.query("SELECT id FROM books_report_imports WHERE report_type=? AND checksum_sha256=?",
                    rs -> rs.next() ? rs.getLong(1) : null, type, checksum);
            if (existing != null) return Map.of("status","duplicate","import_id",existing,"rows",data.size(),"inserted",0,"message","This exact report file was already imported.");

            Long importId = jdbc.queryForObject("""
                INSERT INTO books_report_imports(report_type,file_name,checksum_sha256,row_count,inserted_count,status,message)
                VALUES (?,?,?,?,0,'processing','Import in progress') RETURNING id
                """, Long.class, type, safeName(file.getOriginalFilename()), checksum, data.size());
            int inserted = 0;
            for (List<String> row : data) {
                if (row.stream().allMatch(String::isBlank)) continue;
                if (type.equals("transactions")) {
                    String id = value(row,h,"id");
                    if (id.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A transaction row is missing its unique Id.");
                    inserted += jdbc.update("""
                      INSERT INTO books_sales_transactions(transaction_id,import_id,transaction_date,product,transaction_type,preorder,quantity,primary_isbn,imprint_name,title,author,list_price_currency,list_price,country_of_sale,publisher_revenue_percent,publisher_revenue,payment_currency,payment_amount,conversion_rate)
                      VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                      ON CONFLICT(transaction_id) DO NOTHING
                      """, id, importId, date(value(row,h,"transaction date")), value(row,h,"product"), value(row,h,"type"),
                      value(row,h,"preorder"), integer(value(row,h,"qty")), cleanIsbn(value(row,h,"primary isbn")),
                      value(row,h,"imprint name"), value(row,h,"title"), value(row,h,"author"),
                      value(row,h,"list price currency"), decimal(value(row,h,"list price")), value(row,h,"country of sale"),
                      decimal(value(row,h,"publisher revenue %")), decimal(value(row,h,"publisher revenue")),
                      value(row,h,"payment currency"), decimal(value(row,h,"payment amount")),
                      decimal(value(row,h,"currency conversion rate")));
                } else {
                    inserted += jdbc.update("""
                      INSERT INTO books_sales_summary(import_id,report_start,report_end_exclusive,title,author,primary_isbn,country_of_sale,units_purchased,units_refunded,net_units_sold,publisher_earnings,earnings_currency)
                      VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
                      """, importId, reportStart, reportEndExclusive, value(row,h,"title"), value(row,h,"author"),
                      cleanIsbn(value(row,h,"primary isbn")), value(row,h,"country of sale"),
                      integer(value(row,h,"units purchased")), integer(value(row,h,"units refunded")),
                      integer(value(row,h,"net units sold")), decimal(value(row,h,"total publisher earnings")),
                      value(row,h,"currency"));
                }
            }
            jdbc.update("UPDATE books_report_imports SET inserted_count=?,status='completed',message=? WHERE id=?",
                    inserted, "Imported successfully; transaction IDs are deduplicated across files.", importId);
            return Map.of("status","completed","import_id",importId,"rows",data.size(),"inserted",inserted,
                    "duplicates_skipped",Math.max(0,data.size()-inserted),"report_type",type);
        } catch (ResponseStatusException ex) { throw ex; }
        catch (Exception ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not read/import this report: " + ex.getMessage()); }
    }

    @GetMapping("/reports/overview")
    public Map<String,Object> overview() {
        List<Map<String,Object>> imports = jdbc.queryForList("""
            SELECT id,report_type,file_name,imported_at,row_count,inserted_count,status,message
            FROM books_report_imports ORDER BY imported_at DESC LIMIT 50
            """);
        List<Map<String,Object>> transactions = jdbc.queryForList("""
            SELECT payment_currency AS currency, COUNT(*) AS transaction_count,
              COALESCE(SUM(CASE WHEN transaction_type ILIKE 'refund%' OR quantity < 0
                THEN -ABS(COALESCE(payment_amount,0)) ELSE COALESCE(payment_amount,0) END),0) AS net_payment_amount,
              COALESCE(SUM(publisher_revenue),0) AS publisher_revenue
            FROM books_sales_transactions GROUP BY payment_currency ORDER BY payment_currency
            """);
        List<Map<String,Object>> titles = jdbc.queryForList("""
            SELECT title, author, primary_isbn, country_of_sale, payment_currency AS currency,
              COUNT(*) AS transactions, COALESCE(SUM(quantity),0) AS net_units,
              COALESCE(SUM(publisher_revenue),0) AS publisher_revenue
            FROM books_sales_transactions GROUP BY title,author,primary_isbn,country_of_sale,payment_currency
            ORDER BY publisher_revenue DESC NULLS LAST LIMIT 100
            """);
        List<Map<String,Object>> summaries = jdbc.queryForList("""
            SELECT COALESCE(NULLIF(earnings_currency,''),'Not specified · local currency') AS currency,
              SUM(units_purchased) AS units_purchased, SUM(units_refunded) AS units_refunded,
              SUM(net_units_sold) AS net_units_sold, SUM(publisher_earnings) AS publisher_earnings,
              COUNT(*) AS title_country_rows
            FROM books_sales_summary
            GROUP BY COALESCE(NULLIF(earnings_currency,''),'Not specified · local currency')
            ORDER BY currency
            """);
        List<Map<String,Object>> summaryTitles = jdbc.queryForList("""
            SELECT title,author,primary_isbn,country_of_sale,units_purchased,units_refunded,
              net_units_sold,publisher_earnings,
              COALESCE(NULLIF(earnings_currency,''),'Not specified · local currency') AS currency
            FROM books_sales_summary ORDER BY publisher_earnings DESC NULLS LAST LIMIT 100
            """);
        return Map.of("imports",imports,"transaction_totals_by_currency",transactions,"title_breakdown",titles,
                "sales_summary_totals",summaries,"sales_summary_titles",summaryTitles,
                "accounting_note","Sales summary and transaction reports are separate views and may overlap; never add their totals together. Summary currency is shown only when supplied in the file; otherwise the report's local-currency context is retained without guessing. Earnings reports are separate payout-oriented records.");
    }

    private static List<List<String>> readDelimited(byte[] bytes) throws Exception {
        String content;
        if (bytes.length >= 2 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xfe) {
            content = new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16LE);
        } else if (bytes.length >= 2 && (bytes[0] & 0xff) == 0xfe && (bytes[1] & 0xff) == 0xff) {
            content = new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE);
        } else {
            // Some Partner Center exports are UTF-16LE without a byte-order mark.
            int zeroBytes = 0;
            for (int i = 1; i < bytes.length; i += 2) if (bytes[i] == 0) zeroBytes++;
            content = bytes.length > 8 && zeroBytes > bytes.length / 8
                    ? new String(bytes, StandardCharsets.UTF_16LE)
                    : new String(bytes, StandardCharsets.UTF_8);
        }
        content = content.replace("\uFEFF", "").replace("\u0000", "");
        String first = content.lines().findFirst().orElse("");
        char delimiter = first.chars().filter(c -> c=='\t').count() >= first.chars().filter(c -> c==',').count() ? '\t' : ',';
        List<List<String>> result = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new java.io.ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8))) {
            StringBuilder field = new StringBuilder(); List<String> row = new ArrayList<>();
            boolean quoted = false; int ch;
            while ((ch=reader.read())!=-1) {
                char c=(char)ch;
                if (c=='"') {
                    if (quoted && reader.markSupported()) { reader.mark(1); int next=reader.read(); if(next=='"') field.append('"'); else { quoted=false; if(next!=-1) reader.reset(); } }
                    else quoted=!quoted;
                } else if (!quoted && (c==delimiter || c=='\n' || c=='\r')) {
                    if(c==delimiter) row.add(field.toString()); else { row.add(field.toString()); if(row.stream().anyMatch(v->!v.isBlank())) result.add(row); row=new ArrayList<>(); }
                    field.setLength(0);
                } else field.append(c);
            }
            if(field.length()>0 || !row.isEmpty()) { row.add(field.toString()); if(row.stream().anyMatch(v->!v.isBlank())) result.add(row); }
        }
        return result;
    }
    private static Map<String,Integer> header(List<String> row) {
        Map<String,Integer> out=new HashMap<>();
        for(int i=0;i<row.size();i++) out.put(normalize(row.get(i)),i);
        out.putIfAbsent("publisher revenue %", out.getOrDefault("publisher revenue percent",-1));
        out.putIfAbsent("currency",out.getOrDefault("total publisher earnings currency",-1));
        return out;
    }
    private static String normalize(String s){return s.replace("\uFEFF","").trim().toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");}
    private static String value(List<String> row,Map<String,Integer> h,String key){int i=h.getOrDefault(key,-1);return i<0||i>=row.size()?"":row.get(i).trim();}
    private static String cleanIsbn(String s){return s==null?"":s.replaceFirst("^'","").trim();}
    private static Integer integer(String s){try{return s==null||s.isBlank()?null:Integer.valueOf(s.replace(",",""));}catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid integer value: "+s);}}
    private static BigDecimal decimal(String s){try{return s==null||s.isBlank()?null:new BigDecimal(s.replace(",","").replace("$","").trim());}catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid numeric value: "+s);}}
    private static LocalDate date(String s){try{return s==null||s.isBlank()?null:LocalDate.parse(s.trim().substring(0,10));}catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid transaction date: "+s);}}
    private static String safeName(String s){String n=s==null?"books-report.tsv":s.replaceAll("[\\r\\n\\\\/]","_");return n.length()>255?n.substring(n.length()-255):n;}
}
