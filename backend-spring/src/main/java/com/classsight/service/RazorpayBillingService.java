package com.classsight.service;

import com.classsight.entity.Invoice;
import com.classsight.entity.Payment;
import com.classsight.entity.Subscription;
import com.classsight.entity.User;
import com.classsight.repository.InvoiceRepository;
import com.classsight.repository.PaymentRepository;
import com.classsight.repository.StudentRepository;
import com.classsight.repository.SubscriptionRepository;
import com.classsight.security.TenantContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Razorpay test-mode checkout: server-side amount calculation, hosted
 * Checkout in the browser, signature verification before activation.
 * Only the institution admin may pay. Activation is idempotent so the
 * verify endpoint and the webhook can both confirm the same payment.
 */
@Service
public class RazorpayBillingService {

    private final RazorpayService razorpay;
    private final PlanCatalog catalog;
    private final PaymentRepository payments;
    private final InvoiceRepository invoices;
    private final SubscriptionRepository subscriptions;
    private final StudentRepository students;
    private final AuditLogService audit;

    public RazorpayBillingService(RazorpayService razorpay, PlanCatalog catalog,
                                  PaymentRepository payments, InvoiceRepository invoices,
                                  SubscriptionRepository subscriptions, StudentRepository students,
                                  AuditLogService audit) {
        this.razorpay = razorpay;
        this.catalog = catalog;
        this.payments = payments;
        this.invoices = invoices;
        this.subscriptions = subscriptions;
        this.students = students;
        this.audit = audit;
    }

    public boolean onlinePaymentsEnabled() {
        return razorpay.isConfigured();
    }

    /** Create a checkout: returns order details for Razorpay Checkout.js. */
    @Transactional
    public Map<String, Object> checkout(User actor, String planKey, int months) {
        requireInstitutionAdmin(actor);
        Long tenantId = actor.getTenantId();
        if (months != 1 && months != 3 && months != 6 && months != 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported billing duration");
        }

        Map<String, Object> calc = TenantContext.callWithTenant(tenantId, () -> {
            int count = (int) students.count();
            return catalog.calculate(Map.of("plan", planKey, "students", Math.max(1, count), "months", months));
        });
        if (Boolean.TRUE.equals(calc.get("customQuote"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Custom quote required above 50000 students");
        }
        BigDecimal total = (BigDecimal) calc.get("totalRupees");
        long paise = total.multiply(BigDecimal.valueOf(100)).longValueExact();

        Payment payment = new Payment();
        payment.setTenantId(tenantId);
        payment.setPlanKey(planKey);
        payment.setMonths(months);
        payment.setStudentCount(((Number) calc.get("students")).intValue());
        payment.setAmountInr(total);
        payment.setAmountPaise(paise);
        payment = payments.save(payment);

        Map<String, Object> order = razorpay.createOrder(paise,
                "cs-pay-" + payment.getId(),
                Map.of("tenant", String.valueOf(tenantId), "payment", String.valueOf(payment.getId())));
        String orderId = String.valueOf(order.get("id"));
        payment.setRazorpayOrderId(orderId);
        payments.save(payment);

        audit.recordRequest(tenantId, actor.getUsername(), "PAYMENT_INITIATED", "payment",
                payment.getId(), Map.of("planKey", planKey, "months", months, "amountInr", total.toPlainString()), null);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("paymentId", payment.getId());
        result.put("orderId", orderId);
        result.put("amount", paise);
        result.put("currency", "INR");
        result.put("keyId", razorpay.keyIdForClient());
        result.put("planKey", planKey);
        result.put("months", months);
        result.put("amountInr", total);
        return result;
    }

    /** Verify checkout signature and activate the plan. Idempotent. */
    @Transactional
    public Map<String, Object> verify(User actor, Long paymentId, String orderId,
                                      String razorpayPaymentId, String signature) {
        requireInstitutionAdmin(actor);
        Payment payment = payments.findById(paymentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found"));
        if (!payment.getTenantId().equals(actor.getTenantId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found");
        }
        if (!orderId.equals(payment.getRazorpayOrderId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Order mismatch");
        }
        if (!razorpay.verifyPaymentSignature(orderId, razorpayPaymentId, signature)) {
            audit.recordRequest(actor.getTenantId(), actor.getUsername(), "PAYMENT_SIGNATURE_REJECTED",
                    "payment", paymentId, Map.of(), null);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Payment verification failed");
        }
        activate(payment, razorpayPaymentId, actor.getUsername());
        return Map.of("status", "PAID", "paymentId", paymentId, "planKey", payment.getPlanKey());
    }

    /** Razorpay webhook — signature verified, idempotent activation. */
    @Transactional
    public void handleWebhook(String rawBody, String signatureHeader) {
        if (!razorpay.isWebhookConfigured()
                || !razorpay.verifyWebhookSignature(rawBody, signatureHeader)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid webhook signature");
        }
        String orderId = RazorpayService.orderIdFromWebhook(rawBody);
        if (orderId == null) return; // unrelated event shape — acknowledge
        Optional<Payment> found = payments.findByRazorpayOrderId(orderId);
        if (found.isEmpty()) return;
        Payment payment = found.get();
        TenantContext.runWithTenant(payment.getTenantId(), () -> activate(payment, null, "razorpay-webhook"));
    }

    private void activate(Payment payment, String razorpayPaymentId, String actorName) {
        if (payment.getStatus() == Payment.Status.PAID) return; // idempotent
        payment.setStatus(Payment.Status.PAID);
        payment.setPaidAt(LocalDateTime.now());
        if (razorpayPaymentId != null) payment.setRazorpayPaymentId(razorpayPaymentId);
        payments.save(payment);

        Long tenantId = payment.getTenantId();
        // Receipt invoice for the purchased term (manual invoices stay untouched).
        String period = YearMonth.now().toString();
        Optional<Invoice> existing = invoices.findByTenantIdAndPeriodMonthAndPlanKey(
                tenantId, period, payment.getPlanKey());
        Invoice inv = existing.orElseGet(Invoice::new);
        if (inv.getId() == null) {
            inv.setTenantId(tenantId);
            inv.setInvoiceNumber("CS-" + tenantId + "-RZ" + payment.getId());
            inv.setPlanKey(payment.getPlanKey());
            inv.setMode("razorpay");
            inv.setTerm(String.valueOf(payment.getMonths()));
            inv.setStudentCount(payment.getStudentCount());
            inv.setSubtotalInr(payment.getAmountInr());
            inv.setGstInr(BigDecimal.ZERO);
            inv.setTotalInr(payment.getAmountInr());
            inv.setPeriodMonth(period);
            inv.setIssuedAt(LocalDateTime.now());
            inv.setDueAt(null);
        }
        inv.setStatus(Invoice.Status.PAID);
        inv.setPaidAt(LocalDateTime.now());
        inv.setPaidBy(actorName);
        invoices.save(inv);

        // Activate / extend the subscription.
        Subscription sub = subscriptions.findByTenantId(tenantId).orElseGet(Subscription::new);
        if (sub.getId() == null) {
            sub.setTenantId(tenantId);
            sub.setPeriodStart(LocalDateTime.now());
        }
        sub.setPlanKey(payment.getPlanKey());
        sub.setStatus("ACTIVE");
        LocalDateTime base = sub.getPeriodEnd() != null && sub.getPeriodEnd().isAfter(LocalDateTime.now())
                ? sub.getPeriodEnd() : LocalDateTime.now();
        sub.setPeriodEnd(base.plusMonths(payment.getMonths()));
        sub.setPausedUntil(null);
        subscriptions.save(sub);

        audit.recordRequest(tenantId, actorName, "PAYMENT_CAPTURED", "payment",
                payment.getId(), Map.of("planKey", payment.getPlanKey(), "months", payment.getMonths(),
                        "amountInr", payment.getAmountInr().toPlainString(),
                        "razorpayPaymentId", payment.getRazorpayPaymentId() == null ? "" : payment.getRazorpayPaymentId()),
                null);
    }

    @Transactional(readOnly = true)
    public List<Payment> listPayments(Long tenantId) {
        return payments.findByTenantIdOrderByCreatedAtDesc(tenantId);
    }

    private void requireInstitutionAdmin(User actor) {
        if (actor == null) throw new AccessDeniedException("Authentication required");
        if (actor.getRole() != User.Role.INSTITUTION_ADMIN) {
            throw new AccessDeniedException("Only the institution admin can manage billing payments");
        }
    }
}
