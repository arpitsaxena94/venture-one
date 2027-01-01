package in.ventureone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Startup records are stored in the legacy venture_one_state JSON document.
 * Keep that document as the canonical store until the normalized table migration
 * has been applied to every environment. Task CRUD remains table-backed.
 */
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class PortfolioCrudController {
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final AppStateRepository stateRepository;
    private final ObjectMapper mapper;

    public PortfolioCrudController(org.springframework.jdbc.core.JdbcTemplate jdbc,
                                   AppStateRepository stateRepository,
                                   ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.stateRepository = stateRepository;
        this.mapper = mapper;
    }

    @GetMapping("/startups")
    public List<Map<String, Object>> startups(Authentication authentication) {
        JsonNode payload = readWorkspace(accountKey(authentication));
        JsonNode records = payload.path("startups");
        List<Map<String, Object>> result = new ArrayList<>();
        if (records.isArray()) {
            for (JsonNode node : records) {
                Map<String, Object> row = mapper.convertValue(node, Map.class);
                if (!row.containsKey("description") && row.containsKey("desc")) {
                    row.put("description", row.get("desc"));
                }
                result.add(row);
            }
        }
        return result;
    }

    @PostMapping("/startups")
    public ResponseEntity<?> createStartup(Authentication authentication, @RequestBody Map<String, Object> body) {
        if (blank(body.get("name")) || body.get("id") == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Startup id and name are required"));
        }
        ArrayNode records = startupArray(accountKey(authentication));
        ObjectNode incoming = mapper.valueToTree(body);
        boolean replaced = false;
        for (int i = 0; i < records.size(); i++) {
            if (records.get(i).path("id").asLong(Long.MIN_VALUE) == number(body.get("id"))) {
                records.set(i, incoming);
                replaced = true;
                break;
            }
        }
        if (!replaced) records.add(incoming);
        saveWorkspace(accountKey(authentication), records);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("saved", true, "id", number(body.get("id"))));
    }

    @PutMapping("/startups/{id}")
    public ResponseEntity<?> updateStartup(Authentication authentication, @PathVariable long id, @RequestBody Map<String, Object> body) {
        ArrayNode records = startupArray(accountKey(authentication));
        for (int i = 0; i < records.size(); i++) {
            if (records.get(i).path("id").asLong(Long.MIN_VALUE) == id) {
                ObjectNode updated = mapper.valueToTree(body);
                updated.put("id", id);
                records.set(i, updated);
                saveWorkspace(accountKey(authentication), records);
                return ResponseEntity.ok(Map.of("saved", true));
            }
        }
        return ResponseEntity.notFound().build();
    }

    @DeleteMapping("/startups/{id}")
    public ResponseEntity<?> deleteStartup(Authentication authentication, @PathVariable long id) {
        ArrayNode records = startupArray(accountKey(authentication));
        for (int i = records.size() - 1; i >= 0; i--) {
            if (records.get(i).path("id").asLong(Long.MIN_VALUE) == id) records.remove(i);
        }
        saveWorkspace(accountKey(authentication), records);
        return ResponseEntity.ok(Map.of("deleted", true));
    }

    private String accountKey(Authentication authentication) {
        if (authentication == null || blank(authentication.getName())) throw new IllegalStateException("Authenticated account is required");
        return authentication.getName().trim().toLowerCase(java.util.Locale.ROOT);
    }

    private JsonNode readWorkspace(String accountKey) {
        AppState state = stateRepository.findById(accountKey).orElse(null);
        if (state == null || blank(state.getPayload())) return mapper.createObjectNode();
        try {
            JsonNode payload = mapper.readTree(state.getPayload());
            return payload != null && payload.isObject() ? payload : mapper.createObjectNode();
        } catch (Exception exception) {
            throw new IllegalStateException("Venture One workspace data is not valid JSON", exception);
        }
    }

    private ArrayNode startupArray(String accountKey) {
        JsonNode existing = readWorkspace(accountKey).path("startups");
        return existing.isArray() ? (ArrayNode) existing.deepCopy() : mapper.createArrayNode();
    }

    private void saveWorkspace(String accountKey, ArrayNode startups) {
        AppState state = stateRepository.findById(accountKey).orElseGet(() -> new AppState(accountKey, "{}"));
        ObjectNode payload;
        try {
            JsonNode parsed = blank(state.getPayload()) ? mapper.createObjectNode() : mapper.readTree(state.getPayload());
            payload = parsed != null && parsed.isObject() ? (ObjectNode) parsed : mapper.createObjectNode();
        } catch (Exception exception) {
            throw new IllegalStateException("Venture One workspace data is not valid JSON", exception);
        }
        payload.set("startups", startups);
        try {
            state.setPayload(mapper.writeValueAsString(payload));
            stateRepository.save(state);
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to save Venture One startup records", exception);
        }
    }

    @GetMapping("/tasks")
    public List<Map<String, Object>> tasks() {
        return jdbc.queryForList("""
            SELECT id, startup_id AS "startupId", title, task_type AS type, owner,
                   priority, CASE WHEN status='completed' THEN true ELSE false END AS done,
                   status, due_date AS due, created_at AS created, updated_at
            FROM venture_tasks ORDER BY id
            """);
    }

    @PostMapping("/tasks")
    public ResponseEntity<?> createTask(@RequestBody Map<String, Object> body) {
        if (body.get("id") == null || blank(body.get("title"))) {
            return ResponseEntity.badRequest().body(Map.of("error", "Task id and title are required"));
        }
        jdbc.update("""
            INSERT INTO venture_tasks
              (id,startup_id,title,task_type,owner,priority,status,due_date,created_at,metadata,updated_at)
            VALUES (?, NULLIF(?, '')::bigint, ?, ?, ?, ?, ?, NULLIF(?, '')::date,
                    NULLIF(?, '')::date, '{}'::jsonb, now())
            ON CONFLICT (id) DO UPDATE SET
              startup_id=EXCLUDED.startup_id, title=EXCLUDED.title, task_type=EXCLUDED.task_type,
              owner=EXCLUDED.owner, priority=EXCLUDED.priority, status=EXCLUDED.status,
              due_date=EXCLUDED.due_date, updated_at=now()
            """,
            number(body.get("id")), str(body.get("startupId")), str(body.get("title")),
            str(body.get("type")), str(body.get("owner")), str(body.get("priority")),
            done(body) ? "completed" : "open", str(body.get("due")), str(body.get("created")));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("saved", true, "id", number(body.get("id"))));
    }

    @PutMapping("/tasks/{id}")
    public ResponseEntity<?> updateTask(@PathVariable long id, @RequestBody Map<String, Object> body) {
        int changed = jdbc.update("""
            UPDATE venture_tasks SET startup_id=NULLIF(?, '')::bigint, title=?, task_type=?,
              owner=?, priority=?, status=?, due_date=NULLIF(?, '')::date, updated_at=now()
            WHERE id=?
            """,
            str(body.get("startupId")), str(body.get("title")), str(body.get("type")),
            str(body.get("owner")), str(body.get("priority")), done(body) ? "completed" : "open",
            str(body.get("due")), id);
        return changed == 0 ? ResponseEntity.notFound().build() : ResponseEntity.ok(Map.of("saved", true));
    }

    @DeleteMapping("/tasks/{id}")
    public ResponseEntity<?> deleteTask(@PathVariable long id) {
        int changed = jdbc.update("DELETE FROM venture_tasks WHERE id=?", id);
        return changed == 0 ? ResponseEntity.notFound().build() : ResponseEntity.ok(Map.of("deleted", true));
    }

    private static boolean blank(Object value) { return value == null || value.toString().isBlank(); }
    private static String str(Object value) { return value == null ? "" : value.toString(); }
    private static long number(Object value) { return Long.parseLong(value.toString()); }
    private static boolean done(Map<String, Object> body) {
        Object value = body.get("done");
        return Boolean.TRUE.equals(value) || "true".equalsIgnoreCase(str(value));
    }
}
