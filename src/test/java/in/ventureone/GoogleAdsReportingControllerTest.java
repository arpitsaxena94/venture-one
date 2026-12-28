package in.ventureone;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GoogleAdsReportingControllerTest {
    @Test void rejectsAdMobReportWithoutIntegrationKey() throws Exception {
        GoogleAdsReportingService service = mock(GoogleAdsReportingService.class);
        GoogleAdsReportingController controller = new GoogleAdsReportingController(service, "x".repeat(40));
        var response = controller.admobReport(null, java.time.LocalDate.parse("2026-12-01"),
                java.time.LocalDate.parse("2026-12-02"));
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(service);
    }

    @Test void doesNotCallAdMobWhenCredentialsAreMissing() throws Exception {
        GoogleAdsReportingService service = mock(GoogleAdsReportingService.class);
        when(service.admobConfigured()).thenReturn(false);
        GoogleAdsReportingController controller = new GoogleAdsReportingController(service, "x".repeat(40));
        var response = controller.admobReport("x".repeat(40), java.time.LocalDate.parse("2026-12-01"),
                java.time.LocalDate.parse("2026-12-02"));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        verify(service).admobConfigured();
        verifyNoMoreInteractions(service);
    }

    @Test void doesNotStartAdManagerReportWhenCredentialsAreMissing() throws Exception {
        GoogleAdsReportingService service = mock(GoogleAdsReportingService.class);
        when(service.adManagerConfigured()).thenReturn(false);
        GoogleAdsReportingController controller = new GoogleAdsReportingController(service, "x".repeat(40));
        var response = controller.runAdManagerReport("x".repeat(40));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        verify(service).adManagerConfigured();
        verifyNoMoreInteractions(service);
    }
}
