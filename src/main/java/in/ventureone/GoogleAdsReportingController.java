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
public class GoogleAdsReportingController {
    private final GoogleAdsReportingService reports;
    private final String ingestKey;

    public GoogleAdsReportingController(GoogleAdsReportingService reports,
            @Value("${VENTURE_INGEST_API_KEY:}") String ingestKey) {
        this.reports = reports;
        this.ingestKey = ingestKey == null ? "" : ingestKey;
    }

    @GetMapping("/admob/report")
    public ResponseEntity<?> admobReport(
            @RequestHeader(value = "X-Venture-Ingest-Key", required = false) String supplied,
            @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) throws Exception {
        if (!authorized(supplied)) return unauthorized();
        if (!reports.admobConfigured()) return ResponseEntity.status(503)
                .body(Map.of("error", "AdMob OAuth credentials and publisher ID are not configured"));
        return ResponseEntity.ok(reports.admobReport(startDate, endDate));
    }

    @PostMapping("/google-ad-manager/report/run")
    public ResponseEntity<?> runAdManagerReport(
            @RequestHeader(value = "X-Venture-Ingest-Key", required = false) String supplied) throws Exception {
        if (!authorized(supplied)) return unauthorized();
        if (!reports.adManagerConfigured()) return ResponseEntity.status(503)
                .body(Map.of("error", "Google Ad Manager service account, network code, and saved report ID are not configured"));
        return ResponseEntity.accepted().body(reports.runAdManagerReport());
    }

    @GetMapping("/google-ad-manager/report/runs/{operationId}")
    public ResponseEntity<?> getAdManagerReportRun(
            @RequestHeader(value = "X-Venture-Ingest-Key", required = false) String supplied,
            @PathVariable String operationId,
            @RequestParam(required = false) String pageToken) throws Exception {
        if (!authorized(supplied)) return unauthorized();
        if (!reports.adManagerConfigured()) return ResponseEntity.status(503)
                .body(Map.of("error", "Google Ad Manager reporting credentials are not configured"));
        return ResponseEntity.ok(reports.getAdManagerReportRun(operationId, pageToken));
    }

    private boolean authorized(String supplied) {
        return ingestKey.length() >= 32 && supplied != null
                && MessageDigest.isEqual(ingestKey.getBytes(StandardCharsets.UTF_8),
                    supplied.getBytes(StandardCharsets.UTF_8));
    }
    private ResponseEntity<?> unauthorized() {
        return ResponseEntity.status(401).body(Map.of("error", "Invalid integration credentials"));
    }
}
