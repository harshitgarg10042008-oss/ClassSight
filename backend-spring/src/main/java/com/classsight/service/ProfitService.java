package com.classsight.service;

import com.classsight.entity.OwnerCost;
import com.classsight.entity.Payment;
import com.classsight.entity.PlatformSetting;
import com.classsight.repository.OwnerCostRepository;
import com.classsight.repository.PaymentRepository;
import com.classsight.repository.PlatformSettingRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Owner-only profit and editable-costs service.
 * Revenue comes from real PAID payments only; zero cost is assumed by default.
 */
@Service
public class ProfitService {

    public static final String KEY_FEE_PCT = "profit.fee_pct";
    public static final String KEY_FEE_GST_PCT = "profit.fee_gst_pct";

    private final PlatformSettingRepository settings;
    private final PaymentRepository payments;
    private final OwnerCostRepository costs;
    private final PlanCatalog planCatalog;
    private final AuditLogService auditLogService;

    @PersistenceContext
    private EntityManager em;

    @Autowired
    public ProfitService(PlatformSettingRepository settings,
                         PaymentRepository payments,
                         OwnerCostRepository costs,
                         PlanCatalog planCatalog,
                         AuditLogService auditLogService) {
        this.settings = settings;
        this.payments = payments;
        this.costs = costs;
        this.planCatalog = planCatalog;
        this.auditLogService = auditLogService;
    }

    /** Convenience constructor for unit tests. */
    public ProfitService(PlatformSettingRepository settings,
                         PaymentRepository payments,
                         OwnerCostRepository costs,
                         PlanCatalog planCatalog) {
        this(settings, payments, costs, planCatalog, null);
    }

    public record Settings(BigDecimal feePct, BigDecimal feeGstPct) {}

    public record CostRequest(String name, BigDecimal amountInr, OwnerCost.Period period,
                              Integer spreadMonths, LocalDate startDate, LocalDate endDate, String note) {}

    public record MonthRow(YearMonth month, BigDecimal income, BigDecimal fees,
                           BigDecimal cost, BigDecimal net, BigDecimal marginPct) {}

    public record BandBreakEven(String planKey, int bandStudents, long bandMonthlyInr, Integer studentsNeeded) {}

    public record Report(Settings settings, YearMonth month, YearMonth from, YearMonth to,
                         BigDecimal income, BigDecimal fees, BigDecimal monthlyCost,
                         BigDecimal net, BigDecimal marginPct, long activeStudents,
                         BigDecimal costPerStudent, BandBreakEven cheapestBand,
                         BandBreakEven mostUsedBand, List<MonthRow> series,
                         Integer breakEvenMonths, int paidPayments, int costItemCount) {}

    @Transactional(readOnly = true)
    public Settings getSettings() {
        return new Settings(
                decimal(KEY_FEE_PCT, new BigDecimal("2.0")),
                decimal(KEY_FEE_GST_PCT, new BigDecimal("18.0")));
    }

    @Transactional
    public Settings updateSettings(Settings in, Long actorId, String actorName, String ip) {
        put(KEY_FEE_PCT, in.feePct(), actorName);
        put(KEY_FEE_GST_PCT, in.feeGstPct(), actorName);
        if (auditLogService != null) {
            auditLogService.record(null, actorId, "OWNER_PROFIT_SETTINGS_UPDATED",
                    "PlatformSetting", null,
                    Map.of("feePct", in.feePct().toPlainString(), "feeGstPct", in.feeGstPct().toPlainString()), ip);
        }
        return getSettings();
    }

    private void put(String key, BigDecimal value, String actor) {
        PlatformSetting row = settings.findBySettingKey(key).orElseGet(PlatformSetting::new);
        row.setSettingKey(key);
        row.setSettingValue(value.stripTrailingZeros().toPlainString());
        row.setUpdatedBy(actor);
        settings.save(row);
    }

    private BigDecimal decimal(String key, BigDecimal fallback) {
        return settings.findBySettingKey(key)
                .map(s -> new BigDecimal(s.getSettingValue()))
                .orElse(fallback);
    }

    // ── Costs CRUD (audited) ────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<OwnerCost> listCosts() {
        return costs.findAllByOrderByStartDateDescIdDesc();
    }

    @Transactional
    public OwnerCost addCost(CostRequest req, Long actorId, String ip) {
        OwnerCost c = new OwnerCost();
        applyCost(c, req);
        c.setExample(false);
        c.setCreatedBy(actorId);
        OwnerCost saved = costs.save(c);
        auditCost("OWNER_COST_ADDED", saved, actorId, ip);
        return saved;
    }

    @Transactional
    public OwnerCost updateCost(long id, CostRequest req, Long actorId, String ip) {
        OwnerCost c = costs.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Cost item not found"));
        applyCost(c, req);
        c.setExample(false);
        OwnerCost saved = costs.save(c);
        auditCost("OWNER_COST_UPDATED", saved, actorId, ip);
        return saved;
    }

    @Transactional
    public void deleteCost(long id, Long actorId, String ip) {
        OwnerCost c = costs.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Cost item not found"));
        auditCost("OWNER_COST_DELETED", c, actorId, ip);
        costs.delete(c);
    }

    @Transactional
    public List<OwnerCost> addExampleCosts(Long actorId, String ip) {
        LocalDate start = LocalDate.now().withDayOfMonth(1);
        List<OwnerCost> items = List.of(
                exampleRow("server", new BigDecimal("2500"), OwnerCost.Period.MONTHLY, 12, start, actorId),
                exampleRow("domain", new BigDecimal("1200"), OwnerCost.Period.YEARLY, 12, start, actorId),
                exampleRow("backup", new BigDecimal("600"), OwnerCost.Period.MONTHLY, 12, start, actorId)
        );
        List<OwnerCost> saved = costs.saveAll(items);
        if (auditLogService != null) {
            auditLogService.record(null, actorId, "OWNER_COST_EXAMPLES_ADDED",
                    "OwnerCost", null, Map.of("count", saved.size()), ip);
        }
        return saved;
    }

    private OwnerCost exampleRow(String name, BigDecimal amount, OwnerCost.Period period,
                                 int spread, LocalDate start, Long actorId) {
        OwnerCost c = new OwnerCost();
        c.setName(name);
        c.setAmountInr(amount);
        c.setPeriod(period);
        c.setSpreadMonths(spread);
        c.setStartDate(start);
        c.setNote("Example, edit me");
        c.setExample(true);
        c.setCreatedBy(actorId);
        return c;
    }

    private void applyCost(OwnerCost c, CostRequest req) {
        if (req.name() == null || req.name().isBlank()) {
            throw new IllegalArgumentException("Cost name is required");
        }
        if (req.amountInr() == null || req.amountInr().signum() < 0) {
            throw new IllegalArgumentException("Amount must be zero or positive");
        }
        if (req.startDate() == null) {
            throw new IllegalArgumentException("Start date is required");
        }
        if (req.endDate() != null && req.endDate().isBefore(req.startDate())) {
            throw new IllegalArgumentException("End date cannot be before start date");
        }
        c.setName(req.name().trim());
        c.setAmountInr(req.amountInr().setScale(2, RoundingMode.HALF_UP));
        c.setPeriod(req.period() == null ? OwnerCost.Period.MONTHLY : req.period());
        c.setSpreadMonths(req.spreadMonths() == null ? 12 : Math.max(1, req.spreadMonths()));
        c.setStartDate(req.startDate());
        c.setEndDate(req.endDate());
        c.setNote(req.note() == null || req.note().isBlank() ? null : req.note().trim());
    }

    private void auditCost(String action, OwnerCost c, Long actorId, String ip) {
        if (auditLogService == null) return;
        auditLogService.record(null, actorId, action, "OwnerCost", c.getId(),
                Map.of("name", c.getName(),
                        "amountInr", c.getAmountInr().toPlainString(),
                        "period", c.getPeriod().name(),
                        "spreadMonths", c.getSpreadMonths()),
                ip);
    }

    // ── Profit & break-even calculation ─────────────────────────────────────

    @Transactional(readOnly = true)
    public Report report(YearMonth focusMonth, YearMonth fromOpt, YearMonth toOpt) {
        Settings cfg = getSettings();
        List<OwnerCost> allCosts = costs.findAllByOrderByStartDateDescIdDesc();
        List<Payment> paid = payments.findAll().stream()
                .filter(p -> p.getDeletedAt() == null && p.getStatus() == Payment.Status.PAID && p.getPaidAt() != null)
                .sorted(Comparator.comparing(Payment::getPaidAt))
                .toList();

        Map<YearMonth, BigDecimal> incomeByMonth = new TreeMap<>();
        YearMonth minDataMonth = null;
        YearMonth maxDataMonth = null;
        for (Payment p : paid) {
            int months = Math.max(1, p.getMonths());
            BigDecimal monthly = p.getAmountInr().divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
            YearMonth start = YearMonth.from(p.getPaidAt());
            YearMonth end = start.plusMonths(months - 1);
            if (minDataMonth == null || start.isBefore(minDataMonth)) minDataMonth = start;
            if (maxDataMonth == null || end.isAfter(maxDataMonth)) maxDataMonth = end;
            for (int i = 0; i < months; i++) {
                incomeByMonth.merge(start.plusMonths(i), monthly, BigDecimal::add);
            }
        }

        YearMonth defaultTo = focusMonth != null ? focusMonth : YearMonth.now();
        YearMonth defaultFrom = minDataMonth != null && minDataMonth.isBefore(defaultTo.minusMonths(5))
                ? minDataMonth : defaultTo.minusMonths(5);
        YearMonth from = fromOpt != null ? fromOpt : defaultFrom;
        YearMonth to = toOpt != null ? toOpt : (maxDataMonth != null && maxDataMonth.isAfter(defaultTo) ? maxDataMonth : defaultTo);
        if (to.isBefore(from)) {
            to = from;
        }

        BigDecimal feeRate = cfg.feePct().add(cfg.feePct().multiply(cfg.feeGstPct()).movePointLeft(2))
                .movePointLeft(2);

        List<MonthRow> series = new ArrayList<>();
        BigDecimal cumulative = BigDecimal.ZERO;
        Integer breakEvenMonths = null;
        for (YearMonth m = from; !m.isAfter(to); m = m.plusMonths(1)) {
            BigDecimal mIncome = incomeByMonth.getOrDefault(m, BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
            BigDecimal mFees = mIncome.multiply(feeRate).setScale(2, RoundingMode.HALF_UP);
            BigDecimal mCost = monthlyCostFor(allCosts, m);
            BigDecimal mNet = mIncome.subtract(mFees).subtract(mCost).setScale(2, RoundingMode.HALF_UP);
            BigDecimal mMargin = mIncome.signum() > 0
                    ? mNet.multiply(BigDecimal.valueOf(100)).divide(mIncome, 2, RoundingMode.HALF_UP)
                    : null;
            cumulative = cumulative.add(mNet);
            series.add(new MonthRow(m, mIncome, mFees, mCost, mNet, mMargin));
            if (breakEvenMonths == null && (mIncome.signum() > 0 || mCost.signum() > 0) && cumulative.signum() >= 0) {
                breakEvenMonths = series.size();
            }
        }

        YearMonth target = focusMonth != null ? focusMonth : to;
        BigDecimal income = incomeByMonth.getOrDefault(target, BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal fees = income.multiply(feeRate).setScale(2, RoundingMode.HALF_UP);
        BigDecimal monthlyCost = monthlyCostFor(allCosts, target);
        BigDecimal net = income.subtract(fees).subtract(monthlyCost).setScale(2, RoundingMode.HALF_UP);
        BigDecimal marginPct = income.signum() > 0
                ? net.multiply(BigDecimal.valueOf(100)).divide(income, 2, RoundingMode.HALF_UP)
                : null;

        long activeStudents = queryActiveStudentCount();
        BigDecimal costPerStudent = activeStudents > 0
                ? monthlyCost.divide(BigDecimal.valueOf(activeStudents), 2, RoundingMode.HALF_UP)
                : null;

        BandBreakEven cheapestBand = computeCheapestBandBreakEven(monthlyCost, feeRate);
        BandBreakEven mostUsedBand = computeMostUsedBandBreakEven(monthlyCost, feeRate);

        return new Report(cfg, target, from, to, income, fees, monthlyCost, net, marginPct,
                activeStudents, costPerStudent, cheapestBand, mostUsedBand,
                series, breakEvenMonths, paid.size(), allCosts.size());
    }

    /** Computes the monthly cost for a specific month across all cost rows. */
    public static BigDecimal monthlyCostFor(List<OwnerCost> costs, YearMonth month) {
        BigDecimal total = BigDecimal.ZERO;
        for (OwnerCost c : costs) {
            total = total.add(costContribution(c, month));
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal costContribution(OwnerCost c, YearMonth month) {
        if (c.getStartDate() == null || c.getAmountInr() == null) return BigDecimal.ZERO;
        YearMonth start = YearMonth.from(c.getStartDate());
        if (month.isBefore(start)) return BigDecimal.ZERO;
        YearMonth end = c.getEndDate() != null ? YearMonth.from(c.getEndDate()) : null;
        if (end != null && month.isAfter(end)) return BigDecimal.ZERO;

        return switch (c.getPeriod()) {
            case MONTHLY -> c.getAmountInr().setScale(2, RoundingMode.HALF_UP);
            case YEARLY -> c.getAmountInr().divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
            case ONE_TIME -> {
                int spread = Math.max(1, c.getSpreadMonths());
                YearMonth lastSpread = start.plusMonths(spread - 1);
                if (month.isAfter(lastSpread)) yield BigDecimal.ZERO;
                yield c.getAmountInr().divide(BigDecimal.valueOf(spread), 2, RoundingMode.HALF_UP);
            }
        };
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> bundles() {
        if (planCatalog == null) return List.of();
        Object billingObj = planCatalog.publicDocument().get("billing");
        if (!(billingObj instanceof Map<?, ?> billing)) return List.of();
        Object b = billing.get("bundles");
        return b instanceof List<?> list ? (List<Map<String, Object>>) list : List.of();
    }

    private BandBreakEven computeCheapestBandBreakEven(BigDecimal monthlyCost, BigDecimal feeRate) {
        List<Map<String, Object>> bundles = bundles();
        if (bundles.isEmpty()) {
            return new BandBreakEven("essential", 100, 0, null);
        }
        Map<String, Object> first = bundles.get(0);
        int bandStudents = ((Number) first.get("bandStudents")).intValue();
        long price = ((Number) first.get("essential")).longValue();
        return new BandBreakEven("essential", bandStudents, price,
                studentsNeeded(monthlyCost, feeRate, bandStudents, price));
    }

    private BandBreakEven computeMostUsedBandBreakEven(BigDecimal monthlyCost, BigDecimal feeRate) {
        List<Map<String, Object>> bundles = bundles();
        if (bundles.isEmpty()) {
            return new BandBreakEven("essential", 100, 0, null);
        }
        String planKey = "essential";
        int bandStudents = ((Number) bundles.get(0).get("bandStudents")).intValue();
        if (em != null) {
            try {
                @SuppressWarnings("unchecked")
                List<Object[]> rows = em.createNativeQuery("""
                        SELECT COALESCE(s.plan_key, t.plan_key) AS pk,
                               (SELECT count(*) FROM students st WHERE st.tenant_id = t.id AND st.active AND st.deleted_at IS NULL) AS cnt
                        FROM tenants t
                        LEFT JOIN subscriptions s ON s.tenant_id = t.id AND s.deleted_at IS NULL
                        WHERE t.deleted_at IS NULL
                        """).getResultList();
                Map<String, Integer> freq = new LinkedHashMap<>();
                for (Object[] r : rows) {
                    String pk = r[0] == null ? "essential" : r[0].toString().toLowerCase();
                    if (!pk.equals("essential") && !pk.equals("pro") && !pk.equals("advanced")) pk = "essential";
                    long cnt = r[1] == null ? 0 : ((Number) r[1]).longValue();
                    int band = bandForStudentCount(bundles, cnt);
                    String key = pk + ":" + band;
                    freq.merge(key, 1, Integer::sum);
                }
                String best = freq.entrySet().stream()
                        .max(Map.Entry.comparingByValue())
                        .map(Map.Entry::getKey).orElse(null);
                if (best != null) {
                    String[] parts = best.split(":");
                    planKey = parts[0];
                    bandStudents = Integer.parseInt(parts[1]);
                }
            } catch (Exception ignored) { /* fallback to smallest band */ }
        }
        final int targetBand = bandStudents;
        Map<String, Object> bundle = bundles.stream()
                .filter(b -> ((Number) b.get("bandStudents")).intValue() == targetBand)
                .findFirst().orElse(bundles.get(0));
        long price = ((Number) bundle.getOrDefault(planKey, bundle.get("essential"))).longValue();
        return new BandBreakEven(planKey, bandStudents, price,
                studentsNeeded(monthlyCost, feeRate, bandStudents, price));
    }

    private static int bandForStudentCount(List<Map<String, Object>> bundles, long count) {
        for (Map<String, Object> b : bundles) {
            int size = ((Number) b.get("bandStudents")).intValue();
            if (count <= size) return size;
        }
        return ((Number) bundles.get(bundles.size() - 1).get("bandStudents")).intValue();
    }

    public static Integer studentsNeeded(BigDecimal monthlyCost, BigDecimal feeRate,
                                         int bandStudents, long bandMonthlyInr) {
        if (monthlyCost.signum() <= 0) return 0;
        if (bandStudents <= 0 || bandMonthlyInr <= 0) return null;
        BigDecimal netBand = BigDecimal.valueOf(bandMonthlyInr).multiply(BigDecimal.ONE.subtract(feeRate));
        BigDecimal netPerStudent = netBand.divide(BigDecimal.valueOf(bandStudents), 6, RoundingMode.HALF_UP);
        if (netPerStudent.signum() <= 0) return null;
        return monthlyCost.divide(netPerStudent, 0, RoundingMode.CEILING).intValue();
    }

    private long queryActiveStudentCount() {
        if (em == null) return 0;
        try {
            Object v = em.createNativeQuery("SELECT count(*) FROM students WHERE active AND deleted_at IS NULL")
                    .getSingleResult();
            return v == null ? 0 : ((Number) v).longValue();
        } catch (Exception e) {
            return 0;
        }
    }

    @Transactional(readOnly = true)
    public String exportCsv(YearMonth focusMonth, YearMonth from, YearMonth to) {
        Report r = report(focusMonth, from, to);
        List<OwnerCost> allCosts = listCosts();
        StringBuilder sb = new StringBuilder();
        sb.append("section,month_or_name,income_or_amount,fees_or_period,cost_or_spread,net_or_start,margin_or_end,note\n");
        for (MonthRow row : r.series()) {
            sb.append("PROFIT,").append(row.month()).append(',')
                    .append(row.income()).append(',')
                    .append(row.fees()).append(',')
                    .append(row.cost()).append(',')
                    .append(row.net()).append(',')
                    .append(row.marginPct() != null ? row.marginPct() + "%" : "").append(",\n");
        }
        for (OwnerCost c : allCosts) {
            sb.append("COST,").append(csv(c.getName())).append(',')
                    .append(c.getAmountInr()).append(',')
                    .append(c.getPeriod()).append(',')
                    .append(c.getSpreadMonths()).append(',')
                    .append(c.getStartDate()).append(',')
                    .append(c.getEndDate() != null ? c.getEndDate() : "").append(',')
                    .append(csv(c.getNote())).append('\n');
        }
        return sb.toString();
    }

    private static String csv(String v) {
        if (v == null) return "";
        return v.contains(",") || v.contains("\"") || v.contains("\n")
                ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }
}
