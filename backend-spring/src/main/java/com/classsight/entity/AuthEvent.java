package com.classsight.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "auth_events")
public class AuthEvent {

    public enum EventType {
        LOGIN_OK,
        LOGIN_FAIL,
        LOCKED,
        UNLOCKED,
        REFRESH,
        REFRESH_REUSE,
        LOGOUT,
        LOGOUT_ALL,
        SIGNUP,
        EMAIL_VERIFIED,
        VERIFICATION_RESENT,
        PASSWORD_RESET_REQUESTED,
        PASSWORD_RESET_DONE,
        INVITE_CREATED,
        INVITE_REVOKED,
        INVITE_ACCEPTED,
        JOIN_REQUESTED,
        JOIN_REQUEST_APPROVED,
        JOIN_REQUEST_REJECTED,
        CONSENT_WITHDRAWN,
        GUARDIAN_CONSENT_RECORDED,
        STUDENT_EXPORTED,
        STUDENT_DELETED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @Column(name = "tenant_id")
    private Long tenantId;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "username_attempted", length = 255)
    private String usernameAttempted;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private EventType type;

    @Column(length = 64)
    private String ip;

    @Column(name = "user_agent", length = 512)
    private String userAgent;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public String getUsernameAttempted() { return usernameAttempted; }
    public void setUsernameAttempted(String usernameAttempted) { this.usernameAttempted = usernameAttempted; }

    public EventType getType() { return type; }
    public void setType(EventType type) { this.type = type; }

    public String getIp() { return ip; }
    public void setIp(String ip) { this.ip = ip; }

    public String getUserAgent() { return userAgent; }
    public void setUserAgent(String userAgent) { this.userAgent = userAgent; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
