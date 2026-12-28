package in.ventureone;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/integrations")
public class MobileAdsReportingController {
    private final MobileAdsReportingService reports;
    private final String ingestKey;

    public MobileAdsReportingController(MobileAdsReportingService reports,
            @Value("${VENTURE_INGEST_API_KEY:}") String ingestKey) {
        this.reports = reports;
        this.ingestKey = ingestKey == null ? "" : ingestKey;
    }

    @GetMapping("/unity-ads/report")
    public ResponseEntity<?> unityReport(
            @RequestHeader(value = "X-Venture-Ingest-Key", required = false) String supplied,
            @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) throws Exception {
        if (!authorized(supplied)) return unauthorized();
        if (!reports.unityConfigured()) return unavailable("Unity Ads organization ID and Stats API key are not configured");
        return ResponseEntity.ok(reports.unityReport(startDate, endDate));
    }

    @GetMapping("/applovin-max/report")
    public ResponseEntity<?> applovinReport(
            @RequestHeader(value = "X-Venture-Ingest-Key", required = false) String supplied,
            @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) throws Exception {
        if (!authorized(supplied)) return unauthorized();
        if (!reports.applovinConfigured()) return unavailable("AppLovin MAX Report Key is not configured");
        return ResponseEntity.ok(reports.applovinReport(startDate, endDate));
    }

    private boolean authorized(String supplied) {
        return ingestKey.length() >= 32 && supplied != null
                && MessageDigest.isEqual(ingestKey.getBytes(StandardCharsets.UTF_8),
                    supplied.getBytes(StandardCharsets.UTF_8));
    }
    private ResponseEntity<?> unauthorized() {
        return ResponseEntity.status(401).body(Map.of("error", "Invalid integration credentials"));
    }
    private ResponseEntity<?> unavailable(String message) {
        return ResponseEntity.status(503).body(Map.of("error", message));
    }
}
