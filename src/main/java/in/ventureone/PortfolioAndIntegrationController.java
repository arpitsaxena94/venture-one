package in.ventureone;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins="*")
public class PortfolioAndIntegrationController {
  private final JdbcTemplate jdbc; private final ObjectMapper mapper;
  public PortfolioAndIntegrationController(JdbcTemplate jdbc,ObjectMapper mapper){this.jdbc=jdbc;this.mapper=mapper;}
  private String json(Object value){try{return mapper.writeValueAsString(value==null?Map.of():value);}catch(Exception e){throw new IllegalArgumentException("Invalid JSON payload",e);}}
  private String s(Object value){return value==null?"":value.toString();}

  @GetMapping("/integrations")
  public List<Map<String,Object>> integrations(){
    return jdbc.queryForList("""
      SELECT id,integration_key AS "integrationKey",provider,status,config,last_synced_at AS "lastSyncedAt"
      FROM venture_integrations ORDER BY integration_key
      """);
  }
  @PostMapping("/integrations")
  public ResponseEntity<?> saveIntegration(@RequestBody Map<String,Object>b){
    if(s(b.get("integrationKey")).isBlank()||s(b.get("provider")).isBlank())
      return ResponseEntity.badRequest().body(Map.of("error","Integration key and provider are required"));
    jdbc.update("""
      INSERT INTO venture_integrations(integration_key,provider,status,config)
      VALUES(?,?,COALESCE(NULLIF(?,''),'not_configured'),?::jsonb)
      ON CONFLICT(integration_key) DO UPDATE SET provider=EXCLUDED.provider,status=EXCLUDED.status,
      config=EXCLUDED.config,updated_at=now()
      """,s(b.get("integrationKey")),s(b.get("provider")),s(b.get("status")),json(b.get("config")));
    return ResponseEntity.ok(Map.of("saved",true));
  }
}
