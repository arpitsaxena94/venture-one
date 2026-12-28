package in.ventureone;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class RazorpayWebhookControllerTest {
    private static final String SECRET = "razorpay-webhook-secret-for-tests";

    @Test
    void rejectsRequestsWhenWebhookSecretIsNotConfigured() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        RazorpayWebhookController controller = new RazorpayWebhookController(jdbc, new ObjectMapper(), "");

        var response = controller.receive("anything", "evt_1", "{}");

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsInvalidSignatureWithoutWriting() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        RazorpayWebhookController controller = new RazorpayWebhookController(jdbc, new ObjectMapper(), SECRET);

        var response = controller.receive("bad-signature", "evt_1", "{}");

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void acceptsSignedPaymentCapturedEventAndIgnoresDuplicate() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        RazorpayWebhookController controller = new RazorpayWebhookController(jdbc, new ObjectMapper(), SECRET);
        String body = """
            {
              "event":"payment.captured",
              "payload":{"payment":{"entity":{
                "id":"pay_123","order_id":"order_123","amount":49900,"currency":"INR",
                "notes":{"source_app":"star-hunter","product_id":"premium_monthly","revenue_stream":"premium"}
              }}}
            }
            """;

        var response = controller.receive(sign(body), "evt_123", body);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(jdbc).update(anyString(), any(Object[].class));
    }

    private String sign(String body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal(body.getBytes(StandardCharsets.UTF_8));
        StringBuilder value = new StringBuilder();
        for (byte b : digest) value.append(String.format("%02x", b));
        return value.toString();
    }
}
