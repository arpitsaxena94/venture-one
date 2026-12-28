package in.ventureone;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IntegrationStatusControllerTest {
    @Test
    void reportsMissingKeysWithoutExposingSecrets() {
        var controller = new IntegrationStatusController("", "", "", "");
        var status = controller.status();
        assertFalse((Boolean) status.get("visitor_ingestion_configured"));
        assertFalse((Boolean) status.get("revenue_ingestion_configured"));
        assertFalse((Boolean) status.get("razorpay_webhook_secret_configured"));
        assertFalse((Boolean) status.get("razorpay_webhook_ready"));
        assertFalse((Boolean) status.get("stripe_webhook_secret_configured"));
        assertFalse((Boolean) status.get("stripe_webhook_ready"));
        assertFalse((Boolean) status.get("provider_native_auth_configured"));
        assertFalse(status.containsKey("visitor_key"));
        assertFalse(status.containsKey("revenue_key"));
    }

    @Test
    void reportsConfiguredWebhookSecretsWithoutExposingThem() {
        var controller = new IntegrationStatusController("v".repeat(32), "r".repeat(40), "razorpay-secret", "stripe-secret");
        var status = controller.status();
        assertTrue((Boolean) status.get("visitor_ingestion_configured"));
        assertTrue((Boolean) status.get("revenue_ingestion_configured"));
        assertTrue((Boolean) status.get("razorpay_webhook_secret_configured"));
        assertTrue((Boolean) status.get("razorpay_webhook_ready"));
        assertTrue((Boolean) status.get("stripe_webhook_secret_configured"));
        assertTrue((Boolean) status.get("stripe_webhook_ready"));
        assertFalse((Boolean) status.get("provider_native_auth_configured"));
    }

    @Test
    void razorpayRequiresSharedRevenueKeyButStripeReceiverUsesItsSigningSecret() {
        var controller = new IntegrationStatusController("", "", "razorpay-secret", "stripe-secret");
        var status = controller.status();
        assertFalse((Boolean) status.get("razorpay_webhook_ready"));
        assertTrue((Boolean) status.get("stripe_webhook_ready"));
    }

    @Test
    void rejectsShortSharedKeysAsNotConfigured() {
        var controller = new IntegrationStatusController("short", "also-short", "", "");
        var status = controller.status();
        assertFalse((Boolean) status.get("visitor_ingestion_configured"));
        assertFalse((Boolean) status.get("revenue_ingestion_configured"));
        assertEquals(false, status.get("razorpay_webhook_ready"));
        assertEquals(false, status.get("stripe_webhook_ready"));
    }
}
