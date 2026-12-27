package in.ventureone;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class RevenueIngestionControllerTest {
    @Test
    void revenueIngestionRejectsMissingSecretWithoutWriting() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        String secret = "configured-revenue-secret-that-is-long-123";
        RevenueIngestionController controller = new RevenueIngestionController(jdbc, new ObjectMapper(), secret);

        var response = controller.ingest(null, Map.of());

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void revenueIngestionRejectsUnsupportedProvider() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        String secret = "configured-revenue-secret-that-is-long-123";
        RevenueIngestionController controller = new RevenueIngestionController(jdbc, new ObjectMapper(), secret);

        var response = controller.ingest(secret, Map.of(
                "source_app", "sample-app",
                "provider", "UNKNOWN_PROVIDER",
                "provider_event_id", "event-1",
                "status", "captured",
                "currency", "INR",
                "amount_minor", 1000
        ));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void revenueIngestionRejectsUnsupportedCurrency() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        String secret = "configured-revenue-secret-that-is-long-123";
        RevenueIngestionController controller = new RevenueIngestionController(jdbc, new ObjectMapper(), secret);

        var response = controller.ingest(secret, Map.of(
                "source_app", "sample-app",
                "provider", "RAZORPAY",
                "provider_event_id", "event-1",
                "status", "captured",
                "currency", "RUPEES",
                "amount_minor", 1000
        ));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }
}
