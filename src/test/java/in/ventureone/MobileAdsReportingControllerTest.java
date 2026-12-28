package in.ventureone;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class MobileAdsReportingControllerTest {
    @Test void rejectsUnityReportWithoutIntegrationKey() throws Exception {
        MobileAdsReportingService service = mock(MobileAdsReportingService.class);
        var controller = new MobileAdsReportingController(service, "x".repeat(40));
        var response = controller.unityReport(null, java.time.LocalDate.parse("2026-12-01"),
                java.time.LocalDate.parse("2026-12-02"));
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(service);
    }

    @Test void rejectsAppLovinReportWithoutIntegrationKey() throws Exception {
        MobileAdsReportingService service = mock(MobileAdsReportingService.class);
        var controller = new MobileAdsReportingController(service, "x".repeat(40));
        var response = controller.applovinReport("wrong", java.time.LocalDate.parse("2026-12-01"),
                java.time.LocalDate.parse("2026-12-02"));
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(service);
    }

    @Test void reportsUnityNotReadyWhenProviderCredentialsAreMissing() throws Exception {
        MobileAdsReportingService service = mock(MobileAdsReportingService.class);
        when(service.unityConfigured()).thenReturn(false);
        var controller = new MobileAdsReportingController(service, "x".repeat(40));
        var response = controller.unityReport("x".repeat(40), java.time.LocalDate.parse("2026-12-01"),
                java.time.LocalDate.parse("2026-12-02"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        verify(service).unityConfigured();
        verifyNoMoreInteractions(service);
    }

    @Test void reportsAppLovinNotReadyWhenReportKeyIsMissing() throws Exception {
        MobileAdsReportingService service = mock(MobileAdsReportingService.class);
        when(service.applovinConfigured()).thenReturn(false);
        var controller = new MobileAdsReportingController(service, "x".repeat(40));
        var response = controller.applovinReport("x".repeat(40), java.time.LocalDate.parse("2026-12-01"),
                java.time.LocalDate.parse("2026-12-02"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        verify(service).applovinConfigured();
        verifyNoMoreInteractions(service);
    }
}
