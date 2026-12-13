package com.classsight.service;

import com.classsight.entity.Payment;
import com.classsight.entity.PlatformSetting;
import com.classsight.repository.PaymentRepository;
import com.classsight.repository.PlatformSettingRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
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

    private Payment paid(long id, String amount, int months, LocalDateTime paidAt) {
        Payment p = new Payment();
        p.setId(id);
        p.setStatus(Payment.Status.PAID);
        p.setAmountInr(new BigDecimal(amount));
        p.setMonths(months);
        p.setPaidAt(paidAt);
        return p;
    }

    @Test
    void defaultsWhenNoSettings() {
        ProfitService svc = new ProfitService(settingsRepo(), mock(PaymentRepository.class));
        ProfitService.Settings s = svc.getSettings();
        assertEquals(0, new BigDecimal("15000").compareTo(s.runningCostMonthly()));
        assertEquals(0, new BigDecimal("2.0").compareTo(s.feePct()));
        assertEquals(0, new BigDecimal("18.0").compareTo(s.feeGstPct()));
    }

    @Test
    void spreadsPrepaidPlanAcrossCoveredMonths() {
        PaymentRepository payments = mock(PaymentRepository.class);
        // ₹12000 for 12 months paid in Jan -> ₹1000/month income Jan..Dec
        when(payments.findAll()).thenReturn(List.of(
                paid(1, "12000", 12, LocalDateTime.of(2026, 1, 15, 10, 0))));
        ProfitService svc = new ProfitService(settingsRepo(), payments);

        ProfitService.Report mar = svc.report(YearMonth.of(2026, 3));
        assertEquals(0, new BigDecimal("1000.00").compareTo(mar.income()));
        // fees = 1000 * (2% + 18% of 2%) = 23.60
        assertEquals(0, new BigDecimal("23.60").compareTo(mar.fees()));
        // net = 1000 - 23.60 - 15000 = -14023.60
        assertEquals(0, new BigDecimal("-14023.60").compareTo(mar.net()));
        assertNull(mar.breakEvenMonths());
        assertEquals(12, mar.series().size());
        assertEquals(1, mar.paidPayments());
    }

    @Test
    void breakEvenCountsMonthsUntilCumulativeProfit() {
        PaymentRepository payments = mock(PaymentRepository.class);
        // Jan: ₹6000 one-month plan -> net -9141.60; Feb onward: ₹240000/12mo = ₹20000/mo -> net +4528/mo
        when(payments.findAll()).thenReturn(List.of(
                paid(1, "6000", 1, LocalDateTime.of(2026, 1, 1, 0, 0)),
                paid(2, "240000", 12, LocalDateTime.of(2026, 2, 1, 0, 0))));
        ProfitService svc = new ProfitService(settingsRepo(), payments);
        ProfitService.Report r = svc.report(YearMonth.of(2026, 6));
        // Jan cum -9141.60, Feb -4613.60, Mar -85.60, Apr +4442.40 -> break-even month 4
        assertEquals(4, r.breakEvenMonths());
        assertTrue(r.net().signum() > 0);
    }

    @Test
    void immediatelyProfitableBreaksEvenInMonthOne() {
        PaymentRepository payments = mock(PaymentRepository.class);
        when(payments.findAll()).thenReturn(List.of(
                paid(1, "240000", 12, LocalDateTime.of(2026, 1, 1, 0, 0))));
        ProfitService svc = new ProfitService(settingsRepo(), payments);
        ProfitService.Report r = svc.report(YearMonth.of(2026, 6));
        assertEquals(0, new BigDecimal("20000.00").compareTo(r.income()));
        assertEquals(1, r.breakEvenMonths());
    }

    @Test
    void ignoresUnpaidPayments() {
        PaymentRepository payments = mock(PaymentRepository.class);
        Payment created = paid(2, "5000", 1, LocalDateTime.of(2026, 2, 1, 0, 0));
        created.setStatus(Payment.Status.CREATED);
        when(payments.findAll()).thenReturn(List.of(created));
        ProfitService svc = new ProfitService(settingsRepo(), payments);
        ProfitService.Report r = svc.report(YearMonth.of(2026, 2));
        assertEquals(0, BigDecimal.ZERO.compareTo(r.income()));
        assertEquals(0, r.paidPayments());
    }
}
