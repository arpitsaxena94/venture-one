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
