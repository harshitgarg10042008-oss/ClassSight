package com.classsight.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "user_totp")
public class UserTotp {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;
    @Column(name = "tenant_id")
    private Long tenantId;
    @Column(name = "secret_ciphertext", nullable = false)
    private byte[] secretCiphertext;
    @Column(name = "secret_nonce", nullable = false)
    private byte[] secretNonce;
    @Column(name = "secret_key_id", nullable = false, length = 64)
    private String secretKeyId;
    @Column(name = "pending_secret_ciphertext")
    private byte[] pendingSecretCiphertext;
    @Column(name = "pending_secret_nonce")
    private byte[] pendingSecretNonce;
    @Column(name = "pending_secret_key_id", length = 64)
    private String pendingSecretKeyId;
    @Column(nullable = false)
    private Boolean enabled = false;
    @Column(name = "last_verified_step")
    private Long lastVerifiedStep;
    @Column(name = "failed_attempts", nullable = false)
    private Integer failedAttempts = 0;
    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() { createdAt = LocalDateTime.now(); updatedAt = createdAt; }
    @PreUpdate
    void onUpdate() { updatedAt = LocalDateTime.now(); }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
    public byte[] getSecretCiphertext() { return secretCiphertext; }
    public void setSecretCiphertext(byte[] secretCiphertext) { this.secretCiphertext = secretCiphertext; }
    public byte[] getSecretNonce() { return secretNonce; }
    public void setSecretNonce(byte[] secretNonce) { this.secretNonce = secretNonce; }
    public String getSecretKeyId() { return secretKeyId; }
    public void setSecretKeyId(String secretKeyId) { this.secretKeyId = secretKeyId; }
    public byte[] getPendingSecretCiphertext() { return pendingSecretCiphertext; }
    public void setPendingSecretCiphertext(byte[] pendingSecretCiphertext) { this.pendingSecretCiphertext = pendingSecretCiphertext; }
    public byte[] getPendingSecretNonce() { return pendingSecretNonce; }
    public void setPendingSecretNonce(byte[] pendingSecretNonce) { this.pendingSecretNonce = pendingSecretNonce; }
    public String getPendingSecretKeyId() { return pendingSecretKeyId; }
    public void setPendingSecretKeyId(String pendingSecretKeyId) { this.pendingSecretKeyId = pendingSecretKeyId; }
    public Boolean getEnabled() { return enabled; }
    public void setEnabled(Boolean enabled) { this.enabled = enabled; }
    public Long getLastVerifiedStep() { return lastVerifiedStep; }
    public void setLastVerifiedStep(Long lastVerifiedStep) { this.lastVerifiedStep = lastVerifiedStep; }
    public Integer getFailedAttempts() { return failedAttempts == null ? 0 : failedAttempts; }
    public void setFailedAttempts(Integer failedAttempts) { this.failedAttempts = failedAttempts; }
    public LocalDateTime getLockedUntil() { return lockedUntil; }
    public void setLockedUntil(LocalDateTime lockedUntil) { this.lockedUntil = lockedUntil; }
}
