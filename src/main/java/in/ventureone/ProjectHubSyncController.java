package in.ventureone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import jakarta.annotation.PostConstruct;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/integrations/projecthub")
public class ProjectHubSyncController {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final String syncKey;

    public ProjectHubSyncController(JdbcTemplate jdbc, ObjectMapper mapper,
            @Value("${PROJECTHUB_SYNC_API_KEY:}") String syncKey) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.syncKey = syncKey == null ? "" : syncKey;
    }

    @PostConstruct
    public void initialisePortfolioStore() {
        jdbc.execute("""
            CREATE TABLE IF NOT EXISTS venture_projecthub_projects (
                projecthub_project_id VARCHAR(120) PRIMARY KEY,
                name VARCHAR(200) NOT NULL,
                status VARCHAR(40) NOT NULL,
                progress INTEGER NOT NULL CHECK (progress BETWEEN 0 AND 100),
                github_url TEXT,
                payload JSONB NOT NULL,
                synced_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            )
            """);
        jdbc.execute("CREATE INDEX IF NOT EXISTS idx_venture_projecthub_projects_status ON venture_projecthub_projects(status)");
        String payload = """
            {
              "source":"ProjectHub",
              "category":"Game / Software",
              "description":"Dimension Shift web game. Render staging web launch is live; Windows EXE and Android APK packaging remain in progress.",
              "health":"on_track",
              "priority":"high",
              "live_url":"https://dimension-game-staging.onrender.com",
              "staging_url":"https://dimension-game-staging.onrender.com",
              "staging_status":"live",
              "github_repo_full_name":"arpitsaxena94/dimension_game",
              "github_url":"https://github.com/arpitsaxena94/dimension_game",
              "branch":"feature/dimension-shift-complete-v1",
              "launch_date":"2027-01-01",
              "stats":{"tasks_total":10,"tasks_done":4,"tasks_open":6,"milestones_total":6,"milestones_completed":1,"activity_events":4,"daily_reports":1},
              "tasks":[
                {"title":"Audit source & dependencies","status":"done","priority":"high"},
                {"title":"Build Android APK release","status":"in_progress","priority":"high"},
                {"title":"Build Windows EXE installer","status":"in_progress","priority":"high"},
                {"title":"Game business & monetisation launch plan","status":"in_progress","priority":"high"},
                {"title":"Integrate Portal Themes purchase and apply flow","status":"done","priority":"high","due_date":"2027-01-01"},
                {"title":"Launch Dimension Shift web game on Render staging","status":"done","priority":"high","due_date":"2027-01-01"},
                {"title":"Modernise UI/UX","status":"in_progress","priority":"high"},
                {"title":"QA, package & release","status":"in_progress","priority":"high"},
                {"title":"Reposition Quick Controls and Dimensional Encounters below Discovery Logs","status":"done","priority":"medium","due_date":"2027-01-01"},
                {"title":"Validate monetisation & Venture One setup","status":"todo","priority":"medium"}
              ],
              "milestones":[
                {"title":"Dimension Shift — Web Launch","status":"completed","due_date":"2027-01-01"},
                {"title":"Source audit complete","status":"upcoming"},
                {"title":"Modern desktop UX ready","status":"upcoming"},
                {"title":"Windows installer QA passed","status":"upcoming"},
                {"title":"Monetisation readiness","status":"upcoming"},
                {"title":"Version 1.0.0 — Playable Game & Store Release","status":"upcoming"}
              ],
              "daily_report":{"date":"2027-01-01","title":"Dimension Shift — Web Launch Report","summary":"Dimension Shift web game launched on Render staging. Desktop and Android packages remain open."},
              "activity":[
                {"type":"project_launched","label":"Dimension Shift web launch","date":"2027-01-01"},
                {"type":"portal_themes_completed","label":"Portal Themes purchase and apply flow","date":"2027-01-01"},
                {"type":"layout_updated","label":"Discovery Logs layout updated","date":"2027-01-01"}
              ],
              "release_note":"Razorpay is test-mode only; no live payment or production-domain launch is claimed."
            }
            """;
        jdbc.update("""
            INSERT INTO venture_projecthub_projects
              (projecthub_project_id,name,status,progress,github_url,payload,synced_at)
            VALUES (?,?,?,?,?,CAST(? AS jsonb),?)
            ON CONFLICT (projecthub_project_id) DO UPDATE SET
              name=EXCLUDED.name,status=EXCLUDED.status,progress=EXCLUDED.progress,
              github_url=EXCLUDED.github_url,payload=EXCLUDED.payload,synced_at=EXCLUDED.synced_at
            """,
            "17603c34-cef2-4333-bbc1-0c3a71e64051","Dimension Shift","active",35,
            "https://github.com/arpitsaxena94/dimension_game",payload,
            java.sql.Timestamp.from(Instant.parse("2027-01-01T16:38:39Z")));
    }

    @PostMapping("/sync")
    @Transactional
    public ResponseEntity<?> sync(
            @RequestHeader(value = "X-ProjectHub-Sync-Key", required = false) String supplied,
            @RequestBody JsonNode body) throws Exception {
        if (syncKey.length() < 32 || supplied == null ||
                !MessageDigest.isEqual(syncKey.getBytes(StandardCharsets.UTF_8),
                        supplied.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(401).body(Map.of("error", "Invalid integration credentials"));
        }
        JsonNode projects = body == null ? null : body.get("projects");
        if (projects == null || !projects.isArray() || projects.isEmpty() || projects.size() > 100) {
            return ResponseEntity.badRequest().body(Map.of("error", "projects must contain 1 to 100 items"));
        }

        // Validate the complete batch before writing anything. A 400 response must
        // never leave a partially imported portfolio behind.
        Set<String> seen = new HashSet<>();
        for (JsonNode project : projects) {
            String id = text(project, "id");
            String name = text(project, "name");
            String status = text(project, "status");
            JsonNode progressNode = project == null ? null : project.get("progress");
            int progress = progressNode != null && progressNode.isIntegralNumber()
                    && progressNode.canConvertToInt() ? progressNode.asInt() : -1;
            if (project == null || !project.isObject() ||
                    id.isBlank() || id.length() > 120 || name.isBlank() || name.length() > 200 ||
                    status.isBlank() || status.length() > 40 || progress < 0 || progress > 100 ||
                    !seen.add(id)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Invalid or duplicate project record"));
            }
            JsonNode tasks = project.get("tasks");
            if (tasks != null && (!tasks.isArray() || tasks.size() > 500)) {
                return ResponseEntity.badRequest().body(Map.of("error", "tasks must be an array of at most 500 items"));
            }
            String githubUrl = text(project, "github_url");
            if (githubUrl.length() > 500 || (!githubUrl.isBlank() && !isGithubUrl(githubUrl))) {
                return ResponseEntity.badRequest().body(Map.of("error", "github_url must be a valid HTTPS GitHub URL"));
            }
            if (mapper.writeValueAsBytes(project).length > 65_536) {
                return ResponseEntity.badRequest().body(Map.of("error", "Each project payload must be at most 64 KiB"));
            }
        }

        int accepted = 0;
        for (JsonNode project : projects) {
            String id = text(project, "id");
            String name = text(project, "name");
            String status = text(project, "status");
            int progress = project.get("progress").asInt();
            String json = mapper.writeValueAsString(project);
            jdbc.update("""
                INSERT INTO venture_projecthub_projects
                  (projecthub_project_id, name, status, progress, github_url, payload, synced_at)
                VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), ?)
                ON CONFLICT (projecthub_project_id) DO UPDATE SET
                  name = EXCLUDED.name, status = EXCLUDED.status, progress = EXCLUDED.progress,
                  github_url = EXCLUDED.github_url, payload = EXCLUDED.payload,
                  synced_at = EXCLUDED.synced_at
                """,
                id, name, status, progress, nullableText(project, "github_url"),
                json, java.sql.Timestamp.from(Instant.now()));
            accepted++;
        }
        return ResponseEntity.ok(Map.of("accepted", accepted, "source", "ProjectHub"));
    }

    @GetMapping("/projects")
    public ResponseEntity<?> projects() {
        return ResponseEntity.ok(jdbc.queryForList("""
            SELECT projecthub_project_id, name, status, progress, github_url, payload, synced_at
            FROM venture_projecthub_projects
            ORDER BY name
            """));
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? "" : value.asText("").trim();
    }

    private boolean isGithubUrl(String value) {
        try {
            URI uri = URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme()) &&
                    "github.com".equalsIgnoreCase(uri.getHost()) &&
                    uri.getUserInfo() == null && uri.getQuery() == null && uri.getFragment() == null;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private Object nullableText(JsonNode node, String field) {
        String value = text(node, field);
        return value.isBlank() ? null : value;
    }
}
