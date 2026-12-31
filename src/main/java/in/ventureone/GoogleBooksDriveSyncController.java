package in.ventureone;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.*;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Map;

/**
 * Authenticated-by-shared-secret ingestion endpoint for a user-owned Google
 * Apps Script trigger. Google does not publish a Books sales-report API;
 * this securely transports official Partner Center exports from Drive.
 */
@RestController
@RequestMapping("/api/books/reports")
public class GoogleBooksDriveSyncController {
    private final BooksAndRevenueController reports;
    private final byte[] expectedKey;

    public GoogleBooksDriveSyncController(BooksAndRevenueController reports,
            @Value("${BOOKS_DRIVE_SYNC_KEY:}") String key) {
        this.reports = reports;
        this.expectedKey = key == null ? new byte[0] : key.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    @PostMapping("/drive-sync")
    public Map<String,Object> receiveDriveReport(
            @RequestHeader(value="X-Books-Sync-Key", required=false) String suppliedKey,
            @RequestBody DriveReport payload) {
        byte[] supplied = suppliedKey == null ? new byte[0] : suppliedKey.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (expectedKey.length < 32 || !MessageDigest.isEqual(expectedKey, supplied))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Drive sync is not configured or the sync key is invalid.");
        if (payload == null || payload.fileName() == null || payload.base64Content() == null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "fileName and base64Content are required.");
        String name = payload.fileName().replaceAll("[\\r\\n\\\\/]", "_");
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        if (!(lower.endsWith(".csv") || lower.endsWith(".tsv") || lower.endsWith(".txt")))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only CSV, TSV and TXT report files are accepted.");
        try {
            byte[] bytes = Base64.getDecoder().decode(payload.base64Content());
            if (bytes.length == 0 || bytes.length > 10L * 1024 * 1024)
                throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Report must be between 1 byte and 10 MB.");
            MultipartFile file = new ByteArrayMultipartFile(name, bytes);
            String type = payload.reportType() == null ? "transactions" : payload.reportType();
            LocalDate start = payload.reportStart() == null || payload.reportStart().isBlank() ? null : LocalDate.parse(payload.reportStart());
            LocalDate end = payload.reportEndExclusive() == null || payload.reportEndExclusive().isBlank() ? null : LocalDate.parse(payload.reportEndExclusive());
            Object result = reports.importBooks(file, type, start == null ? null : start.toString(), end == null ? null : end.toString()).getBody();
            if (result instanceof Map<?,?> map) {
                @SuppressWarnings("unchecked") Map<String,Object> response = (Map<String,Object>) map;
                return response;
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Books report import did not return a valid result.");
        } catch (ResponseStatusException ex) { throw ex; }
        catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid report payload or date: " + ex.getMessage());
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not decode Drive report.");
        }
    }

    public record DriveReport(String fileName, String reportType, String reportStart,
                              String reportEndExclusive, String base64Content) {}

    private static final class ByteArrayMultipartFile implements MultipartFile {
        private final String name; private final byte[] bytes;
        ByteArrayMultipartFile(String name, byte[] bytes) { this.name=name; this.bytes=bytes; }
        public String getName(){ return "file"; }
        public String getOriginalFilename(){ return name; }
        public String getContentType(){ return "text/tab-separated-values"; }
        public boolean isEmpty(){ return bytes.length==0; }
        public long getSize(){ return bytes.length; }
        public byte[] getBytes(){ return bytes.clone(); }
        public InputStream getInputStream(){ return new ByteArrayInputStream(bytes); }
        public void transferTo(File dest) throws IOException { try(OutputStream out=new FileOutputStream(dest)){out.write(bytes);} }
    }
}
