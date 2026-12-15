package com.classsight.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.LocalDateTime;
import org.hibernate.annotations.SQLRestriction;

@Entity
@Table(name = "subscriptions")
@SQLRestriction("deleted_at IS NULL")
public class Subscription extends TenantScopedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "plan_key", nullable = false, length = 32)
    private String planKey = "essential";

    @Column(nullable = false, length = 16)
    private String status = "TRIAL";

    @Column(name = "period_start")
    private LocalDateTime periodStart;

    @Column(name = "period_end")
    private LocalDateTime periodEnd;

    @Column(name = "paused_until")
    private java.time.LocalDate pausedUntil;

    @Column(name = "last_usage_warn_month", length = 7)
    private String lastUsageWarnMonth;

    @Column(name = "last_renewal_reminder_day")
    private Integer lastRenewalReminderDay;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getPlanKey() { return planKey; }
    public void setPlanKey(String planKey) { this.planKey = planKey; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getPeriodStart() { return periodStart; }
    public void setPeriodStart(LocalDateTime periodStart) { this.periodStart = periodStart; }
    public LocalDateTime getPeriodEnd() { return periodEnd; }
    public void setPeriodEnd(LocalDateTime periodEnd) { this.periodEnd = periodEnd; }
    public java.time.LocalDate getPausedUntil() { return pausedUntil; }
    public void setPausedUntil(java.time.LocalDate v) { pausedUntil = v; }
    public String getLastUsageWarnMonth() { return lastUsageWarnMonth; }
    public void setLastUsageWarnMonth(String v) { lastUsageWarnMonth = v; }
    public Integer getLastRenewalReminderDay() { return lastRenewalReminderDay; }
    public void setLastRenewalReminderDay(Integer v) { lastRenewalReminderDay = v; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public LocalDateTime getDeletedAt() { return deletedAt; }
    public void setDeletedAt(LocalDateTime v) { deletedAt = v; }
}
