package com.classsight.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "invoices")
public class Invoice extends TenantScopedEntity {

    public enum Status { ISSUED, PAID, VOID }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "invoice_number", nullable = false, length = 40)
    private String invoiceNumber;

    @Column(name = "plan_key", nullable = false, length = 40)
    private String planKey;

    @Column(name = "band_students")
    private Integer bandStudents;

    @Column(nullable = false, length = 20)
    private String mode = "bundle";

    @Column(nullable = false, length = 20)
    private String term = "monthly";

    @Column(name = "student_count", nullable = false)
    private Integer studentCount = 0;

    @Column(name = "subtotal_inr", nullable = false)
    private java.math.BigDecimal subtotalInr = java.math.BigDecimal.ZERO;

    @Column(name = "gst_inr", nullable = false)
    private java.math.BigDecimal gstInr = java.math.BigDecimal.ZERO;

    @Column(name = "total_inr", nullable = false)
    private java.math.BigDecimal totalInr = java.math.BigDecimal.ZERO;

    @Column(name = "period_month", nullable = false, length = 7)
    private String periodMonth;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status = Status.ISSUED;

    @Column(name = "issued_at", nullable = false)
    private java.time.LocalDateTime issuedAt;

    @Column(name = "due_at")
    private java.time.LocalDate dueAt;

    @Column(name = "paid_at")
    private java.time.LocalDateTime paidAt;

    @Column(name = "paid_by", length = 120)
    private String paidBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private java.time.LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = java.time.LocalDateTime.now();
        if (issuedAt == null) issuedAt = createdAt;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getInvoiceNumber() { return invoiceNumber; }
    public void setInvoiceNumber(String v) { invoiceNumber = v; }
    public String getPlanKey() { return planKey; }
    public void setPlanKey(String v) { planKey = v; }
    public Integer getBandStudents() { return bandStudents; }
    public void setBandStudents(Integer v) { bandStudents = v; }
    public String getMode() { return mode; }
    public void setMode(String v) { mode = v; }
    public String getTerm() { return term; }
    public void setTerm(String v) { term = v; }
    public Integer getStudentCount() { return studentCount; }
    public void setStudentCount(Integer v) { studentCount = v; }
    public java.math.BigDecimal getSubtotalInr() { return subtotalInr; }
    public void setSubtotalInr(java.math.BigDecimal v) { subtotalInr = v; }
    public java.math.BigDecimal getGstInr() { return gstInr; }
    public void setGstInr(java.math.BigDecimal v) { gstInr = v; }
    public java.math.BigDecimal getTotalInr() { return totalInr; }
    public void setTotalInr(java.math.BigDecimal v) { totalInr = v; }
    public String getPeriodMonth() { return periodMonth; }
    public void setPeriodMonth(String v) { periodMonth = v; }
    public Status getStatus() { return status; }
    public void setStatus(Status v) { status = v; }
    public java.time.LocalDateTime getIssuedAt() { return issuedAt; }
    public void setIssuedAt(java.time.LocalDateTime v) { issuedAt = v; }
    public java.time.LocalDate getDueAt() { return dueAt; }
    public void setDueAt(java.time.LocalDate v) { dueAt = v; }
    public java.time.LocalDateTime getPaidAt() { return paidAt; }
    public void setPaidAt(java.time.LocalDateTime v) { paidAt = v; }
    public String getPaidBy() { return paidBy; }
    public void setPaidBy(String v) { paidBy = v; }
    public java.time.LocalDateTime getCreatedAt() { return createdAt; }
}
