package com.classsight.entity;

import jakarta.persistence.*;

/** One settings row per tenant; tenant_id is the primary key (V34). */
@Entity
@Table(name = "institution_settings")
public class InstitutionSettings {

    @Id
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private Long tenantId;

    @Column(name = "lectures_per_day", nullable = false)
    private Integer lecturesPerDay = 8;

    @Column(name = "attendance_warning_percent", nullable = false)
    private java.math.BigDecimal attendanceWarningPercent = new java.math.BigDecimal("65.00");

    @Column(name = "on_duty_as_present", nullable = false)
    private Boolean onDutyAsPresent = true;

    @Column(name = "updated_at", nullable = false)
    private java.time.LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    protected void touch() { updatedAt = java.time.LocalDateTime.now(); }

    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public Integer getLecturesPerDay() { return lecturesPerDay; }
    public void setLecturesPerDay(Integer v) { lecturesPerDay = v; }
    public java.math.BigDecimal getAttendanceWarningPercent() { return attendanceWarningPercent; }
    public void setAttendanceWarningPercent(java.math.BigDecimal v) { attendanceWarningPercent = v; }
    public Boolean getOnDutyAsPresent() { return onDutyAsPresent; }
    public void setOnDutyAsPresent(Boolean v) { onDutyAsPresent = v; }
    public java.time.LocalDateTime getUpdatedAt() { return updatedAt; }
}
