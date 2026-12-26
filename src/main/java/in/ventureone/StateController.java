package in.ventureone;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
@RestController
@RequestMapping("/api")
@CrossOrigin(origins="*")
public class StateController {
 private final AppStateRepository repository;
 private final ObjectMapper mapper;
 public StateController(AppStateRepository repository,ObjectMapper mapper){this.repository=repository;this.mapper=mapper;}
 @GetMapping("/state")
 public ResponseEntity<?> getState(){
  try {
   AppState state=repository.findById("main").orElse(null);
   if(state==null)return ResponseEntity.ok(mapper.createObjectNode()
    .putArray("startups").addAll(mapper.createArrayNode()));
   return ResponseEntity.ok(mapper.readTree(state.getPayload()));
  } catch(Exception ex){return ResponseEntity.internalServerError().body(Map.of("error","Unable to read saved workspace data"));}
 }
 @PutMapping("/state")
 public ResponseEntity<?> saveState(@RequestBody JsonNode body){
  if(body==null||!body.isObject())return ResponseEntity.badRequest().body(Map.of("error","Expected JSON object"));
  try {
   String json=mapper.writeValueAsString(body);
   AppState state=repository.findById("main").orElseGet(()->new AppState("main","{}"));
   state.setPayload(json);repository.save(state);
   return ResponseEntity.ok(Map.of("saved",true,"message","VENTURE ONE data saved"));
  } catch(Exception ex){return ResponseEntity.internalServerError().body(Map.of("error","Unable to save workspace data"));}
 }
 @GetMapping("/health") public Map<String,String> health(){return Map.of("status","UP","app","VENTURE ONE");}
}