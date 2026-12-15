package com.classsight.service;

import com.classsight.entity.OwnerCost;
import com.classsight.entity.Payment;
import com.classsight.entity.PlatformSetting;
import com.classsight.repository.OwnerCostRepository;
import com.classsight.repository.PaymentRepository;
import com.classsight.repository.PlatformSettingRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProfitServiceTest {

    private PlatformSettingRepository settingsRepo() {
        PlatformSettingRepository repo = mock(PlatformSettingRepository.class);
        when(repo.findBySettingKey(anyString())).thenReturn(Optional.empty());
        when(repo.save(any(PlatformSetting.class))).thenAnswer(inv -> inv.getArgument(0));
        return repo;
    }

    private OwnerCostRepository costRepo(List<OwnerCost> rows) {
        OwnerCostRepository repo = mock(OwnerCostRepository.class);
        when(repo.findAllByOrderByStartDateDescIdDesc()).thenReturn(rows);
        return repo;
    }

    private Payment paid(long id, String amount, int months, LocalDateTime paidAt) {
        Payment p = new Payment();
        p.setId(id);
        p.setStatus(Payment.Status.PAID);
        p.setAmountInr(new BigDecimal(amount));
        p.setMonths(months);
        p.setPaidAt(paidAt);
        return p;
    }

    private OwnerCost cost(String name, String amount, OwnerCost.Period period, int spread,
                           LocalDate start, LocalDate end) {
        OwnerCost c = new OwnerCost();
        c.setName(name);
        c.setAmountInr(new BigDecimal(amount));
        c.setPeriod(period);
        c.setSpreadMonths(spread);
        c.setStartDate(start);
        c.setEndDate(end);
        return c;
    }

    @Test
    void defaultsAssumeZeroCostAndEditableFeeAssumptions() {
        ProfitService svc = new ProfitService(settingsRepo(), mock(PaymentRepository.class),
                costRepo(List.of()), new PlanCatalog());
        ProfitService.Settings s = svc.getSettings();
        assertEquals(0, new BigDecimal("2.0").compareTo(s.feePct()));
        assertEquals(0, new BigDecimal("18.0").compareTo(s.feeGstPct()));

        ProfitService.Report r = svc.report(YearMonth.of(2026, 3), YearMonth.of(2026, 1), YearMonth.of(2026, 3));
        assertEquals(0, BigDecimal.ZERO.compareTo(r.monthlyCost()));
        assertEquals(0, r.costItemCount());
        assertEquals(0, r.cheapestBand().studentsNeeded());
    }

    @Test
    void spreadsMonthlyYearlyAndOneTimeCostsAndMatchesHandComputation() {
        PaymentRepository payments = mock(PaymentRepository.class);
        // ₹12,000 for 12 months paid in Jan -> ₹1,000/month revenue Jan..Dec
        when(payments.findAll()).thenReturn(List.of(
                paid(1, "12000", 12, LocalDateTime.of(2026, 1, 15, 10, 0))));

        // Costs active in Mar 2026:
        // - server: ₹500/mo starting Jan 2026 -> 500.00
        // - domain: ₹1200/yr starting Jan 2026 -> 100.00/mo
        // - setup: ₹1200 one-time spread over 6 months starting Feb 2026 -> 200.00/mo (Feb..Jul)
        // Total monthly cost in Mar 2026 = 500 + 100 + 200 = 800.00
        List<OwnerCost> rows = List.of(
                cost("server", "500", OwnerCost.Period.MONTHLY, 12, LocalDate.of(2026, 1, 1), null),
                cost("domain", "1200", OwnerCost.Period.YEARLY, 12, LocalDate.of(2026, 1, 1), null),
                cost("other", "1200", OwnerCost.Period.ONE_TIME, 6, LocalDate.of(2026, 2, 1), null)
        );
        ProfitService svc = new ProfitService(settingsRepo(), payments, costRepo(rows), new PlanCatalog());

        ProfitService.Report mar = svc.report(YearMonth.of(2026, 3), YearMonth.of(2026, 1), YearMonth.of(2026, 3));
        assertEquals(0, new BigDecimal("1000.00").compareTo(mar.income()));
        // fees = 1000 * (2% + 18% of 2%) = 23.60
        assertEquals(0, new BigDecimal("23.60").compareTo(mar.fees()));
        assertEquals(0, new BigDecimal("800.00").compareTo(mar.monthlyCost()));
        // net = 1000 - 23.60 - 800 = 176.40
        assertEquals(0, new BigDecimal("176.40").compareTo(mar.net()));
        // margin = 176.40 / 1000 * 100 = 17.64%
        assertEquals(0, new BigDecimal("17.64").compareTo(mar.marginPct()));
        assertEquals(3, mar.costItemCount());
        // Break-even students on cheapest band (100 students @ ₹1999 -> net ₹1951.8236 -> ₹19.518236/stu)
        // ceil(800 / 19.518236) = 41
        assertEquals(41, mar.cheapestBand().studentsNeeded());
    }

    @Test
    void ignoresUnpaidPayments() {
        PaymentRepository payments = mock(PaymentRepository.class);
        Payment created = paid(2, "5000", 1, LocalDateTime.of(2026, 2, 1, 0, 0));
        created.setStatus(Payment.Status.CREATED);
        when(payments.findAll()).thenReturn(List.of(created));
        ProfitService svc = new ProfitService(settingsRepo(), payments, costRepo(List.of()), new PlanCatalog());
        ProfitService.Report r = svc.report(YearMonth.of(2026, 2), YearMonth.of(2026, 2), YearMonth.of(2026, 2));
        assertEquals(0, BigDecimal.ZERO.compareTo(r.income()));
        assertEquals(0, r.paidPayments());
        assertNull(r.marginPct());
    }
}
