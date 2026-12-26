package in.ventureone;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

@RestController
@RequestMapping("/api/assistant")
@CrossOrigin(origins = "*")
public class AssistantController {
    private final ObjectMapper mapper;
    public AssistantController(ObjectMapper mapper) { this.mapper = mapper; }

    @PostMapping("/ask")
    public ResponseEntity<?> ask(@RequestBody JsonNode request) {
        String question = request.path("question").asText("").trim();
        if (question.isBlank()) return ResponseEntity.badRequest().body(Map.of("error", "Please enter a question"));
        if (question.length() > 500) return ResponseEntity.badRequest().body(Map.of("error", "Question is too long"));
        JsonNode data = request.path("data");
        if (!data.isObject()) return ResponseEntity.badRequest().body(Map.of("error", "Workspace data is required"));

        List<JsonNode> startups = list(data, "startups"), tx = list(data, "transactions"), tasks = list(data, "tasks"),
            leads = list(data, "leads"), items = list(data, "items"), social = list(data, "socialAccounts");
        Set<String> selected = new HashSet<>();
        String filter = request.path("filter").asText("all");
        for (JsonNode s : startups) if ("all".equals(filter) || filter.equals(s.path("id").asText())) selected.add(s.path("id").asText());

        double revenue = 0, expenses = 0, monthlyRevenue = 0, monthlyExpenses = 0;
        YearMonth month = YearMonth.now();
        Map<String, double[]> byStartup = new LinkedHashMap<>();
        Map<String, String> names = new HashMap<>();
        for (JsonNode s : startups) {
            String id = s.path("id").asText(); names.put(id, s.path("name").asText("Unnamed venture"));
            if (selected.contains(id)) byStartup.put(id, new double[2]);
        }
        for (JsonNode t : tx) {
            String id = t.path("startupId").asText(); if (!selected.contains(id)) continue;
            double amount = number(t, "amount"); boolean income = "income".equalsIgnoreCase(t.path("type").asText());
            if (income) revenue += amount; else expenses += amount;
            double[] v = byStartup.computeIfAbsent(id, k -> new double[2]); v[income ? 0 : 1] += amount;
            try { if (YearMonth.from(LocalDate.parse(t.path("date").asText())).equals(month)) { if (income) monthlyRevenue += amount; else monthlyExpenses += amount; } } catch (Exception ignored) {}
        }
        int openTasks = 0, lowStock = 0, activeLeads = 0, wonLeads = 0, socialCount = 0;
        for (JsonNode t : tasks) if (selected.contains(t.path("startupId").asText()) && !t.path("done").asBoolean()) openTasks++;
        for (JsonNode i : items) if (selected.contains(i.path("startupId").asText()) && number(i,"qty") <= number(i,"reorder")) lowStock++;
        for (JsonNode l : leads) if (selected.contains(l.path("startupId").asText())) { String stage=l.path("stage").asText(); if("Won".equalsIgnoreCase(stage))wonLeads++; else if(!"Lost".equalsIgnoreCase(stage))activeLeads++; }
        for (JsonNode a : social) if (selected.contains(a.path("startupId").asText())) socialCount++;

        List<String> insights = new ArrayList<>();
        if (revenue - expenses < 0) insights.add("Portfolio is showing a negative recorded net result. Review recurring costs and revenue sources.");
        if (lowStock > 0) insights.add(lowStock + " inventory item(s) are at or below their reorder level.");
        if (openTasks > 0) insights.add(openTasks + " task(s) are still open. Review owners and due dates.");
        if (activeLeads > 0) insights.add(activeLeads + " lead(s) remain in the pipeline; follow up on qualified and proposal-stage leads.");
        if (insights.isEmpty()) insights.add("No immediate operational warning was detected in the records currently entered.");

        String q = question.toLowerCase(Locale.ROOT);
        StringBuilder answer = new StringBuilder();
        if (contains(q,"help","what can","kya pooch","commands")) {
            answer.append("You can ask me about portfolio revenue, expenses, profit, monthly performance, best-performing venture, open tasks, inventory risks, leads and social media records. Example: ‘Which venture has the highest revenue?’");
        } else if (contains(q,"month","monthly","is mahine","iss mahine")) {
            answer.append("Current month (" + month + ") recorded performance:\nRevenue: ₹"+fmt(monthlyRevenue)+"\nExpenses: ₹"+fmt(monthlyExpenses)+"\nNet: ₹"+fmt(monthlyRevenue-monthlyExpenses)+"\n\nThis uses transaction dates saved in Venture One; it does not include un-synced external accounting data.");
        } else if (contains(q,"best","highest","top","perform")) {
            String best = null; double bestRevenue = -1;
            for (var e : byStartup.entrySet()) if (e.getValue()[0] > bestRevenue) { bestRevenue=e.getValue()[0]; best=e.getKey(); }
            if (best == null || byStartup.isEmpty()) answer.append("No venture records are available in the selected workspace. Add a startup first.");
            else answer.append("By recorded income, the leading venture is ").append(names.getOrDefault(best,"Unnamed venture")).append(" with ₹").append(fmt(bestRevenue)).append(" revenue. This is a revenue comparison only; profitability also depends on its expenses.");
        } else if (contains(q,"risk","priority","priorit","problem","issue","recommend","suggest","kya kar")) {
            answer.append("Recommended priorities based on your current records:\n"); for(String i:insights) answer.append("• ").append(i).append("\n");
            if (revenue-expenses >= 0) answer.append("• Track monthly margins and ensure every venture's income and expenses are entered consistently.");
        } else if (contains(q,"task","pending","open")) {
            answer.append("There are ").append(openTasks).append(" open task(s) across the selected venture(s). Prioritize overdue and high-priority tasks, then assign a clear owner and due date.");
        } else if (contains(q,"stock","inventory","product","reorder")) {
            answer.append("I found ").append(lowStock).append(" item(s) at or below their reorder level in Venture One inventory. Review their quantities and reorder thresholds before purchasing.");
        } else if (contains(q,"lead","customer","sales pipeline","crm")) {
            answer.append("CRM snapshot: ").append(activeLeads).append(" active pipeline lead(s), ").append(wonLeads).append(" won deal(s). Follow up with qualified leads and record stage changes to keep the pipeline accurate.");
        } else if (contains(q,"social","instagram","youtube","facebook","linkedin","followers")) {
            answer.append("There are ").append(socialCount).append(" social account record(s) in the selected workspace. Current followers, reach and engagement figures are based on the manual records entered; platform APIs are not connected in this version.");
        } else if (contains(q,"expense","cost","profit","revenue","income","finance","report","summary","business")) {
            answer.append("Portfolio summary (selected workspace):\nVentures: ").append(byStartup.size()).append("\nRecorded revenue: ₹").append(fmt(revenue)).append("\nRecorded expenses: ₹").append(fmt(expenses)).append("\nNet result: ₹").append(fmt(revenue-expenses)).append("\nOpen tasks: ").append(openTasks).append("\nLow-stock items: ").append(lowStock).append("\nActive leads: ").append(activeLeads).append("\n\nThese totals reflect transactions entered in Venture One. Connected systems are included only after their data is explicitly synced into the workspace.");
        } else {
            answer.append("I can answer that using your saved business records, but I need a more specific question. Try asking about revenue, expenses, profit, monthly performance, best venture, tasks, inventory, leads or social media.");
        }
        return ResponseEntity.ok(Map.of("answer", answer.toString(), "insights", insights, "metrics", Map.of("revenue",revenue,"expenses",expenses,"profit",revenue-expenses,"openTasks",openTasks,"lowStock",lowStock,"activeLeads",activeLeads)));
    }
    private boolean contains(String q, String... words) { for(String w:words) if(q.contains(w)) return true; return false; }
    private List<JsonNode> list(JsonNode n,String key){List<JsonNode> out=new ArrayList<>();JsonNode a=n.path(key);if(a.isArray())a.forEach(out::add);return out;}
    private double number(JsonNode n,String key){JsonNode v=n.path(key);return v.isNumber()?v.asDouble():0;}
    private String fmt(double n){return String.format(Locale.US,"%,.2f",n);}
}
