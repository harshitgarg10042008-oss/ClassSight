package com.classsight.service;

import com.classsight.entity.*;
import com.classsight.repository.*;
import com.classsight.security.TenantContext;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Billing lifecycle: manual invoices, pause-a-month, renewal reminders through
 * the email outbox, 80% usage warnings and grace-period read-only enforcement.
 * No payment gateway — the owner marks invoices paid manually.
 */
@Service
public class BillingService {

    public static final int GRACE_DAYS = 7;
    private static final List<Integer> REMINDER_DAYS = List.of(7, 3, 1);

    private final SubscriptionRepository subscriptions;
    private final InvoiceRepository invoices;
    private final PlanCatalog catalog;
    private final StudentRepository students;
    private final TenantRepository tenants;
    private final UserRepository users;
    private final EmailOutboxService outbox;
    private final Clock clock;

    public BillingService(SubscriptionRepository subscriptions, InvoiceRepository invoices,
                          PlanCatalog catalog, StudentRepository students, TenantRepository tenants,
                          UserRepository users, EmailOutboxService outbox, Clock clock) {
        this.subscriptions = subscriptions;
        this.invoices = invoices;
        this.catalog = catalog;
        this.students = students;
        this.tenants = tenants;
        this.users = users;
        this.outbox = outbox;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    private LocalDate today() { return LocalDate.now(clock); }

    // ── Tenant-facing ───────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Map<String, Object> billingStatus() {
        Long tenantId = TenantContext.requireTenantId();
        return TenantContext.callWithTenant(tenantId, () -> {
            Subscription sub = subscriptions.findByTenantId(tenantId).orElse(null);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("planKey", sub == null ? null : sub.getPlanKey());
            m.put("status", sub == null ? "TRIAL" : effectiveStatus(sub));
            m.put("periodStart", sub == null ? null : sub.getPeriodStart());
            m.put("periodEnd", sub == null ? null : sub.getPeriodEnd());
            m.put("pausedUntil", sub == null ? null : sub.getPausedUntil());
            m.put("paused", isPaused(sub));
            m.put("readOnly", isReadOnly(sub));
            m.put("graceDaysRemaining", graceDaysRemaining(sub));
            m.put("invoices", invoices.findByTenantIdOrderByPeriodMonthDesc(tenantId));
            return m;
        });
    }

    @Transactional
    public Subscription pause(User actor) {
        requireBillingManager(actor);
        Long tenantId = TenantContext.requireTenantId();
        Subscription sub = subscriptions.findByTenantId(tenantId)
                .orElseThrow(() -> new IllegalStateException("No subscription to pause"));
        LocalDate newUntil = today().plusMonths(1);
        if (sub.getPausedUntil() != null && sub.getPausedUntil().isAfter(newUntil)) {
            newUntil = sub.getPausedUntil();
        }
        sub.setPausedUntil(newUntil);
        return subscriptions.save(sub);
    }

    @Transactional(readOnly = true)
    public List<Invoice> listInvoices() {
        return invoices.findByTenantIdOrderByPeriodMonthDesc(TenantContext.requireTenantId());
    }

    @Transactional(readOnly = true)
    public List<Invoice> listForTenant(Long tenantId) {
        return TenantContext.callWithTenant(tenantId,
                () -> invoices.findByTenantIdOrderByPeriodMonthDesc(tenantId));
    }

    // ── Owner-facing ────────────────────────────────────────────────────────

    /** Generate (or return existing) manual invoice for a tenant+month. */
    @Transactional
    public Invoice generateInvoice(Long tenantId, YearMonth month) {
        return TenantContext.callWithTenant(tenantId, () -> {
            Subscription sub = subscriptions.findByTenantId(tenantId).orElse(null);
            String planKey = sub != null ? sub.getPlanKey()
                    : tenants.findById(tenantId).map(Tenant::getPlanKey).orElse("essential");
            String period = month.toString(); // YYYY-MM
            Optional<Invoice> existing = invoices.findByTenantIdAndPeriodMonthAndPlanKey(tenantId, period, planKey);
            if (existing.isPresent()) return existing.get();

            int studentCount = (int) students.count();
            Map<String, Object> calc = catalog.calculate(Map.of(
                    "plan", planKey, "students", Math.max(1, studentCount),
                    "mode", "bundle", "term", "monthly"));
            if (Boolean.TRUE.equals(calc.get("customQuote"))) {
                throw new IllegalStateException("Custom quote required; cannot auto-invoice");
            }
            Invoice inv = new Invoice();
            inv.setTenantId(tenantId);
            inv.setInvoiceNumber("CS-" + tenantId + "-" + period.replace("-", ""));
            inv.setPlanKey(planKey);
            inv.setBandStudents(bandFor(studentCount));
            inv.setMode("bundle");
            inv.setTerm("monthly");
            inv.setStudentCount(studentCount);
            inv.setSubtotalInr((java.math.BigDecimal) calc.get("subtotalRupees"));
            inv.setGstInr((java.math.BigDecimal) calc.get("gstRupees"));
            inv.setTotalInr((java.math.BigDecimal) calc.get("totalRupees"));
            inv.setPeriodMonth(period);
            inv.setStatus(Invoice.Status.ISSUED);
            inv.setIssuedAt(LocalDateTime.now(clock));
            inv.setDueAt(month.atEndOfMonth());
            return invoices.save(inv);
        });
    }

    private Integer bandFor(int students) {
        @SuppressWarnings("unchecked")
        Map<String, Object> billing = (Map<String, Object>) catalog.publicDocument().get("billing");
        List<Map<String, Object>> bundles = billing == null ? List.of()
                : (List<Map<String, Object>>) billing.get("bundles");
        for (Map<String, Object> band : bundles) {
            int size = ((Number) band.get("bandStudents")).intValue();
            if (students <= size) return size;
        }
        return null;
    }

    @Transactional
    public Invoice markPaid(Long invoiceId, String actorName) {
        Invoice inv = invoices.findById(invoiceId)
                .orElseThrow(() -> new IllegalArgumentException("Invoice not found: " + invoiceId));
        if (inv.getStatus() == Invoice.Status.PAID) return inv; // idempotent
        inv.setStatus(Invoice.Status.PAID);
        inv.setPaidAt(LocalDateTime.now(clock));
        inv.setPaidBy(actorName);
        return invoices.save(inv);
    }

    // ── Scheduled lifecycle ─────────────────────────────────────────────────

    /** Daily: PAST_DUE transition, renewal reminders (7/3/1 days), 80% usage warning. */
    @Scheduled(cron = "${app.billing.cron:0 30 2 * * *}")
    @Transactional
    public void dailyBillingSweep() {
        for (Tenant tenant : tenants.findByStatus(Tenant.TenantStatus.ACTIVE)) {
            try {
                TenantContext.runWithTenant(tenant.getId(), () -> sweepTenant(tenant.getId()));
            } catch (Exception ignored) {
                // one tenant's billing issue must not stop the sweep
            }
        }
    }

    private void sweepTenant(Long tenantId) {
        Subscription sub = subscriptions.findByTenantId(tenantId).orElse(null);
        if (sub == null || !"ACTIVE".equals(sub.getStatus()) || sub.getPeriodEnd() == null) return;
        LocalDate periodEnd = sub.getPeriodEnd().toLocalDate();
        LocalDate now = today();

        if (now.isAfter(periodEnd) && !isPaused(sub)) {
            if (!"PAST_DUE".equals(sub.getStatus())) {
                sub.setStatus("PAST_DUE");
                subscriptions.save(sub);
            }
        }

        long daysToEnd = ChronoUnit.DAYS.between(now, periodEnd);
        if (REMINDER_DAYS.contains((int) daysToEnd)
                && !Objects.equals(sub.getLastRenewalReminderDay(), (int) daysToEnd)) {
            notifyAdmins(tenantId, "renewal-reminder", Map.of(
                    "daysRemaining", String.valueOf(daysToEnd),
                    "periodEnd", periodEnd.toString(),
                    "planKey", sub.getPlanKey() == null ? "" : sub.getPlanKey()));
            sub.setLastRenewalReminderDay((int) daysToEnd);
            subscriptions.save(sub);
        }

        // 80% usage warning against the plan's student band (once per month)
        String month = YearMonth.now(clock).toString();
        if (!month.equals(sub.getLastUsageWarnMonth())) {
            PlanCatalog.PlanDefinition plan = catalog.require(sub.getPlanKey());
            Integer studentLimit = plan.limits().get("students");
            if (studentLimit != null) {
                long count = students.count();
                if (count * 5 >= studentLimit * 4) { // >= 80%
                    notifyAdmins(tenantId, "usage-warning", Map.of(
                            "usagePercent", String.valueOf(count * 100 / studentLimit),
                            "studentLimit", String.valueOf(studentLimit),
                            "planKey", sub.getPlanKey()));
                    sub.setLastUsageWarnMonth(month);
                    subscriptions.save(sub);
                }
            }
        }
    }

    private void notifyAdmins(Long tenantId, String template, Map<String, String> vars) {
        List<User> admins = users.findByTenantIdAndRoleIn(tenantId,
                List.of(User.Role.INSTITUTION_ADMIN, User.Role.HOD));
        for (User admin : admins) {
            if (admin.getEmail() != null && !admin.getEmail().isBlank()) {
                outbox.enqueue(tenantId, admin.getEmail(), template, vars, null);
            }
        }
    }

    // ── Status helpers (also used by PlanGuard) ─────────────────────────────

    public boolean isPaused(Subscription sub) {
        return sub != null && sub.getPausedUntil() != null
                && !today().isAfter(sub.getPausedUntil());
    }

    public String effectiveStatus(Subscription sub) {
        if (isPaused(sub)) return "PAUSED";
        return sub.getStatus();
    }

    public Long graceDaysRemaining(Subscription sub) {
        if (sub == null || sub.getPeriodEnd() == null || !"PAST_DUE".equals(sub.getStatus())) return null;
        long days = ChronoUnit.DAYS.between(today(), sub.getPeriodEnd().toLocalDate()) * -1;
        return Math.max(0, GRACE_DAYS - days);
    }

    /** True when the subscription is past due beyond the 7-day grace window. */
    public boolean isReadOnly(Subscription sub) {
        if (sub == null || sub.getPeriodEnd() == null) return false;
        if (isPaused(sub)) return false;
        return "PAST_DUE".equals(sub.getStatus())
                && today().isAfter(sub.getPeriodEnd().toLocalDate().plusDays(GRACE_DAYS));
    }

    /** Throws when the tenant is in read-only billing state. Export paths must NOT call this. */
    @Transactional(readOnly = true)
    public void assertWritable() {
        Long tenantId = TenantContext.requireTenantId();
        Subscription sub = TenantContext.callWithTenant(tenantId, () ->
                subscriptions.findByTenantId(tenantId).orElse(null));
        if (isReadOnly(sub)) {
            throw new PlanViolationException("BILLING_READ_ONLY", "subscription", null);
        }
    }

    private void requireBillingManager(User actor) {
        if (actor == null) throw new AccessDeniedException("Authentication required");
        if (actor.getRole() != User.Role.HOD && actor.getRole() != User.Role.INSTITUTION_ADMIN) {
            throw new AccessDeniedException("Only the HOD or institution admin can manage billing");
        }
    }
}
