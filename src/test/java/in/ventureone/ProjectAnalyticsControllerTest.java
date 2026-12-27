package in.ventureone;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class ProjectAnalyticsControllerTest {
    @Test
    void visitorIngestionRejectsMissingSecretWithoutWriting() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ProjectAnalyticsController controller = new ProjectAnalyticsController(jdbc, "configured-secret-that-is-long-enough-123");

        var response = controller.ingestVisitor(null, Map.of(
                "source_app", "sample-app",
                "event_id", "event-1",
                "visitor_hash", "a".repeat(64)
        ));

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void visitorIngestionRejectsMalformedVisitorHash() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        String secret = "configured-secret-that-is-long-enough-123";
        ProjectAnalyticsController controller = new ProjectAnalyticsController(jdbc, secret);

        var response = controller.ingestVisitor(secret, Map.of(
                "source_app", "sample-app",
                "event_id", "event-1",
                "visitor_hash", "not-a-sha256-hash"
        ));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void analyticsRejectsInvalidProjectKeyBeforeQueryingDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        ProjectAnalyticsController controller = new ProjectAnalyticsController(jdbc, "");

        var response = controller.projectAnalytics("../other-project");

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }
}
