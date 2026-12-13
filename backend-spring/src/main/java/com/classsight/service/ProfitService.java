package com.classsight.service;

import com.classsight.entity.Payment;
import com.classsight.entity.PlatformSetting;
import com.classsight.repository.PaymentRepository;
import com.classsight.repository.PlatformSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Owner-only profit view: real paid payments only, monthly cost, gateway fees, break-even. */
@Service
public class ProfitService {

    public static final String KEY_RUNNING_COST = "profit.running_cost_monthly";
    public static final String KEY_FEE_PCT = "profit.fee_pct";
    public static final String KEY_FEE_GST_PCT = "profit.fee_gst_pct";

    private final PlatformSettingRepository settings;
    private final PaymentRepository payments;

    public ProfitService(PlatformSettingRepository settings, PaymentRepository payments) {
        this.settings = settings;
        this.payments = payments;
    }

    public record Settings(BigDecimal runningCostMonthly, BigDecimal feePct, BigDecimal feeGstPct) {}
    public record MonthRow(YearMonth month, BigDecimal income, BigDecimal fees, BigDecimal net) {}
    public record Report(Settings settings, YearMonth month, BigDecimal income, BigDecimal fees,
                         BigDecimal runningCost, BigDecimal net, List<MonthRow> series,
                         Integer breakEvenMonths, int paidPayments) {}

    @Transactional
    public Settings getSettings() {
        return new Settings(decimal(KEY_RUNNING_COST, new BigDecimal("15000")),
                decimal(KEY_FEE_PCT, new BigDecimal("2.0")),
                decimal(KEY_FEE_GST_PCT, new BigDecimal("18.0")));
    }

    @Transactional
    public Settings updateSettings(Settings in, String actor) {
        put(KEY_RUNNING_COST, in.runningCostMonthly(), actor);
        put(KEY_FEE_PCT, in.feePct(), actor);
        put(KEY_FEE_GST_PCT, in.feeGstPct(), actor);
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

    /** Income recognised in a month = sum(amount / months) over PAID payments covering it. */
    public Report report(YearMonth month) {
        Settings cfg = getSettings();
        List<Payment> paid = payments.findAll().stream()
                .filter(p -> p.getStatus() == Payment.Status.PAID && p.getPaidAt() != null)
                .sorted(Comparator.comparing(Payment::getPaidAt))
                .toList();

        // Cover every month from the first payment month through the last covered month,
        // so months without income still count the running cost.
        Map<YearMonth, BigDecimal> incomeByMonth = new java.util.TreeMap<>();
        YearMonth first = null, last = null;
        for (Payment p : paid) {
            int months = Math.max(1, p.getMonths());
            BigDecimal monthly = p.getAmountInr().divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
            YearMonth start = YearMonth.from(p.getPaidAt());
            YearMonth end = start.plusMonths(months - 1);
            if (first == null || start.isBefore(first)) first = start;
            if (last == null || end.isAfter(last)) last = end;
            for (int i = 0; i < months; i++) {
                incomeByMonth.merge(start.plusMonths(i), monthly, BigDecimal::add);
            }
        }
        if (first != null) {
            for (YearMonth m = first; !m.isAfter(last); m = m.plusMonths(1)) {
                incomeByMonth.putIfAbsent(m, BigDecimal.ZERO);
            }
        }

        BigDecimal feeRate = cfg.feePct().add(cfg.feePct().multiply(cfg.feeGstPct()).movePointLeft(2))
                .movePointLeft(2); // pct -> fraction, fee + GST-on-fee
        List<MonthRow> series = new ArrayList<>();
        BigDecimal cumulative = BigDecimal.ZERO;
        Integer breakEven = null;
        for (Map.Entry<YearMonth, BigDecimal> e : incomeByMonth.entrySet()) {
            BigDecimal income = e.getValue();
            BigDecimal fees = income.multiply(feeRate).setScale(2, RoundingMode.HALF_UP);
            BigDecimal net = income.subtract(fees).subtract(cfg.runningCostMonthly());
            cumulative = cumulative.add(net);
            series.add(new MonthRow(e.getKey(), income, fees, net));
            if (breakEven == null && cumulative.signum() >= 0) {
                breakEven = series.size();
            }
        }

        BigDecimal income = incomeByMonth.getOrDefault(month, BigDecimal.ZERO);
        BigDecimal fees = income.multiply(feeRate).setScale(2, RoundingMode.HALF_UP);
        BigDecimal net = income.subtract(fees).subtract(cfg.runningCostMonthly());
        return new Report(cfg, month, income, fees, cfg.runningCostMonthly(), net, series, breakEven, paid.size());
    }
}
