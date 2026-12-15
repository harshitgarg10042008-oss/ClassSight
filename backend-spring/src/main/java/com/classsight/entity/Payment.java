package com.classsight.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.hibernate.annotations.SQLRestriction;

/**
 * A Razorpay checkout attempt. NOT tenant-filtered on purpose: the webhook
 * endpoint has no session, so lookups go through the secret order id.
 * Access is still restricted — every row carries tenant_id and is only
 * mutated after signature verification.
 */
@Entity
@Table(name = "payments")
@SQLRestriction("deleted_at IS NULL")
public class Payment {

    public enum Status { CREATED, PAID, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private Long tenantId;

    @Column(name = "plan_key", nullable = false, length = 40)
    private String planKey;

    @Column(name = "months", nullable = false)
    private int months = 1;

    @Column(name = "student_count", nullable = false)
    private int studentCount = 0;

    @Column(name = "amount_inr", nullable = false)
    private BigDecimal amountInr = BigDecimal.ZERO;

    @Column(name = "amount_paise", nullable = false)
    private long amountPaise = 0;

    @Column(nullable = false, length = 8)
    private String currency = "INR";

    @Column(name = "razorpay_order_id", length = 64)
    private String razorpayOrderId;

    @Column(name = "razorpay_payment_id", length = 64)
    private String razorpayPaymentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status = Status.CREATED;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long v) { tenantId = v; }
    public String getPlanKey() { return planKey; }
    public void setPlanKey(String v) { planKey = v; }
    public int getMonths() { return months; }
    public void setMonths(int v) { months = v; }
    public int getStudentCount() { return studentCount; }
    public void setStudentCount(int v) { studentCount = v; }
    public BigDecimal getAmountInr() { return amountInr; }
    public void setAmountInr(BigDecimal v) { amountInr = v; }
    public long getAmountPaise() { return amountPaise; }
    public void setAmountPaise(long v) { amountPaise = v; }
    public String getCurrency() { return currency; }
    public void setCurrency(String v) { currency = v; }
    public String getRazorpayOrderId() { return razorpayOrderId; }
    public void setRazorpayOrderId(String v) { razorpayOrderId = v; }
    public String getRazorpayPaymentId() { return razorpayPaymentId; }
    public void setRazorpayPaymentId(String v) { razorpayPaymentId = v; }
    public Status getStatus() { return status; }
    public void setStatus(Status v) { status = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getPaidAt() { return paidAt; }
    public void setPaidAt(LocalDateTime v) { paidAt = v; }
    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime v) { deletedAt = v; }
}
