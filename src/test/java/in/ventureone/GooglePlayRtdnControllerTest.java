package in.ventureone;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class GooglePlayRtdnControllerTest {
    @Test
    void reportsUnavailableUntilPubSubIdentityIsConfigured() {
        GooglePlayPurchaseVerifier verifier = mock(GooglePlayPurchaseVerifier.class);
        when(verifier.isConfigured()).thenReturn(true);
        GooglePlayRtdnController controller = new GooglePlayRtdnController(
                mock(JdbcTemplate.class), new ObjectMapper(), verifier,
                "com.example.app", "", "push@example.iam.gserviceaccount.com");

        var response = controller.receive("Bearer invalid", java.util.Map.of());

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        verifyNoInteractions(verifier);
    }

    @Test
    void rejectsMissingOrMalformedPubSubIdentityToken() {
        GooglePlayPurchaseVerifier verifier = mock(GooglePlayPurchaseVerifier.class);
        when(verifier.isConfigured()).thenReturn(true);
        GooglePlayRtdnController controller = new GooglePlayRtdnController(
                mock(JdbcTemplate.class), new ObjectMapper(), verifier,
                "com.example.app", "https://venture-one.onrender.com/api/webhooks/google-play/rtdn",
                "push@example.iam.gserviceaccount.com");

        var response = controller.receive(null, java.util.Map.of());

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verify(verifier).isConfigured();
    }
}
