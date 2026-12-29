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
              (id,name,asset_type,ownership_percent,invested_amount,current_valuation,currency,status,acquired_on,notes,metadata)
            VALUES (?,?,?,NULLIF(?, '')::numeric,NULLIF(?, '')::numeric,NULLIF(?, '')::numeric,
                    COALESCE(NULLIF(?, ''),'INR'),COALESCE(NULLIF(?, ''),'active'),
                    NULLIF(?, '')::date,?,COALESCE(?::jsonb,'{}'::jsonb))
            RETURNING id
            """, Number.class, str(body.get("id")), str(body.get("name")), str(body.get("assetType")),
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
              (id,entry_type,category,description,amount,currency,entry_date,startup_id,payment_status,reference,metadata)
            VALUES (?,?, ?,?,?::numeric,COALESCE(NULLIF(?, ''),'INR'),
                    COALESCE(NULLIF(?, '')::date,CURRENT_DATE),NULLIF(?, '')::bigint,
                    COALESCE(NULLIF(?, ''),'recorded'),?,COALESCE(?::jsonb,'{}'::jsonb))
            RETURNING id
            """, Number.class, str(body.get("id")), str(body.get("entryType")), str(body.get("category")),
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
              (id,name,company,email,phone,source,status,potential_value,startup_id,notes,metadata)
            VALUES (?,?,?,?,?,?,COALESCE(NULLIF(?, ''),'new'),COALESCE(NULLIF(?, '')::numeric,0),NULLIF(?, '')::bigint,?,COALESCE(?::jsonb,'{}'::jsonb))
            RETURNING id
            """, Number.class, str(body.get("id")), str(body.get("name")), str(body.get("company")), str(body.get("email")),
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


    // Team members
    @GetMapping("/members")
    public List<Map<String,Object>> members() {
        return jdbc.queryForList("""
            SELECT id,name,email,role,status,startup_id AS "startupId",
                   COALESCE((metadata->>'salary')::numeric,0) AS salary
            FROM venture_members ORDER BY id DESC
            """);
    }
    @PostMapping("/members")
    public ResponseEntity<?> createMember(@RequestBody Map<String,Object> body) {
        if (body.get("id")==null || blank(body.get("name"))) return bad("Member id and name are required");
        jdbc.update("""
            INSERT INTO venture_members(id,name,email,role,status,startup_id,metadata)
            VALUES(?,?,?,?,COALESCE(NULLIF(?,''),'active'),NULLIF(?, '')::bigint,
                   jsonb_build_object('salary',COALESCE(NULLIF(?, '')::numeric,0)))
            """, str(body.get("id")),str(body.get("name")),str(body.get("email")),str(body.get("role")),
            str(body.get("status")),str(body.get("startupId")),str(body.get("salary")));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("saved",true));
    }
    @DeleteMapping("/members/{id}")
    public ResponseEntity<?> deleteMember(@PathVariable long id) {
        int n=jdbc.update("DELETE FROM venture_members WHERE id=?",id);
        return n==0?ResponseEntity.notFound().build():ResponseEntity.ok(Map.of("deleted",true));
    }

    // Inventory
    @GetMapping("/items")
    public List<Map<String,Object>> items() {
        return jdbc.queryForList("""
            SELECT id,name,sku,quantity AS qty,unit_price AS cost,startup_id AS "startupId",
              COALESCE((metadata->>'reorder')::numeric,0) AS reorder
            FROM venture_items ORDER BY id DESC
            """);
    }
    @PostMapping("/items")
    public ResponseEntity<?> createItem(@RequestBody Map<String,Object> body) {
        if(body.get("id")==null||blank(body.get("name"))) return bad("Item id and name are required");
        jdbc.update("""
            INSERT INTO venture_items(id,name,sku,quantity,unit_price,status,startup_id,metadata)
            VALUES(?,?,?,COALESCE(NULLIF(?, '')::numeric,0),NULLIF(?, '')::numeric,'active',
                   NULLIF(?, '')::bigint,jsonb_build_object('reorder',COALESCE(NULLIF(?, '')::numeric,0)))
            """,str(body.get("id")),str(body.get("name")),str(body.get("sku")),str(body.get("qty")),
            str(body.get("cost")),str(body.get("startupId")),str(body.get("reorder")));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("saved",true));
    }
    @DeleteMapping("/items/{id}")
    public ResponseEntity<?> deleteItem(@PathVariable long id) {
        int n=jdbc.update("DELETE FROM venture_items WHERE id=?",id);
        return n==0?ResponseEntity.notFound().build():ResponseEntity.ok(Map.of("deleted",true));
    }

    // Marketing campaigns
    @GetMapping("/campaigns")
    public List<Map<String,Object>> campaigns() {
        return jdbc.queryForList("""
            SELECT id,name,channel,budget,status,startup_id AS "startupId",
              COALESCE((metrics->>'leads')::numeric,0) AS leads
            FROM venture_campaigns ORDER BY id DESC
            """);
    }
    @PostMapping("/campaigns")
    public ResponseEntity<?> createCampaign(@RequestBody Map<String,Object> body) {
        if(body.get("id")==null||blank(body.get("name"))) return bad("Campaign id and name are required");
        jdbc.update("""
            INSERT INTO venture_campaigns(id,name,channel,status,budget,startup_id,metrics)
            VALUES(?,?,?,COALESCE(NULLIF(?, ''),'draft'),NULLIF(?, '')::numeric,
              NULLIF(?, '')::bigint,jsonb_build_object('leads',COALESCE(NULLIF(?, '')::numeric,0)))
            """,str(body.get("id")),str(body.get("name")),str(body.get("channel")),str(body.get("status")),
            str(body.get("budget")),str(body.get("startupId")),str(body.get("leads")));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("saved",true));
    }
    @DeleteMapping("/campaigns/{id}")
    public ResponseEntity<?> deleteCampaign(@PathVariable long id) {
        int n=jdbc.update("DELETE FROM venture_campaigns WHERE id=?",id);
        return n==0?ResponseEntity.notFound().build():ResponseEntity.ok(Map.of("deleted",true));
    }

    // Documents
    @GetMapping("/documents")
    public List<Map<String,Object>> documents() {
        return jdbc.queryForList("""
            SELECT id,title AS name,document_type AS category,storage_url AS link,
              startup_id AS "startupId",metadata->>'date' AS date,metadata->>'notes' AS notes
            FROM venture_documents ORDER BY id DESC
            """);
    }
    @PostMapping("/documents")
    public ResponseEntity<?> createDocument(@RequestBody Map<String,Object> body) {
        if(body.get("id")==null||blank(body.get("name"))) return bad("Document id and name are required");
        jdbc.update("""
            INSERT INTO venture_documents(id,title,document_type,storage_url,startup_id,metadata)
            VALUES(?,?,?,?,NULLIF(?, '')::bigint,jsonb_build_object('date',?,'notes',?))
            """,str(body.get("id")),str(body.get("name")),str(body.get("category")),str(body.get("link")),
            str(body.get("startupId")),str(body.get("date")),str(body.get("notes")));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("saved",true));
    }
    @DeleteMapping("/documents/{id}")
    public ResponseEntity<?> deleteDocument(@PathVariable long id) {
        int n=jdbc.update("DELETE FROM venture_documents WHERE id=?",id);
        return n==0?ResponseEntity.notFound().build():ResponseEntity.ok(Map.of("deleted",true));
    }

    // Social accounts and performance metrics
    @GetMapping("/social-accounts")
    public List<Map<String,Object>> socialAccounts() {
        return jdbc.queryForList("""
            SELECT id,platform,account_name AS name,account_url AS url,status,startup_id AS "startupId",
              COALESCE((metadata->>'followers')::numeric,0) AS followers,
              COALESCE((metadata->>'reach')::numeric,0) AS reach,
              COALESCE((metadata->>'engagement')::numeric,0) AS engagement,
              COALESCE((metadata->>'revenue')::numeric,0) AS revenue,
              COALESCE((metadata->>'expense')::numeric,0) AS expense
            FROM venture_social_accounts ORDER BY id DESC
            """);
    }
    @PostMapping("/social-accounts")
    public ResponseEntity<?> createSocialAccount(@RequestBody Map<String,Object> body) {
        if(body.get("id")==null||blank(body.get("platform"))) return bad("Social account id and platform are required");
        jdbc.update("""
            INSERT INTO venture_social_accounts(id,platform,account_name,account_url,status,startup_id,metadata)
            VALUES(?,?,?,?,?,NULLIF(?, '')::bigint,
              jsonb_build_object('followers',COALESCE(NULLIF(?, '')::numeric,0),
                'reach',COALESCE(NULLIF(?, '')::numeric,0),'engagement',COALESCE(NULLIF(?, '')::numeric,0),
                'revenue',COALESCE(NULLIF(?, '')::numeric,0),'expense',COALESCE(NULLIF(?, '')::numeric,0)))
            ON CONFLICT(id) DO UPDATE SET platform=EXCLUDED.platform,account_name=EXCLUDED.account_name,
              account_url=EXCLUDED.account_url,status=EXCLUDED.status,startup_id=EXCLUDED.startup_id,
              metadata=EXCLUDED.metadata,updated_at=now()
            """,str(body.get("id")),str(body.get("platform")),str(body.get("name")),str(body.get("url")),
            str(body.get("status")),str(body.get("startupId")),str(body.get("followers")),str(body.get("reach")),
            str(body.get("engagement")),str(body.get("revenue")),str(body.get("expense")));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("saved",true));
    }
    @DeleteMapping("/social-accounts/{id}")
    public ResponseEntity<?> deleteSocialAccount(@PathVariable long id) {
        int n=jdbc.update("DELETE FROM venture_social_accounts WHERE id=?",id);
        return n==0?ResponseEntity.notFound().build():ResponseEntity.ok(Map.of("deleted",true));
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
