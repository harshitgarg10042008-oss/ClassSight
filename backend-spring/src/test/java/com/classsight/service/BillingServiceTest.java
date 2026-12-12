package com.classsight.service;

import com.classsight.entity.*;
import com.classsight.repository.*;
import com.classsight.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BillingServiceTest {

    private static final Long TENANT = 1L;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-12T00:00:00Z"), ZoneOffset.UTC);

    private final SubscriptionRepository subscriptions = mock(SubscriptionRepository.class);
    private final InvoiceRepository invoices = mock(InvoiceRepository.class);
    private final StudentRepository students = mock(StudentRepository.class);
    private final TenantRepository tenants = mock(TenantRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final EmailOutboxService outbox = mock(EmailOutboxService.class);

    private final BillingService service = new BillingService(subscriptions, invoices,
            new PlanCatalog(), students, tenants, users, outbox, CLOCK);

    @AfterEach
    void clear() { TenantContext.clear(); }

    private Subscription sub(String status, LocalDate periodEnd) {
        Subscription s = new Subscription();
        s.setId(1L); s.setTenantId(TENANT); s.setPlanKey("essential");
        s.setStatus(status);
        s.setPeriodEnd(periodEnd == null ? null : periodEnd.atTime(23, 59));
        return s;
    }

    @Test
    void pauseSetsOneMonthAndSuppressesReadOnly() {
        TenantContext.runWithTenant(TENANT, () -> {
            Subscription s = sub("PAST_DUE", LocalDate.now(CLOCK).minusDays(30));
            when(subscriptions.findByTenantId(TENANT)).thenReturn(Optional.of(s));
            when(subscriptions.save(any())).thenAnswer(inv -> inv.getArgument(0));

            User hod = new User(); hod.setRole(User.Role.HOD);
            Subscription paused = service.pause(hod);
            assertEquals(LocalDate.now(CLOCK).plusMonths(1), paused.getPausedUntil());
            assertTrue(service.isPaused(paused));
            assertFalse(service.isReadOnly(paused)); // pause suppresses read-only
            assertEquals("PAUSED", service.effectiveStatus(paused));
        });
    }

    @Test
    void gracePeriodReadOnlyAfterSevenDays() {
        Subscription pastEnd = sub("PAST_DUE", LocalDate.now(CLOCK).minusDays(8));
        assertTrue(service.isReadOnly(pastEnd));
        assertEquals(0L, service.graceDaysRemaining(pastEnd));

        Subscription withinGrace = sub("PAST_DUE", LocalDate.now(CLOCK).minusDays(3));
        assertFalse(service.isReadOnly(withinGrace));
        assertEquals(4L, service.graceDaysRemaining(withinGrace));

        Subscription active = sub("ACTIVE", LocalDate.now(CLOCK).plusDays(10));
        assertFalse(service.isReadOnly(active));
        assertNull(service.graceDaysRemaining(active));
    }

    @Test
    void generateInvoiceUsesPlanCatalogAndIsIdempotent() {
        TenantContext.runWithTenant(TENANT, () -> {
            Subscription s = sub("ACTIVE", LocalDate.now(CLOCK).plusDays(10));
            when(subscriptions.findByTenantId(TENANT)).thenReturn(Optional.of(s));
            when(students.count()).thenReturn(120L);
            when(invoices.findByTenantIdAndPeriodMonthAndPlanKey(TENANT, "2026-11", "essential"))
                    .thenReturn(Optional.empty());
            when(invoices.save(any())).thenAnswer(inv -> inv.getArgument(0));

            Invoice inv = service.generateInvoice(TENANT, YearMonth.of(2026, 11));
            // 120 students -> 300 band? No: 100 band covers <=100; 120 -> 300 band essential 2768
            assertEquals(0, new java.math.BigDecimal("2768").compareTo(inv.getSubtotalInr()));
            assertEquals(0, new java.math.BigDecimal("498").compareTo(inv.getGstInr()));
            assertEquals(0, new java.math.BigDecimal("3266").compareTo(inv.getTotalInr()));
            assertEquals(300, inv.getBandStudents());
            assertEquals(Invoice.Status.ISSUED, inv.getStatus());

            // second call returns the existing invoice (idempotent)
            when(invoices.findByTenantIdAndPeriodMonthAndPlanKey(TENANT, "2026-11", "essential"))
                    .thenReturn(Optional.of(inv));
            Invoice again = service.generateInvoice(TENANT, YearMonth.of(2026, 11));
            assertSame(inv, again);
            verify(invoices, times(1)).save(any());
        });
    }

    @Test
    void markPaidIsIdempotent() {
        Invoice inv = new Invoice();
        inv.setId(4L); inv.setStatus(Invoice.Status.ISSUED);
        when(invoices.findById(4L)).thenReturn(Optional.of(inv));
        when(invoices.save(any())).thenAnswer(i -> i.getArgument(0));

        Invoice paid = service.markPaid(4L, "owner1");
        assertEquals(Invoice.Status.PAID, paid.getStatus());
        assertNotNull(paid.getPaidAt());
        assertEquals("owner1", paid.getPaidBy());

        Invoice again = service.markPaid(4L, "owner2");
        assertEquals("owner1", again.getPaidBy()); // unchanged
    }

    @Test
    void renewalReminderAndUsageWarningSentOnce() {
        Tenant tenant = new Tenant();
        tenant.setId(TENANT); tenant.setStatus(Tenant.TenantStatus.ACTIVE);
        when(tenants.findByStatus(Tenant.TenantStatus.ACTIVE)).thenReturn(List.of(tenant));

        Subscription s = sub("ACTIVE", LocalDate.now(CLOCK).plusDays(7));
        s.setPlanKey("essential");
        when(subscriptions.findByTenantId(TENANT)).thenReturn(Optional.of(s));
        when(subscriptions.save(any())).thenAnswer(inv -> inv.getArgument(0));
        User admin = new User(); admin.setRole(User.Role.INSTITUTION_ADMIN);
        admin.setEmail("admin@college.edu");
        when(users.findByTenantIdAndRoleIn(eq(TENANT), anyList())).thenReturn(List.of(admin));
        when(students.count()).thenReturn(450L); // essential limit 500 -> 90% >= 80%

        service.dailyBillingSweep();
        verify(outbox, times(1)).enqueue(eq(TENANT), eq("admin@college.edu"), eq("renewal-reminder"), anyMap(), isNull());
        verify(outbox, times(1)).enqueue(eq(TENANT), eq("admin@college.edu"), eq("usage-warning"), anyMap(), isNull());

        // second sweep same day: reminders deduped
        service.dailyBillingSweep();
        verify(outbox, times(1)).enqueue(eq(TENANT), eq("admin@college.edu"), eq("renewal-reminder"), anyMap(), isNull());
        verify(outbox, times(1)).enqueue(eq(TENANT), eq("admin@college.edu"), eq("usage-warning"), anyMap(), isNull());
    }
}
