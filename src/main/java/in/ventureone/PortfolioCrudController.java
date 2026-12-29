package in.ventureone;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Normalized CRUD API for Venture One startup and task records.
 * The legacy /api/state endpoint remains untouched during the staged migration.
 */
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class PortfolioCrudController {
    private final JdbcTemplate jdbc;

    public PortfolioCrudController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/startups")
    public List<Map<String, Object>> startups() {
        return jdbc.queryForList("""
            SELECT id, name, legal_name AS legal, industry, stage, website,
                   founded_on AS date, description AS description, created_at AS created,
                   updated_at
            FROM venture_startups ORDER BY id
            """);
    }

    @PostMapping("/startups")
    public ResponseEntity<?> createStartup(@RequestBody Map<String, Object> body) {
        if (blank(body.get("name")) || body.get("id") == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "Startup id and name are required"));
        }
        jdbc.update("""
            INSERT INTO venture_startups
              (id,name,legal_name,industry,stage,website,founded_on,description,created_at,metadata,updated_at)
            VALUES (?, ?, ?, ?, ?, ?, NULLIF(?, '')::date, ?, NULLIF(?, '')::date, '{}'::jsonb, now())
            ON CONFLICT (id) DO UPDATE SET
              name=EXCLUDED.name, legal_name=EXCLUDED.legal_name, industry=EXCLUDED.industry,
              stage=EXCLUDED.stage, website=EXCLUDED.website, founded_on=EXCLUDED.founded_on,
              description=EXCLUDED.description, updated_at=now()
            """,
            number(body.get("id")), str(body.get("name")), str(body.get("legal")),
            str(body.get("industry")), str(body.get("stage")), str(body.get("website")),
            str(body.get("date")), str(body.get("description")), str(body.get("created")));
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("saved", true, "id", number(body.get("id"))));
    }

    @PutMapping("/startups/{id}")
    public ResponseEntity<?> updateStartup(@PathVariable long id, @RequestBody Map<String, Object> body) {
        int changed = jdbc.update("""
            UPDATE venture_startups SET name=?, legal_name=?, industry=?, stage=?, website=?,
              founded_on=NULLIF(?, '')::date, description=?, updated_at=now()
            WHERE id=?
            """,
            str(body.get("name")), str(body.get("legal")), str(body.get("industry")),
            str(body.get("stage")), str(body.get("website")), str(body.get("date")),
            str(body.get("description")), id);
        return changed == 0 ? ResponseEntity.notFound().build() : ResponseEntity.ok(Map.of("saved", true));
    }

    @DeleteMapping("/startups/{id}")
    public ResponseEntity<?> deleteStartup(@PathVariable long id) {
        int changed = jdbc.update("DELETE FROM venture_startups WHERE id=?", id);
        return changed == 0 ? ResponseEntity.notFound().build() : ResponseEntity.ok(Map.of("deleted", true));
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

    private static boolean blank(Object value) {
        return value == null || value.toString().isBlank();
    }

    private static String str(Object value) {
        return value == null ? "" : value.toString();
    }

    private static long number(Object value) {
        return Long.parseLong(value.toString());
    }

    private static boolean done(Map<String, Object> body) {
        Object value = body.get("done");
        return Boolean.TRUE.equals(value) || "true".equalsIgnoreCase(str(value));
    }
}
