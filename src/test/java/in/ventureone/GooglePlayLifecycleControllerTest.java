package in.ventureone;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class GooglePlayLifecycleControllerTest {
    @Test
    void rejectsMissingIntegrationKeyBeforeCallingGoogle() throws Exception {
        GooglePlayPurchaseVerifier verifier = mock(GooglePlayPurchaseVerifier.class);
        GooglePlayLifecycleController controller = new GooglePlayLifecycleController(
                verifier, mock(JdbcTemplate.class), "a".repeat(40));

        var response = controller.acknowledge(null, Map.of(
                "package_name", "com.example.app",
                "product_id", "premium",
                "purchase_type", "product",
                "purchase_token", "token",
                "entitlement_granted", true));

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(verifier);
    }

    @Test
    void refusesAcknowledgementUntilEntitlementWasGranted() throws Exception {
        GooglePlayPurchaseVerifier verifier = mock(GooglePlayPurchaseVerifier.class);
        GooglePlayLifecycleController controller = new GooglePlayLifecycleController(
                verifier, mock(JdbcTemplate.class), "a".repeat(40));

        var response = controller.acknowledge("a".repeat(40), Map.of(
                "package_name", "com.example.app",
                "product_id", "premium",
                "purchase_type", "product",
                "purchase_token", "token",
                "entitlement_granted", false));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(verifier);
    }

    @Test
    void rejectsInvalidProductTypeForVoidedPurchaseQuery() throws Exception {
        GooglePlayPurchaseVerifier verifier = mock(GooglePlayPurchaseVerifier.class);
        GooglePlayLifecycleController controller = new GooglePlayLifecycleController(
                verifier, mock(JdbcTemplate.class), "a".repeat(40));

        var response = controller.reconcileVoidedPurchases("a".repeat(40),
                "com.example.app", 1000L, 2000L, 9, null, 100);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(verifier);
    }
}
