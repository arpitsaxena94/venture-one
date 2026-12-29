package in.ventureone;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class PortfolioAndIntegrationController {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    public PortfolioAndIntegrationController(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc; this.mapper = mapper;
    }
    private String json(Object value) {
        try { return value == null ? "{}" : mapper.writeValueAsString(value); }
        catch (Exception e) { throw new IllegalArgumentException("Invalid JSON payload", e); }
    }
    private String str(Object value) { return value == null ? "" : value.toString(); }

    @GetMapping("/portfolio")
    public List<Map<String,Object>> portfolio() {
        return jdbc.queryForList("""
            SELECT id,name,asset_type AS "assetType",ownership_percent AS "ownershipPercent",
              invested_amount AS "investedAmount",current_valuation AS "currentValuation",
              currency,status,acquired_on AS "acquiredOn",notes,metadata
            FROM venture_portfolio ORDER BY id DESC
            """);
    }
    @PostMapping("/portfolio")
    public ResponseEntity<?> createPortfolio(@RequestBody Map<String,Object> b) {
        if (b.get("id")==null || str(b.get("name")).isBlank())
            return ResponseEntity.badRequest().body(Map.of("error","Portfolio record id and name are required"));
        jdbc.update("""
            INSERT INTO venture_portfolio(id,name,asset_type,ownership_percent,invested_amount,current_valuation,
              currency,status,acquired_on,notes,metadata)
            VALUES(?,?,?,NULLIF(?, '')::numeric,NULLIF(?, '')::numeric,NULLIF(?, '')::numeric,
              COALESCE(NULLIF(?, ''),'INR'),COALESCE(NULLIF(?, ''),'active'),NULLIF(?, '')::date,?,?::jsonb)
            ON CONFLICT(id) DO UPDATE SET name=EXCLUDED.name,asset_type=EXCLUDED.asset_type,
              ownership_percent=EXCLUDED.ownership_percent,invested_amount=EXCLUDED.invested_amount,
              current_valuation=EXCLUDED.current_valuation,currency=EXCLUDED.currency,status=EXCLUDED.status,
              acquired_on=EXCLUDED.acquired_on,notes=EXCLUDED.notes,metadata=EXCLUDED.metadata,updated_at=now()
            """,str(b.get("id")),str(b.get("name")),str(b.get("assetType")),str(b.get("ownershipPercent")),
              str(b.get("investedAmount")),str(b.get("currentValuation")),str(b.get("currency")),
              str(b.get("status")),str(b.get("acquiredOn")),str(b.get("notes")),json(b.get("metadata")));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("saved",true,"id",b.get("id")));
    }
    @DeleteMapping("/portfolio/{id}")
    public ResponseEntity<?> deletePortfolio(@PathVariable long id) {
        int n=jdbc.update("DELETE FROM venture_portfolio WHERE id=?",id);
        return n==0?ResponseEntity.notFound().build():ResponseEntity.ok(Map.of("deleted",true));
    }

    @GetMapping("/integrations")
    public List<Map<String,Object>> integrations() {
        return jdbc.queryForList("""
            SELECT id,integration_key AS "integrationKey",provider,status,config,
              last_synced_at AS "lastSyncedAt"
            FROM venture_integrations ORDER BY integration_key
            """);
    }
    @PostMapping("/integrations")
    public ResponseEntity<?> saveIntegration(@RequestBody Map<String,Object> b) {
        if (str(b.get("integrationKey")).isBlank() || str(b.get("provider")).isBlank())
            return ResponseEntity.badRequest().body(Map.of("error","Integration key and provider are required"));
        jdbc.update("""
            INSERT INTO venture_integrations(integration_key,provider,status,config)
            VALUES(?, ?, COALESCE(NULLIF(?, ''),'not_configured'), ?::jsonb)
            ON CONFLICT(integration_key) DO UPDATE SET provider=EXCLUDED.provider,
              status=EXCLUDED.status,config=EXCLUDED.config,updated_at=now()
            """,str(b.get("integrationKey")),str(b.get("provider")),str(b.get("status")),json(b.get("config")));
        return ResponseEntity.ok(Map.of("saved",true));
    }
}
