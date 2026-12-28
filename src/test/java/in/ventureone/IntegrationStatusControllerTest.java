package in.ventureone;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IntegrationStatusControllerTest {
    @Test void reportsMissingCredentialsWithoutExposingSecrets() {
        var status = new IntegrationStatusController("", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "").status();
        assertFalse((Boolean) status.get("google_play_service_account_configured"));
        assertFalse((Boolean) status.get("google_play_purchase_verification_ready"));
        assertFalse((Boolean) status.get("admob_reporting_ready"));
        assertFalse((Boolean) status.get("google_ad_manager_reporting_ready"));
        assertFalse((Boolean) status.get("unity_ads_reporting_ready"));
        assertFalse((Boolean) status.get("applovin_max_reporting_ready"));
        assertFalse(status.containsKey("google_play_service_account"));
        assertFalse(status.containsKey("applovin_max_report_key"));
    }

    @Test void reportsGooglePlayReadyWhenPackageAndServiceAccountAndIngestKeyExist() {
        var status = new IntegrationStatusController("v".repeat(32), "r".repeat(40),
                "", "", "com.example.app", "base64-service-account", "", "", "", "", "", "", "", "", "", "", "", "").status();
        assertTrue((Boolean) status.get("google_play_service_account_configured"));
        assertTrue((Boolean) status.get("google_play_purchase_verification_ready"));
    }

    @Test void requiresRevenueIngestKeyForCompleteReadiness() {
        var status = new IntegrationStatusController("", "", "", "", "com.example.app",
                "base64-service-account", "", "", "", "", "", "", "", "", "", "", "", "").status();
        assertTrue((Boolean) status.get("google_play_service_account_configured"));
        assertFalse((Boolean) status.get("google_play_purchase_verification_ready"));
    }

    @Test void reportsGoogleAdsReadinessOnlyWhenAllCredentialsArePresent() {
        var status = new IntegrationStatusController("v".repeat(32), "r".repeat(40),
                "", "", "", "", "", "", "pub-123", "client", "secret", "refresh",
                "123456", "987654", "base64-service-account", "", "", "").status();
        assertTrue((Boolean) status.get("admob_reporting_ready"));
        assertTrue((Boolean) status.get("google_ad_manager_reporting_ready"));
    }

    @Test void reportsUnityAndAppLovinReadinessWithoutExposingKeys() {
        var status = new IntegrationStatusController("v".repeat(32), "r".repeat(40),
                "", "", "", "", "", "", "", "", "", "", "", "", "",
                "unity-org", "unity-secret", "applovin-secret").status();
        assertTrue((Boolean) status.get("unity_ads_reporting_ready"));
        assertTrue((Boolean) status.get("applovin_max_reporting_ready"));
        assertFalse(status.containsKey("unity_ads_api_key"));
        assertFalse(status.containsKey("applovin_max_report_key"));
    }
}
