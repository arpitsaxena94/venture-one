package in.ventureone;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LiveAdReportControllerTest {
    @Test void reportsUnconfiguredProvidersWithoutCallingExternalApis() throws Exception {
        GoogleAdsReportingService google = mock(GoogleAdsReportingService.class);
        MobileAdsReportingService mobile = mock(MobileAdsReportingService.class);
        when(google.admobConfigured()).thenReturn(false);
        when(mobile.unityConfigured()).thenReturn(false);
        when(mobile.applovinConfigured()).thenReturn(false);

        var result = new LiveAdReportController(google, mobile).reports(
                LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-28"));

        assertEquals(false, result.get("ledger_imported"));
        assertEquals("provider_estimates_not_settlement", result.get("report_type"));
        var reports = (java.util.List<?>) result.get("reports");
        assertEquals(3, reports.size());
        assertEquals("NOT_CONFIGURED", ((java.util.Map<?, ?>) reports.get(0)).get("status"));
        verify(google, never()).admobReport(any(), any());
        verify(mobile, never()).unityReport(any(), any());
        verify(mobile, never()).applovinReport(any(), any());
    }

    @Test void includesAvailableReportsButNeverMarksThemImported() throws Exception {
        GoogleAdsReportingService google = mock(GoogleAdsReportingService.class);
        MobileAdsReportingService mobile = mock(MobileAdsReportingService.class);
        when(google.admobConfigured()).thenReturn(true);
        when(mobile.unityConfigured()).thenReturn(false);
        when(mobile.applovinConfigured()).thenReturn(false);
        when(google.admobReport(any(), any())).thenReturn(new ObjectMapper().readTree(
                "{\"provider\":\"ADMOB\",\"row_count\":1,\"rows\":[{}]}"));

        var result = new LiveAdReportController(google, mobile).reports(
                LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-28"));

        var reports = (java.util.List<?>) result.get("reports");
        var admob = (java.util.Map<?, ?>) reports.get(0);
        assertEquals("AVAILABLE", admob.get("status"));
        assertEquals(true, admob.get("estimated"));
        assertEquals(false, admob.get("ledger_imported"));
    }

    @Test void rejectsRangesLongerThanFortyFiveDays() {
        GoogleAdsReportingService google = mock(GoogleAdsReportingService.class);
        MobileAdsReportingService mobile = mock(MobileAdsReportingService.class);
        var controller = new LiveAdReportController(google, mobile);
        assertThrows(IllegalArgumentException.class, () -> controller.reports(
                LocalDate.parse("2026-10-01"), LocalDate.parse("2026-12-28")));
        verifyNoInteractions(google, mobile);
    }
}
