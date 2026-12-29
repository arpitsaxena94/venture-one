package in.ventureone;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins="*")
public class WorkspaceRecordsController {
  private final JdbcTemplate jdbc; private final ObjectMapper mapper;
  public WorkspaceRecordsController(JdbcTemplate jdbc,ObjectMapper mapper){this.jdbc=jdbc;this.mapper=mapper;}
  private String s(Object x){return x==null?"":x.toString();}
  private Long id(Object x){return x==null||s(x).isBlank()?null:Long.valueOf(s(x));}
  private String json(Object x){try{return mapper.writeValueAsString(x==null?Map.of():x);}catch(Exception e){throw new IllegalArgumentException(e);}}
  private Map<String,Object> meta(Map<String,Object>b,String...known){Map<String,Object>m=new LinkedHashMap<>(b);for(String k:known)m.remove(k);return m;}

  @GetMapping("/members")
  public List<Map<String,Object>> members(){return jdbc.queryForList("""
    SELECT id,name,email,role,status,startup_id AS "startupId",COALESCE(NULLIF(metadata->>'salary','')::numeric,0) AS salary,metadata
    FROM venture_members ORDER BY id DESC
    """);}
  @PostMapping("/members")
  public ResponseEntity<?> saveMember(@RequestBody Map<String,Object>b){
    if(id(b.get("id"))==null||s(b.get("name")).isBlank())return ResponseEntity.badRequest().body(Map.of("error","id and name required"));
    jdbc.update("""
      INSERT INTO venture_members(id,name,email,role,status,startup_id,metadata)
      VALUES(?,?,?,?,?,?,?::jsonb) ON CONFLICT(id) DO UPDATE SET name=EXCLUDED.name,email=EXCLUDED.email,
      role=EXCLUDED.role,status=EXCLUDED.status,startup_id=EXCLUDED.startup_id,metadata=EXCLUDED.metadata
      """,id(b.get("id")),s(b.get("name")),s(b.get("email")),s(b.get("role")),s(b.getOrDefault("status","active")),id(b.get("startupId")),json(meta(b,"id","name","email","role","status","startupId")));
    return ResponseEntity.ok(Map.of("saved",true));
  }
  @DeleteMapping("/members/{id}") public ResponseEntity<?> deleteMember(@PathVariable long id){return delete("venture_members",id);}

  @GetMapping("/items")
  public List<Map<String,Object>> items(){return jdbc.queryForList("""
    SELECT id,name,item_type AS "itemType",sku,quantity,quantity AS qty,unit_price AS cost,COALESCE(NULLIF(metadata->>'reorder','')::numeric,0) AS reorder,currency,status,
    startup_id AS "startupId",metadata FROM venture_items ORDER BY id DESC
    """);}
  @PostMapping("/items")
  public ResponseEntity<?> saveItem(@RequestBody Map<String,Object>b){
    if(id(b.get("id"))==null||s(b.get("name")).isBlank())return ResponseEntity.badRequest().body(Map.of("error","id and name required"));
    jdbc.update("""
      INSERT INTO venture_items(id,name,item_type,sku,quantity,unit_price,currency,status,startup_id,metadata)
      VALUES(?,?,?,?,COALESCE(NULLIF(?, '')::numeric,0),NULLIF(?, '')::numeric,COALESCE(NULLIF(?, ''),'INR'),COALESCE(NULLIF(?, ''),'active'),?,?::jsonb)
      ON CONFLICT(id) DO UPDATE SET name=EXCLUDED.name,item_type=EXCLUDED.item_type,sku=EXCLUDED.sku,
      quantity=EXCLUDED.quantity,unit_price=EXCLUDED.unit_price,currency=EXCLUDED.currency,status=EXCLUDED.status,
      startup_id=EXCLUDED.startup_id,metadata=EXCLUDED.metadata,updated_at=now()
      """,id(b.get("id")),s(b.get("name")),s(b.get("itemType")),s(b.get("sku")),s(b.get("qty")!=null?b.get("qty"):b.get("quantity")),
      s(b.get("cost")!=null?b.get("cost"):b.get("unitPrice")),s(b.get("currency")),s(b.get("status")),id(b.get("startupId")),
      json(meta(b,"id","name","itemType","sku","qty","quantity","cost","unitPrice","currency","status","startupId")));
    return ResponseEntity.ok(Map.of("saved",true));
  }
  @DeleteMapping("/items/{id}") public ResponseEntity<?> deleteItem(@PathVariable long id){return delete("venture_items",id);}

  @GetMapping("/campaigns")
  public List<Map<String,Object>> campaigns(){return jdbc.queryForList("""
    SELECT id,name,channel,status,budget,currency,starts_on AS "startsOn",ends_on AS "endsOn",COALESCE(NULLIF(metrics->>'leads','')::numeric,0) AS leads,
    startup_id AS "startupId",metrics FROM venture_campaigns ORDER BY id DESC
    """);}
  @PostMapping("/campaigns")
  public ResponseEntity<?> saveCampaign(@RequestBody Map<String,Object>b){
    if(id(b.get("id"))==null||s(b.get("name")).isBlank())return ResponseEntity.badRequest().body(Map.of("error","id and name required"));
    Map<String,Object> metrics=meta(b,"id","name","channel","status","budget","currency","startsOn","endsOn","startupId");
    jdbc.update("""
      INSERT INTO venture_campaigns(id,name,channel,status,budget,currency,starts_on,ends_on,startup_id,metrics)
      VALUES(?,?,?,COALESCE(NULLIF(?, ''),'draft'),NULLIF(?, '')::numeric,COALESCE(NULLIF(?, ''),'INR'),
      NULLIF(?, '')::date,NULLIF(?, '')::date,?,?::jsonb)
      ON CONFLICT(id) DO UPDATE SET name=EXCLUDED.name,channel=EXCLUDED.channel,status=EXCLUDED.status,
      budget=EXCLUDED.budget,currency=EXCLUDED.currency,starts_on=EXCLUDED.starts_on,ends_on=EXCLUDED.ends_on,
      startup_id=EXCLUDED.startup_id,metrics=EXCLUDED.metrics,updated_at=now()
      """,id(b.get("id")),s(b.get("name")),s(b.get("channel")),s(b.get("status")),s(b.get("budget")),s(b.get("currency")),
      s(b.get("startsOn")),s(b.get("endsOn")),id(b.get("startupId")),json(metrics));
    return ResponseEntity.ok(Map.of("saved",true));
  }
  @DeleteMapping("/campaigns/{id}") public ResponseEntity<?> deleteCampaign(@PathVariable long id){return delete("venture_campaigns",id);}

  @GetMapping("/documents")
  public List<Map<String,Object>> documents(){return jdbc.queryForList("""
    SELECT id,title AS name,document_type AS category,storage_url AS link,startup_id AS "startupId",metadata->>'date' AS date,COALESCE(metadata->>'notes','') AS notes,metadata
    FROM venture_documents ORDER BY id DESC
    """);}
  @PostMapping("/documents")
  public ResponseEntity<?> saveDocument(@RequestBody Map<String,Object>b){
    if(id(b.get("id"))==null||s(b.get("name")!=null?b.get("name"):b.get("title")).isBlank())return ResponseEntity.badRequest().body(Map.of("error","id and name required"));
    jdbc.update("""
      INSERT INTO venture_documents(id,title,document_type,storage_url,startup_id,metadata)
      VALUES(?,?,?,?,?,?::jsonb) ON CONFLICT(id) DO UPDATE SET title=EXCLUDED.title,document_type=EXCLUDED.document_type,
      storage_url=EXCLUDED.storage_url,startup_id=EXCLUDED.startup_id,metadata=EXCLUDED.metadata
      """,id(b.get("id")),s(b.get("name")!=null?b.get("name"):b.get("title")),s(b.get("category")!=null?b.get("category"):b.get("documentType")),
      s(b.get("link")!=null?b.get("link"):b.get("storageUrl")),id(b.get("startupId")),json(meta(b,"id","name","title","category","documentType","link","storageUrl","startupId","date","notes")));
    return ResponseEntity.ok(Map.of("saved",true));
  }
  @DeleteMapping("/documents/{id}") public ResponseEntity<?> deleteDocument(@PathVariable long id){return delete("venture_documents",id);}

  @GetMapping("/social-accounts")
  public List<Map<String,Object>> socialAccounts(){return jdbc.queryForList("""
    SELECT id,platform,account_name AS name,account_url AS url,status,startup_id AS "startupId",COALESCE(NULLIF(metadata->>'followers','')::numeric,0) AS followers,COALESCE(NULLIF(metadata->>'reach','')::numeric,0) AS reach,COALESCE(NULLIF(metadata->>'engagement','')::numeric,0) AS engagement,COALESCE(NULLIF(metadata->>'revenue','')::numeric,0) AS revenue,COALESCE(NULLIF(metadata->>'expense','')::numeric,0) AS expense,metadata
    FROM venture_social_accounts ORDER BY id DESC
    """);}
  @PostMapping("/social-accounts")
  public ResponseEntity<?> saveSocial(@RequestBody Map<String,Object>b){
    if(id(b.get("id"))==null||s(b.get("platform")).isBlank())return ResponseEntity.badRequest().body(Map.of("error","id and platform required"));
    jdbc.update("""
      INSERT INTO venture_social_accounts(id,platform,account_name,account_url,status,startup_id,metadata)
      VALUES(?,?,?,?,COALESCE(NULLIF(?, ''),'connected'),?,?::jsonb)
      ON CONFLICT(id) DO UPDATE SET platform=EXCLUDED.platform,account_name=EXCLUDED.account_name,
      account_url=EXCLUDED.account_url,status=EXCLUDED.status,startup_id=EXCLUDED.startup_id,
      metadata=EXCLUDED.metadata,updated_at=now()
      """,id(b.get("id")),s(b.get("platform")),s(b.get("name")),s(b.get("url")),s(b.get("status")),
      id(b.get("startupId")),json(meta(b,"id","platform","name","url","status","startupId")));
    return ResponseEntity.ok(Map.of("saved",true));
  }
  @DeleteMapping("/social-accounts/{id}") public ResponseEntity<?> deleteSocial(@PathVariable long id){return delete("venture_social_accounts",id);}

  private ResponseEntity<?> delete(String table,long id){
    int n=jdbc.update("DELETE FROM "+table+" WHERE id=?",id);
    return n==0?ResponseEntity.notFound().build():ResponseEntity.ok(Map.of("deleted",true));
  }
}
