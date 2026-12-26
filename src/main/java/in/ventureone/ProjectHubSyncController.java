package in.ventureone;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@RestController
@RequestMapping("/api/integrations/projecthub")
public class ProjectHubSyncController {
    private static final Set<String> PROJECT_STATUSES = Set.of("planning", "active", "completed", "on_hold", "archived");
    private static final Set<String> TASK_STATUSES = Set.of("todo", "in_progress", "done", "blocked", "cancelled");
    private static final Set<String> PRIORITIES = Set.of("low", "medium", "high", "critical");
    private static final Set<String> HEALTH = Set.of("on_track", "at_risk", "off_track");
    private final JdbcTemplate jdbc;
    private final String syncKey;

    public ProjectHubSyncController(JdbcTemplate jdbc,
            @Value("${PROJECTHUB_SYNC_API_KEY:}") String syncKey) {
        this.jdbc = jdbc;
        this.syncKey = syncKey == null ? "" : syncKey;
    }

    @PostMapping("/sync")
    @Transactional
    public ResponseEntity<?> sync(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody Map<String, Object> body) {
        String supplied = authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7) : "";
        if (syncKey.length() < 32 || supplied.isBlank() || !constantTimeEquals(supplied, syncKey)) {
            return ResponseEntity.status(401).body(Map.of("error", "Invalid ProjectHub sync credentials."));
        }
        String error = validate(body);
        if (error != null) return ResponseEntity.badRequest().body(Map.of("error", error));

        String source = str(body.get("source"));
        Map<String, Object> project = map(body.get("project"));
        List<?> tasks = (List<?>) body.get("tasks");
        String externalKey = str(project.get("external_key"));

        jdbc.update("""
            INSERT INTO projecthub_projects
              (source, external_key, name, description, category, status, health, priority, progress,
               github_repo_full_name, github_url, github_default_branch, live_url,
               testing_status, production_status, test_passed, test_failed, build_count)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            ON CONFLICT (source, external_key) DO UPDATE SET
              name=EXCLUDED.name, description=EXCLUDED.description, category=EXCLUDED.category,
              status=EXCLUDED.status, health=EXCLUDED.health, priority=EXCLUDED.priority,
              progress=EXCLUDED.progress, github_repo_full_name=EXCLUDED.github_repo_full_name,
              github_url=EXCLUDED.github_url, github_default_branch=EXCLUDED.github_default_branch,
              live_url=EXCLUDED.live_url, testing_status=EXCLUDED.testing_status,
              production_status=EXCLUDED.production_status, test_passed=EXCLUDED.test_passed,
              test_failed=EXCLUDED.test_failed, build_count=EXCLUDED.build_count, updated_at=now()
            """,
            source, externalKey, str(project.get("name")), orEmpty(project.get("description")),
            orDefault(project.get("category"), "General"), orDefault(project.get("status"), "active"),
            orDefault(project.get("health"), "on_track"), orDefault(project.get("priority"), "medium"),
            number(project.get("progress"), 0), nullable(project.get("github_repo_full_name")),
            nullable(project.get("github_url")), nullable(project.get("github_default_branch")),
            nullable(project.get("live_url")), orDefault(project.get("testing_status"), "unknown"),
            orDefault(project.get("production_status"), "unknown"), number(project.get("test_passed"), 0),
            number(project.get("test_failed"), 0), number(project.get("build_count"), 0));

        Long projectId = jdbc.queryForObject(
            "SELECT id FROM projecthub_projects WHERE source=? AND external_key=?", Long.class, source, externalKey);
        int created = 0, updated = 0;
        for (Object item : tasks) {
            Map<String, Object> task = map(item);
            int changed = jdbc.update("""
                INSERT INTO projecthub_tasks
                  (project_id, external_key, title, description, status, priority, start_date, due_date, position)
                VALUES (?,?,?,?,?,?,?,?,?)
                ON CONFLICT (project_id, external_key) DO UPDATE SET
                  title=EXCLUDED.title, description=EXCLUDED.description, status=EXCLUDED.status,
                  priority=EXCLUDED.priority, start_date=EXCLUDED.start_date, due_date=EXCLUDED.due_date,
                  position=EXCLUDED.position, updated_at=now()
                """,
                projectId, str(task.get("external_key")), str(task.get("title")),
                orEmpty(task.get("description")), orDefault(task.get("status"), "todo"),
                orDefault(task.get("priority"), "medium"), nullable(task.get("start_date")),
                nullable(task.get("due_date")), tasks.indexOf(item));
            if (changed > 0) updated++;
        }
        return ResponseEntity.ok(Map.of("ok", true, "source", source,
            "project", Map.of("external_key", externalKey, "synced", true),
            "tasks", Map.of("received", tasks.size(), "upserted", updated)));
    }

    @GetMapping("/projects")
    public List<Map<String, Object>> projects() {
        return jdbc.queryForList("""
            SELECT p.id, p.source, p.external_key, p.name, p.status, p.health, p.priority,
                   p.progress, p.github_repo_full_name, p.live_url, p.updated_at,
                   COUNT(t.id) AS task_count
            FROM projecthub_projects p LEFT JOIN projecthub_tasks t ON t.project_id=p.id
            GROUP BY p.id ORDER BY p.name
            """);
    }

    private String validate(Map<String, Object> body) {
        if (body == null || !validString(body.get("source"), 64, true) ||
            !str(body.get("source")).matches("[a-zA-Z0-9][a-zA-Z0-9._-]*"))
            return "source must be a short identifier.";
        Map<String, Object> p = map(body.get("project"));
        if (p.isEmpty() || !validString(p.get("external_key"), 180, true) ||
            !validString(p.get("name"), 160, true)) return "project.external_key and project.name are required.";
        for (String k : List.of("description", "category", "github_repo_full_name", "github_url",
                "github_default_branch", "live_url", "testing_status", "production_status"))
            if (!validString(p.get(k), k.equals("description") ? 5000 : 500, false))
                return "Invalid project field: " + k;
        if (!oneOf(p, "status", PROJECT_STATUSES) || !oneOf(p, "priority", PRIORITIES) ||
            !oneOf(p, "health", HEALTH)) return "Invalid project status, priority, or health.";
        for (String k : List.of("progress", "test_passed", "test_failed", "build_count")) {
            if (p.get(k) != null && (!isInteger(p.get(k)) || number(p.get(k), -1) < 0 ||
                number(p.get(k), -1) > (k.equals("progress") ? 100 : 1000000)))
                return "Invalid numeric project field: " + k;
        }
        if (!(body.get("tasks") instanceof List<?> tasks) || tasks.size() > 100)
            return "tasks must be an array containing at most 100 items.";
        Set<String> seen = new HashSet<>();
        for (Object item : tasks) {
            Map<String, Object> t = map(item);
            if (!validString(t.get("external_key"), 180, true) ||
                !validString(t.get("title"), 240, true) ||
                !validString(t.get("description"), 5000, false) ||
                !oneOf(t, "status", TASK_STATUSES) || !oneOf(t, "priority", PRIORITIES) ||
                !validDate(t.get("start_date")) || !validDate(t.get("due_date")))
                return "A task has an invalid field, status, priority, or date.";
            if (!seen.add(str(t.get("external_key")))) return "Task external_key values must be unique.";
        }
        return null;
    }

    private boolean oneOf(Map<String,Object> m, String key, Set<String> allowed) {
        return m.get(key) == null || str(m.get(key)).isEmpty() || allowed.contains(str(m.get(key)));
    }
    private boolean validDate(Object v) {
        if (v == null || str(v).isEmpty()) return true;
        if (!(v instanceof String s) || !s.matches("\\d{4}-\\d{2}-\\d{2}")) return false;
        try { java.time.LocalDate.parse(s); return true; } catch (Exception e) { return false; }
    }
    private boolean validString(Object v, int max, boolean required) {
        return v == null ? !required : v instanceof String s && (required ? !s.isBlank() : true) && s.length() <= max;
    }
    private boolean isInteger(Object v) { return v instanceof Number n && n.doubleValue() == n.longValue(); }
    private long number(Object v, long fallback) { return v instanceof Number n ? n.longValue() : fallback; }
    private String str(Object v) { return v == null ? "" : String.valueOf(v).trim(); }
    private String orEmpty(Object v) { return v == null ? "" : String.valueOf(v); }
    private String orDefault(Object v, String d) { return str(v).isEmpty() ? d : str(v); }
    private Object nullable(Object v) { return v == null || str(v).isEmpty() ? null : v; }
    @SuppressWarnings("unchecked")
    private Map<String,Object> map(Object v) { return v instanceof Map<?,?> ? (Map<String,Object>) v : Collections.emptyMap(); }
    private boolean constantTimeEquals(String a, String b) {
        try {
            byte[] x = MessageDigest.getInstance("SHA-256").digest(a.getBytes(StandardCharsets.UTF_8));
            byte[] y = MessageDigest.getInstance("SHA-256").digest(b.getBytes(StandardCharsets.UTF_8));
            return MessageDigest.isEqual(x, y);
        } catch (Exception e) { return false; }
    }
}
