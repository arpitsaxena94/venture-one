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

    @Test void startsGoogleAdManagerReportAsEstimateOnly() throws Exception {
        GoogleAdsReportingService google = mock(GoogleAdsReportingService.class);
        MobileAdsReportingService mobile = mock(MobileAdsReportingService.class);
        when(google.adManagerConfigured()).thenReturn(true);
        when(google.runAdManagerReport()).thenReturn(new ObjectMapper().readTree(
                "{\\"provider\\":\\"GOOGLE_AD_MANAGER\\",\\"operation\\":\\"networks/123/operations/reports/runs/run_1\\",\\"status\\":\\"RUNNING\\"}"));
        var result = new LiveAdReportController(google, mobile).runGoogleAdManagerReport();
        assertEquals("RUNNING", result.get("status"));
        assertEquals(true, result.get("estimated"));
        assertEquals(false, result.get("ledger_imported"));
        verify(google).runAdManagerReport();
    }

    @Test void pollsGoogleAdManagerReportWithoutLedgerImport() throws Exception {
        GoogleAdsReportingService google = mock(GoogleAdsReportingService.class);
        MobileAdsReportingService mobile = mock(MobileAdsReportingService.class);
        when(google.adManagerConfigured()).thenReturn(true);
        when(google.getAdManagerReportRun("run_1", null)).thenReturn(new ObjectMapper().readTree(
                "{\\"provider\\":\\"GOOGLE_AD_MANAGER\\",\\"status\\":\\"COMPLETED\\",\\"done\\":true,\\"report_rows\\":[{}]}"));
        var result = new LiveAdReportController(google, mobile).getGoogleAdManagerReport("run_1", null);
        assertEquals("COMPLETED", result.get("status"));
        assertEquals(false, result.get("ledger_imported"));
        verify(google).getAdManagerReportRun("run_1", null);
    }

    @Test void doesNotCallGoogleAdManagerWhenNotConfigured() throws Exception {
        GoogleAdsReportingService google = mock(GoogleAdsReportingService.class);
        MobileAdsReportingService mobile = mock(MobileAdsReportingService.class);
        when(google.adManagerConfigured()).thenReturn(false);
        var result = new LiveAdReportController(google, mobile).runGoogleAdManagerReport();
        assertEquals("NOT_CONFIGURED", result.get("status"));
        verify(google, never()).runAdManagerReport();
    }
}
