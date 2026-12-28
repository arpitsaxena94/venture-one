package in.ventureone;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RevenueIntelligenceControllerTest {
    @Test void returnsVerifiedLedgerTotalsAndProviderReadiness() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        IntegrationStatusController readiness = mock(IntegrationStatusController.class);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(2);
        when(readiness.status()).thenReturn(Map.of("stripe_webhook_ready", true, "admob_reporting_ready", false));

        var controller = new RevenueIntelligenceController(jdbc, readiness);
        var result = controller.overview(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-28"), null);

        assertEquals("2026-12-01", result.get("start_date"));
        assertEquals("2026-12-28", result.get("end_date"));
        assertEquals(2, result.get("events_without_timestamp"));
        assertEquals(false, ((Map<?, ?>) result.get("provider_readiness")).get("admob_reporting_ready"));
        assertTrue(result.containsKey("provider_breakdown"));
        assertTrue(result.containsKey("daily_trend"));
        assertEquals("all apps", result.get("source_app_filter"));
        verify(jdbc, times(3)).queryForList(anyString(), any(Object[].class));
    }

    @Test void filtersAllRevenueQueriesToSelectedAppWorkspace() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        IntegrationStatusController readiness = mock(IntegrationStatusController.class);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        when(readiness.status()).thenReturn(Map.of());

        var controller = new RevenueIntelligenceController(jdbc, readiness);
        var result = controller.overview(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-28"), "shiva-dham");

        assertEquals("shiva-dham", result.get("source_app_filter"));
        var queries = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc, times(3)).queryForList(queries.capture(), any(Object[].class));
        assertTrue(queries.getAllValues().stream().allMatch(sql -> sql.contains("regexp_replace(regexp_replace(lower(source_app)")));
    }

    @Test void rejectsInvalidAppKeyBeforeQueryingDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        IntegrationStatusController readiness = mock(IntegrationStatusController.class);
        var controller = new RevenueIntelligenceController(jdbc, readiness);

        assertThrows(IllegalArgumentException.class, () -> controller.overview(
                LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-28"), "bad app key"));
        verifyNoInteractions(jdbc);
        verifyNoInteractions(readiness);
    }

    @Test void rejectsInvalidDateRangeBeforeQueryingDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        IntegrationStatusController readiness = mock(IntegrationStatusController.class);
        var controller = new RevenueIntelligenceController(jdbc, readiness);

        assertThrows(IllegalArgumentException.class, () -> controller.overview(
                LocalDate.parse("2026-12-29"), LocalDate.parse("2026-12-28"), null));
        verifyNoInteractions(jdbc);
        verifyNoInteractions(readiness);
    }
}
