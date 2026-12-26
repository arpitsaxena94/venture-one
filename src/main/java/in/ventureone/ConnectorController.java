package in.ventureone;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@RestController
@RequestMapping("/api")
public class ConnectorController {
    private final RestClient client = RestClient.create();

    @PostMapping("/connectors/{target}/probe")
    public ResponseEntity<?> probe(@PathVariable String target, @RequestBody Map<String, String> input) {
        try {
            String url = validatedUrl(target, input.get("baseUrl"), input.get("endpoint"));
            String body = client.get().uri(url).retrieve().body(String.class);
            return ResponseEntity.ok(Map.of(
                "reachable", true, "url", url, "message", "Endpoint responded",
                "preview", body == null ? "" : body.substring(0, Math.min(300, body.length()))
            ));
        } catch (Exception ex) {
            return ResponseEntity.ok(Map.of("reachable", false, "message", safeMessage(ex)));
        }
    }

    @PostMapping("/integrations/shubhlabh/sync")
    public ResponseEntity<?> syncShop(@RequestBody Map<String, String> input) {
        try {
            String url = validatedUrl("shubhlabh", input.get("baseUrl"), "/api/state");
            JsonNode root = client.get().uri(url).retrieve().body(JsonNode.class);
            if (root == null || !root.isObject()) {
                return ResponseEntity.ok(Map.of("connected", false, "message", "SHUBH LABH /api/state did not return a JSON object"));
            }

            JsonNode sales = array(root, "sales");
            JsonNode expenses = array(root, "expenses");
            JsonNode products = array(root, "products");
            JsonNode customers = array(root, "customers");
            JsonNode suppliers = array(root, "suppliers");
            JsonNode deliveries = array(root, "deliveries");

            double totalSales = sum(sales, "total");
            double totalExpenses = sum(expenses, "amount");
            double outstanding = sum(customers, "balance");
            int lowStock = 0;
            for (JsonNode product : products) {
                double qty = number(product, "qty");
                double minimum = number(product, "min");
                if (qty <= minimum) lowStock++;
            }
            int pendingDeliveries = 0;
            for (JsonNode delivery : deliveries) {
                String status = text(delivery, "status");
                if (!"Delivered".equalsIgnoreCase(status)) pendingDeliveries++;
            }

            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("totalSales", totalSales);
            summary.put("totalExpenses", totalExpenses);
            summary.put("productCount", products.size());
            summary.put("customerCount", customers.size());
            summary.put("supplierCount", suppliers.size());
            summary.put("invoiceCount", sales.size());
            summary.put("customerOutstanding", outstanding);
            summary.put("lowStockCount", lowStock);
            summary.put("pendingDeliveries", pendingDeliveries);
            summary.put("purchaseCount", array(root, "purchases").size());
            summary.put("currency", "INR");

            return ResponseEntity.ok(Map.of(
                "connected", true,
                "source", "SHUBH LABH",
                "sourceEndpoint", url,
                "summary", summary
            ));
        } catch (Exception ex) {
            return ResponseEntity.ok(Map.of("connected", false, "message", safeMessage(ex)));
        }
    }

    private String validatedUrl(String target, String base, String endpoint) {
        if (!"shubhlabh".equalsIgnoreCase(target) && !"comicverse".equalsIgnoreCase(target)) {
            throw new IllegalArgumentException("Unknown connector");
        }
        if (base == null || base.isBlank()) throw new IllegalArgumentException("Base URL is not configured");
        URI uri = URI.create(base.trim());
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (host == null || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException("Use a valid HTTP(S) base URL");
        }
        if ("shubhlabh".equalsIgnoreCase(target) && !isPrivateOrLocal(host)) {
            throw new IllegalArgumentException("SHUBH LABH connector is restricted to local/private network hosts");
        }
        if ("comicverse".equalsIgnoreCase(target) && !"https".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("ComicVerse cloud connector requires HTTPS");
        }
        if (endpoint == null || !endpoint.startsWith("/") || endpoint.contains("..") || endpoint.contains("://")) {
            throw new IllegalArgumentException("Endpoint must be a relative API path");
        }
        return base.trim().replaceAll("/+$", "") + endpoint;
    }

    private boolean isPrivateOrLocal(String host) {
        String h = host.toLowerCase();
        if (h.equals("localhost") || h.equals("127.0.0.1") || h.equals("::1")) return true;
        if (h.startsWith("192.168.") || h.startsWith("10.") || h.endsWith(".local")) return true;
        if (h.startsWith("172.")) {
            String[] p = h.split("\\.");
            if (p.length > 1) {
                try { int second = Integer.parseInt(p[1]); return second >= 16 && second <= 31; }
                catch (NumberFormatException ignored) { return false; }
            }
        }
        return false;
    }

    private JsonNode array(JsonNode root, String key) {
        JsonNode n = root.get(key);
        return n != null && n.isArray() ? n : JsonNodeFactory.instance.arrayNode();
    }
    private double sum(JsonNode rows, String field) {
        double total = 0;
        for (JsonNode row : rows) total += number(row, field);
        return total;
    }
    private double number(JsonNode row, String field) {
        JsonNode n = row.get(field);
        return n != null && n.isNumber() ? n.asDouble() : 0;
    }
    private String text(JsonNode row, String field) {
        JsonNode n = row.get(field);
        return n == null ? "" : n.asText("");
    }
    private String safeMessage(Exception ex) {
        if (ex instanceof RestClientResponseException remote) return "Remote API returned HTTP " + remote.getStatusCode().value();
        return ex.getMessage() == null ? "Connection failed" : ex.getMessage();
    }
}
