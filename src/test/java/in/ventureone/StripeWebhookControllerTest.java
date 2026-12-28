package in.ventureone;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class StripeWebhookControllerTest {
    private static final String SECRET = "whsec_test_signing_secret";

    @Test
    void rejectsWhenSecretMissingAndDoesNotWrite() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        var controller = new StripeWebhookController(jdbc, new ObjectMapper(), "");
        var response = controller.receive("t=1,v1=bad", "{}");
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsInvalidAndStaleSignatures() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        var controller = new StripeWebhookController(jdbc, new ObjectMapper(), SECRET);
        assertEquals(HttpStatus.UNAUTHORIZED, controller.receive("t=1,v1=bad", "{}").getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void acceptsSignedPaymentIntentAndPersistsOnce() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        var controller = new StripeWebhookController(jdbc, new ObjectMapper(), SECRET);
        String body = """
            {
              "id":"evt_test_123",
              "type":"payment_intent.succeeded",
              "data":{"object":{
                "id":"pi_test_123","amount":49900,"amount_received":49900,"currency":"inr",
                "metadata":{"source_app":"star-hunter","product_id":"premium_monthly","revenue_stream":"premium"}
              }}
            }
            """;
        long now = Instant.now().getEpochSecond();
        var response = controller.receive(sign(body, now), body);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(jdbc).update(anyString(), any(Object[].class));
    }

    private String sign(String body, long timestamp) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal((timestamp + "." + body).getBytes(StandardCharsets.UTF_8));
        StringBuilder value = new StringBuilder();
        for (byte b : digest) value.append(String.format("%02x", b));
        return "t=" + timestamp + ",v1=" + value;
    }
}
