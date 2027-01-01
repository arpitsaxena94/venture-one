package in.ventureone;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.Locale;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins="*")
public class StateController {
 private final AppStateRepository repository;
 private final ObjectMapper mapper;
 public StateController(AppStateRepository repository,ObjectMapper mapper){this.repository=repository;this.mapper=mapper;}

 private String accountKey(Authentication authentication){
  if(authentication==null||authentication.getName()==null||authentication.getName().isBlank())
   throw new IllegalStateException("Authenticated account is required");
  return authentication.getName().trim().toLowerCase(Locale.ROOT);
 }

 @GetMapping("/state")
 public ResponseEntity<?> getState(Authentication authentication){
  try {
   AppState state=repository.findById(accountKey(authentication)).orElse(null);
   if(state==null)return ResponseEntity.ok(mapper.createObjectNode());
   return ResponseEntity.ok(mapper.readTree(state.getPayload()));
  } catch(Exception ex){return ResponseEntity.internalServerError().body(Map.of("error","Unable to read saved workspace data"));}
 }

 @PutMapping("/state")
 public ResponseEntity<?> saveState(Authentication authentication,@RequestBody JsonNode body){
  if(body==null||!body.isObject())return ResponseEntity.badRequest().body(Map.of("error","Expected JSON object"));
  try {
   String key=accountKey(authentication);
   String json=mapper.writeValueAsString(body);
   AppState state=repository.findById(key).orElseGet(()->new AppState(key,"{}"));
   state.setPayload(json);repository.save(state);
   return ResponseEntity.ok(Map.of("saved",true,"account",key,"message","VENTURE ONE account data saved"));
  } catch(Exception ex){return ResponseEntity.internalServerError().body(Map.of("error","Unable to save workspace data"));}
 }
 @GetMapping("/health") public Map<String,String> health(){return Map.of("status","UP","app","VENTURE ONE");}
}