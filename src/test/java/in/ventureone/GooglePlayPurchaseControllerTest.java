package in.ventureone;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class GooglePlayPurchaseControllerTest {
    private static final String KEY = "test-ingest-key-that-is-at-least-32-characters";

    @Test
    void rejectsInvalidIngestionKeyBeforeCallingGoogle() throws Exception {
        GooglePlayPurchaseVerifier verifier = mock(GooglePlayPurchaseVerifier.class);
        GooglePlayPurchaseController controller = new GooglePlayPurchaseController(verifier, mock(JdbcTemplate.class), new ObjectMapper(), KEY);
        var response = controller.verify("wrong", Map.of());
        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(verifier);
    }

    @Test
    void recordsOnlyGoogleVerifiedPurchasedProductsAndDoesNotStoreRawToken() throws Exception {
        GooglePlayPurchaseVerifier verifier = mock(GooglePlayPurchaseVerifier.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(verifier.verifyProduct("com.example.app", "premium_once", "sensitive-purchase-token"))
                .thenReturn(new ObjectMapper().readTree("""
                    {"purchaseState":0,"productId":"premium_once","orderId":"GPA.123","purchaseTimeMillis":"1760000000000"}
                    """));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        GooglePlayPurchaseController controller = new GooglePlayPurchaseController(verifier, jdbc, new ObjectMapper(), KEY);

        var response = controller.verify(KEY, Map.of(
                "source_app", "Example App", "package_name", "com.example.app",
                "product_id", "premium_once", "purchase_type", "product",
                "purchase_token", "sensitive-purchase-token"));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(jdbc).update(contains("'XXX'"), any(Object[].class));
        verify(verifier).verifyProduct("com.example.app", "premium_once", "sensitive-purchase-token");
    }

    @Test
    void doesNotRecordPendingPurchases() throws Exception {
        GooglePlayPurchaseVerifier verifier = mock(GooglePlayPurchaseVerifier.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(verifier.verifyProduct("com.example.app", "premium_once", "pending-token"))
                .thenReturn(new ObjectMapper().readTree("""
                    {"purchaseState":2,"productId":"premium_once"}
                    """));
        GooglePlayPurchaseController controller = new GooglePlayPurchaseController(verifier, jdbc, new ObjectMapper(), KEY);

        var response = controller.verify(KEY, Map.of(
                "source_app", "Example App", "package_name", "com.example.app",
                "product_id", "premium_once", "purchase_type", "product", "purchase_token", "pending-token"));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void requiresRequestedSubscriptionProductToExistInVerifiedLineItems() throws Exception {
        GooglePlayPurchaseVerifier verifier = mock(GooglePlayPurchaseVerifier.class);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(verifier.verifySubscription("com.example.app", "subscription-token"))
                .thenReturn(new ObjectMapper().readTree("""
                    {"subscriptionState":"SUBSCRIPTION_STATE_ACTIVE","lineItems":[
                      {"productId":"different_plan","expiryTime":"2099-01-01T00:00:00Z"}]}
                    """));
        GooglePlayPurchaseController controller = new GooglePlayPurchaseController(verifier, jdbc, new ObjectMapper(), KEY);

        var response = controller.verify(KEY, Map.of(
                "source_app", "Example App", "package_name", "com.example.app",
                "product_id", "premium_monthly", "purchase_type", "subscription",
                "purchase_token", "subscription-token"));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(jdbc);
    }
}
