package in.ventureone;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/analytics/business")
@CrossOrigin(origins="*")
public class BusinessAnalyticsController {
  private final JdbcTemplate jdbc;
  public BusinessAnalyticsController(JdbcTemplate jdbc){this.jdbc=jdbc;}

  @GetMapping("/overview")
  public Map<String,Object> overview(
      @RequestParam(required=false) Long startupId,
      @RequestParam(defaultValue="") String startDate,
      @RequestParam(defaultValue="") String endDate){
    String scope=startupId==null?"":String.valueOf(startupId);
    String from=startDate==null?"":startDate.trim();
    String to=endDate==null?"":endDate.trim();
    if(!from.isEmpty()) java.time.LocalDate.parse(from);
    if(!to.isEmpty()) java.time.LocalDate.parse(to);
    if(!from.isEmpty()&&!to.isEmpty()&&from.compareTo(to)>0) throw new IllegalArgumentException("startDate must be on or before endDate");
    List<Map<String,Object>> financial=jdbc.queryForList("""
      SELECT currency,
        COALESCE(SUM(amount) FILTER (WHERE lower(entry_type) IN ('income','revenue')),0) AS income,
        COALESCE(SUM(amount) FILTER (WHERE lower(entry_type) IN ('expense','cost')),0) AS expenses,
        COUNT(*) AS entry_count
      FROM venture_finance_entries
      WHERE (?='' OR startup_id=NULLIF(?, '')::bigint)
        AND (?='' OR entry_date>=NULLIF(?, '')::date) AND (?='' OR entry_date<=NULLIF(?, '')::date)
      GROUP BY currency ORDER BY currency
      """,scope,scope,from,from,to,to);
    List<Map<String,Object>> startups=jdbc.queryForList("""
      SELECT s.id,s.name,s.industry,s.stage,
        COALESCE(t.total_tasks,0) AS total_tasks,COALESCE(t.completed_tasks,0) AS completed_tasks,
        COALESCE(l.lead_count,0) AS lead_count,COALESCE(l.pipeline_value,0) AS pipeline_value,
        COALESCE(m.member_count,0) AS member_count,
        COALESCE(i.item_count,0) AS item_count,COALESCE(i.low_stock_count,0) AS low_stock_count,
        COALESCE(c.campaign_count,0) AS campaign_count,
        COALESCE(d.document_count,0) AS document_count,
        COALESCE(sa.account_count,0) AS social_accounts,
        COALESCE(sa.followers,0) AS social_followers,
        COALESCE(sa.reach,0) AS social_reach
      FROM venture_startups s
      LEFT JOIN LATERAL (
        SELECT COUNT(*) total_tasks,COUNT(*) FILTER (WHERE lower(status) IN ('done','completed')) completed_tasks
        FROM venture_tasks WHERE startup_id=s.id
      ) t ON true
      LEFT JOIN LATERAL (
        SELECT COUNT(*) lead_count,SUM(potential_value) FILTER (WHERE lower(status) NOT IN ('won','lost')) pipeline_value
        FROM venture_leads WHERE startup_id=s.id
      ) l ON true
      LEFT JOIN LATERAL (SELECT COUNT(*) member_count FROM venture_members WHERE startup_id=s.id) m ON true
      LEFT JOIN LATERAL (
        SELECT COUNT(*) item_count,COUNT(*) FILTER (WHERE quantity<=COALESCE(NULLIF(metadata->>'reorder','')::numeric,0)) low_stock_count
        FROM venture_items WHERE startup_id=s.id
      ) i ON true
      LEFT JOIN LATERAL (
        SELECT COUNT(*) campaign_count FROM venture_campaigns WHERE startup_id=s.id
          AND (?='' OR starts_on>=NULLIF(?, '')::date) AND (?='' OR starts_on<=NULLIF(?, '')::date)
      ) c ON true
      LEFT JOIN LATERAL (SELECT COUNT(*) document_count FROM venture_documents WHERE startup_id=s.id) d ON true
      LEFT JOIN LATERAL (
        SELECT COUNT(*) account_count,
          SUM(COALESCE(NULLIF(metadata->>'followers','')::numeric,0)) followers,
          SUM(COALESCE(NULLIF(metadata->>'reach','')::numeric,0)) reach
        FROM venture_social_accounts WHERE startup_id=s.id
      ) sa ON true
      WHERE (?='' OR s.id=NULLIF(?, '')::bigint)
      ORDER BY s.id
      """,scope,scope,from,from,to,to);
    List<Map<String,Object>> financeByStartupCurrency=jdbc.queryForList("""
      SELECT s.id AS startup_id,s.name AS startup_name,f.currency,
        COALESCE(SUM(f.amount) FILTER (WHERE lower(f.entry_type) IN ('income','revenue')),0) AS income,
        COALESCE(SUM(f.amount) FILTER (WHERE lower(f.entry_type) IN ('expense','cost')),0) AS expenses,
        COUNT(*) AS entry_count
      FROM venture_finance_entries f JOIN venture_startups s ON s.id=f.startup_id
      WHERE (?='' OR s.id=NULLIF(?, '')::bigint)
        AND (?='' OR f.entry_date>=NULLIF(?, '')::date) AND (?='' OR f.entry_date<=NULLIF(?, '')::date)
      GROUP BY s.id,s.name,f.currency ORDER BY s.name,f.currency
      """,scope,scope,from,from,to,to);
    List<Map<String,Object>> startupFinancialComparison=jdbc.queryForList("""
      SELECT s.id AS startup_id,s.name AS startup_name,f.currency,
        COALESCE(SUM(f.amount) FILTER (WHERE lower(f.entry_type) IN ('income','revenue')),0) AS income,
        COALESCE(SUM(f.amount) FILTER (WHERE lower(f.entry_type) IN ('expense','cost')),0) AS expenses,
        COUNT(f.id) AS entry_count
      FROM venture_startups s
      LEFT JOIN venture_finance_entries f ON f.startup_id=s.id
        AND (?='' OR f.entry_date>=NULLIF(?, '')::date)
        AND (?='' OR f.entry_date<=NULLIF(?, '')::date)
      WHERE (?='' OR s.id=NULLIF(?, '')::bigint)
      GROUP BY s.id,s.name,f.currency ORDER BY s.name,f.currency NULLS LAST
      """,from,from,to,to,scope,scope);
    List<Map<String,Object>> campaignsByCurrency=jdbc.queryForList("""
      SELECT currency,COUNT(*) AS campaign_count,COALESCE(SUM(budget),0) AS budget
      FROM venture_campaigns WHERE (?='' OR startup_id=NULLIF(?, '')::bigint)
        AND (?='' OR starts_on>=NULLIF(?, '')::date) AND (?='' OR starts_on<=NULLIF(?, '')::date)
      GROUP BY currency ORDER BY currency
      """,scope,scope,from,from,to,to);
    List<Map<String,Object>> monthlyFinance=jdbc.queryForList("""
      SELECT to_char(date_trunc('month',entry_date),'YYYY-MM') AS month_label,currency,
        COALESCE(SUM(amount) FILTER (WHERE lower(entry_type) IN ('income','revenue')),0) AS income,
        COALESCE(SUM(amount) FILTER (WHERE lower(entry_type) IN ('expense','cost')),0) AS expenses,
        COUNT(*) AS entry_count
      FROM venture_finance_entries
      WHERE (?='' OR startup_id=NULLIF(?, '')::bigint)
        AND (?='' OR entry_date>=NULLIF(?, '')::date) AND (?='' OR entry_date<=NULLIF(?, '')::date)
      GROUP BY date_trunc('month',entry_date),currency ORDER BY month,currency
      """,scope,scope,from,from,to,to);
    List<Map<String,Object>> portfolioByCurrency=jdbc.queryForList("""
      SELECT currency,COUNT(*) AS asset_count,
        COALESCE(SUM(invested_amount),0) AS invested,
        COALESCE(SUM(current_valuation),0) AS valuation
      FROM venture_portfolio WHERE status NOT IN ('exited','closed')
      GROUP BY currency ORDER BY currency
      """);
    List<Map<String,Object>> taskStatus=jdbc.queryForList("""
      SELECT COALESCE(status,'unknown') AS status,COUNT(*) AS count
      FROM venture_tasks WHERE (?='' OR startup_id=NULLIF(?, '')::bigint)
      GROUP BY status ORDER BY status
      """,scope,scope);
    List<Map<String,Object>> leadStatus=jdbc.queryForList("""
      SELECT COALESCE(status,'unknown') AS status,COUNT(*) AS count,
        COALESCE(SUM(potential_value),0) AS potential_value
      FROM venture_leads WHERE (?='' OR startup_id=NULLIF(?, '')::bigint)
      GROUP BY status ORDER BY status
      """,scope,scope);
    List<Map<String,Object>> inventory=jdbc.queryForList("""
      SELECT currency,COUNT(*) AS sku_count,
        COALESCE(SUM(quantity*unit_price),0) AS stock_value,
        COUNT(*) FILTER (WHERE quantity<=COALESCE(NULLIF(metadata->>'reorder','')::numeric,0)) AS low_stock_count
      FROM venture_items WHERE (?='' OR startup_id=NULLIF(?, '')::bigint)
      GROUP BY currency ORDER BY currency
      """,scope,scope);
    return Map.ofEntries(
      Map.entry("scope",startupId==null?"all":startupId),
      Map.entry("startDate",from),
      Map.entry("endDate",to),
      Map.entry("financialByCurrency",financial),
      Map.entry("monthlyFinance",monthlyFinance),
      Map.entry("startupPerformance",startups),
      Map.entry("financeByStartupCurrency",financeByStartupCurrency),
      Map.entry("startupFinancialComparison",startupFinancialComparison),
      Map.entry("portfolioByCurrency",portfolioByCurrency),
      Map.entry("campaignsByCurrency",campaignsByCurrency),
      Map.entry("taskStatus",taskStatus),
      Map.entry("leadStatus",leadStatus),
      Map.entry("inventoryByCurrency",inventory),
      Map.entry("generatedAt",java.time.Instant.now().toString()),
      Map.entry("currency_note","Amounts are grouped by currency and are never added across currencies.")
    );
  }
}
