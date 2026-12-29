package in.ventureone;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** Table-backed CRUD endpoints for Venture One portfolio, finance and CRM data. */
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class BusinessRecordsController {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public BusinessRecordsController(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    // Portfolio
    @GetMapping("/portfolio")
    public List<Map<String, Object>> portfolio() {
        return jdbc.queryForList("""
            SELECT id, name, asset_type AS "assetType", ownership_percent AS "ownershipPercent",
                   invested_amount AS "investedAmount", current_valuation AS "currentValuation",
                   currency, status, acquired_on AS "acquiredOn", notes, metadata,
                   created_at AS "createdAt", updated_at AS "updatedAt"
            FROM venture_portfolio ORDER BY id
            """);
    }

    @PostMapping("/portfolio")
    public ResponseEntity<?> createPortfolio(@RequestBody Map<String, Object> body) {
        if (blank(body.get("name"))) return bad("Portfolio name is required");
        Number id = jdbc.queryForObject("""
            INSERT INTO venture_portfolio
              (name,asset_type,ownership_percent,invested_amount,current_valuation,currency,status,acquired_on,notes,metadata)
            VALUES (?,?,NULLIF(?, '')::numeric,NULLIF(?, '')::numeric,NULLIF(?, '')::numeric,
                    COALESCE(NULLIF(?, ''),'INR'),COALESCE(NULLIF(?, ''),'active'),
                    NULLIF(?, '')::date,?,COALESCE(?::jsonb,'{}'::jsonb))
            RETURNING id
            """, Number.class, str(body.get("name")), str(body.get("assetType")),
            str(body.get("ownershipPercent")), str(body.get("investedAmount")),
            str(body.get("currentValuation")), str(body.get("currency")), str(body.get("status")),
            str(body.get("acquiredOn")), str(body.get("notes")), json(body.get("metadata")));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("saved", true, "id", id.longValue()));
    }

    @PutMapping("/portfolio/{id}")
    public ResponseEntity<?> updatePortfolio(@PathVariable long id, @RequestBody Map<String, Object> body) {
        int n = jdbc.update("""
            UPDATE venture_portfolio SET name=?,asset_type=?,ownership_percent=NULLIF(?, '')::numeric,
              invested_amount=NULLIF(?, '')::numeric,current_valuation=NULLIF(?, '')::numeric,
              currency=COALESCE(NULLIF(?, ''),'INR'),status=COALESCE(NULLIF(?, ''),'active'),
              acquired_on=NULLIF(?, '')::date,notes=?,metadata=COALESCE(?::jsonb,metadata),updated_at=now()
            WHERE id=?
            """, str(body.get("name")), str(body.get("assetType")), str(body.get("ownershipPercent")),
            str(body.get("investedAmount")), str(body.get("currentValuation")), str(body.get("currency")),
            str(body.get("status")), str(body.get("acquiredOn")), str(body.get("notes")),
            json(body.get("metadata")), id);
        return n == 0 ? ResponseEntity.notFound().build() : ResponseEntity.ok(Map.of("saved", true));
    }

    @DeleteMapping("/portfolio/{id}")
    public ResponseEntity<?> deletePortfolio(@PathVariable long id) {
        int n = jdbc.update("DELETE FROM venture_portfolio WHERE id=?", id);
        return n == 0 ? ResponseEntity.notFound().build() : ResponseEntity.ok(Map.of("deleted", true));
    }

    // Finance ledger
    @GetMapping("/finance/entries")
    public List<Map<String, Object>> financeEntries() {
        return jdbc.queryForList("""
            SELECT id,entry_type AS type,category,description,amount,currency,
                   entry_date AS date,startup_id AS "startupId",payment_status AS "paymentStatus",
                   reference,metadata,created_at AS "createdAt"
            FROM venture_finance_entries ORDER BY entry_date DESC,id DESC
            """);
    }

    @PostMapping("/finance/entries")
    public ResponseEntity<?> createFinanceEntry(@RequestBody Map<String, Object> body) {
        if (blank(body.get("entryType")) || blank(body.get("amount"))) return bad("entryType and amount are required");
        Number id = jdbc.queryForObject("""
            INSERT INTO venture_finance_entries
              (entry_type,category,description,amount,currency,entry_date,startup_id,payment_status,reference,metadata)
            VALUES (?,?,?,?::numeric,COALESCE(NULLIF(?, ''),'INR'),
                    COALESCE(NULLIF(?, '')::date,CURRENT_DATE),NULLIF(?, '')::bigint,
                    COALESCE(NULLIF(?, ''),'recorded'),?,COALESCE(?::jsonb,'{}'::jsonb))
            RETURNING id
            """, Number.class, str(body.get("entryType")), str(body.get("category")),
            str(body.get("description")), str(body.get("amount")), str(body.get("currency")),
            str(body.get("date")), str(body.get("startupId")), str(body.get("paymentStatus")),
            str(body.get("reference")), json(body.get("metadata")));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("saved", true, "id", id.longValue()));
    }

    @PutMapping("/finance/entries/{id}")
    public ResponseEntity<?> updateFinanceEntry(@PathVariable long id, @RequestBody Map<String, Object> body) {
        int n = jdbc.update("""
            UPDATE venture_finance_entries SET entry_type=?,category=?,description=?,amount=?::numeric,
              currency=COALESCE(NULLIF(?, ''),'INR'),entry_date=COALESCE(NULLIF(?, '')::date,CURRENT_DATE),
              startup_id=NULLIF(?, '')::bigint,payment_status=COALESCE(NULLIF(?, ''),'recorded'),
              reference=?,metadata=COALESCE(?::jsonb,metadata)
            WHERE id=?
            """, str(body.get("entryType")), str(body.get("category")), str(body.get("description")),
            str(body.get("amount")), str(body.get("currency")), str(body.get("date")),
            str(body.get("startupId")), str(body.get("paymentStatus")), str(body.get("reference")),
            json(body.get("metadata")), id);
        return n == 0 ? ResponseEntity.notFound().build() : ResponseEntity.ok(Map.of("saved", true));
    }

    @DeleteMapping("/finance/entries/{id}")
    public ResponseEntity<?> deleteFinanceEntry(@PathVariable long id) {
        int n = jdbc.update("DELETE FROM venture_finance_entries WHERE id=?", id);
        return n == 0 ? ResponseEntity.notFound().build() : ResponseEntity.ok(Map.of("deleted", true));
    }

    // CRM leads
    @GetMapping("/leads")
    public List<Map<String, Object>> leads() {
        return jdbc.queryForList("""
            SELECT id,name,company,email,phone,source,status,potential_value AS value,startup_id AS "startupId",
                   notes,metadata,created_at AS "createdAt",updated_at AS "updatedAt"
            FROM venture_leads ORDER BY created_at DESC,id DESC
            """);
    }

    @PostMapping("/leads")
    public ResponseEntity<?> createLead(@RequestBody Map<String, Object> body) {
        if (blank(body.get("name"))) return bad("Lead name is required");
        Number id = jdbc.queryForObject("""
            INSERT INTO venture_leads
              (name,company,email,phone,source,status,potential_value,startup_id,notes,metadata)
            VALUES (?,?,?,?,?,COALESCE(NULLIF(?, ''),'new'),COALESCE(NULLIF(?, '')::numeric,0),NULLIF(?, '')::bigint,?,COALESCE(?::jsonb,'{}'::jsonb))
            RETURNING id
            """, Number.class, str(body.get("name")), str(body.get("company")), str(body.get("email")),
            str(body.get("phone")), str(body.get("source")), str(body.get("status")), str(body.get("value")),
            str(body.get("startupId")), str(body.get("notes")), json(body.get("metadata")));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("saved", true, "id", id.longValue()));
    }

    @PutMapping("/leads/{id}")
    public ResponseEntity<?> updateLead(@PathVariable long id, @RequestBody Map<String, Object> body) {
        int n = jdbc.update("""
            UPDATE venture_leads SET name=?,company=?,email=?,phone=?,source=?,
              status=COALESCE(NULLIF(?, ''),'new'),potential_value=COALESCE(NULLIF(?, '')::numeric,0),startup_id=NULLIF(?, '')::bigint,
              notes=?,metadata=COALESCE(?::jsonb,metadata),updated_at=now()
            WHERE id=?
            """, str(body.get("name")), str(body.get("company")), str(body.get("email")),
            str(body.get("phone")), str(body.get("source")), str(body.get("status")), str(body.get("value")),
            str(body.get("startupId")), str(body.get("notes")), json(body.get("metadata")), id);
        return n == 0 ? ResponseEntity.notFound().build() : ResponseEntity.ok(Map.of("saved", true));
    }

    @DeleteMapping("/leads/{id}")
    public ResponseEntity<?> deleteLead(@PathVariable long id) {
        int n = jdbc.update("DELETE FROM venture_leads WHERE id=?", id);
        return n == 0 ? ResponseEntity.notFound().build() : ResponseEntity.ok(Map.of("deleted", true));
    }

    private static boolean blank(Object value) {
        return value == null || value.toString().isBlank();
    }

    private static String str(Object value) {
        return value == null ? "" : value.toString();
    }

    private String json(Object value) {
        if (value == null) return null;
        try {
            return mapper.writeValueAsString(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid JSON metadata", ex);
        }
    }

    private static ResponseEntity<?> bad(String message) {
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }
}
