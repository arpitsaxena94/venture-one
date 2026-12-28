package in.ventureone;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
    void visitorTrendQueryIncludesDaysWithoutEvents() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        Map<String, Object> metrics = new java.util.LinkedHashMap<>();
        metrics.put("event_count", 1L);
        metrics.put("visitors_all_time", 1L);
        metrics.put("pageviews_today", 0L);
        metrics.put("pageviews_7d", 1L);
        metrics.put("pageviews_30d", 1L);
        metrics.put("visitors_today", 0L);
        metrics.put("visitors_7d", 1L);
        metrics.put("visitors_30d", 1L);
        metrics.put("last_visit", null);
        when(jdbc.queryForMap(anyString(), eq("sample-app"))).thenReturn(metrics);
        when(jdbc.queryForList(anyString(), eq("sample-app"))).thenReturn(java.util.List.of());
        when(jdbc.queryForList(anyString(), eq("sample-app"), eq("sample-app"))).thenReturn(java.util.List.of());

        ProjectAnalyticsController controller = new ProjectAnalyticsController(jdbc, "");
        controller.projectAnalytics("sample-app");

        org.mockito.ArgumentCaptor<String> sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc, times(3)).queryForList(sql.capture(), eq("sample-app"));
        assertTrue(sql.getAllValues().stream()
                .anyMatch(query -> query.contains("generate_series") && query.contains("LEFT JOIN")));
        org.mockito.ArgumentCaptor<String> revenueSql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForList(revenueSql.capture(), eq("sample-app"), eq("sample-app"));
        assertTrue(revenueSql.getValue().contains("CROSS JOIN streams"));
        assertTrue(revenueSql.getValue().contains("generate_series"));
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
