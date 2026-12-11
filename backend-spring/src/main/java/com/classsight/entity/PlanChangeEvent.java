package com.classsight.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "plan_change_events")
public class PlanChangeEvent extends TenantScopedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actor_user_id")
    private Long actorUserId;

    @Column(name = "previous_plan_key", length = 32)
    private String previousPlanKey;

    @Column(name = "new_plan_key", nullable = false, length = 32)
    private String newPlanKey;

    @Column(name = "previous_status", length = 16)
    private String previousStatus;

    @Column(name = "new_status", nullable = false, length = 16)
    private String newStatus;

    @Column(length = 256)
    private String reason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Long getActorUserId() { return actorUserId; }
    public void setActorUserId(Long actorUserId) { this.actorUserId = actorUserId; }
    public String getPreviousPlanKey() { return previousPlanKey; }
    public void setPreviousPlanKey(String previousPlanKey) { this.previousPlanKey = previousPlanKey; }
    public String getNewPlanKey() { return newPlanKey; }
    public void setNewPlanKey(String newPlanKey) { this.newPlanKey = newPlanKey; }
    public String getPreviousStatus() { return previousStatus; }
    public void setPreviousStatus(String previousStatus) { this.previousStatus = previousStatus; }
    public String getNewStatus() { return newStatus; }
    public void setNewStatus(String newStatus) { this.newStatus = newStatus; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
