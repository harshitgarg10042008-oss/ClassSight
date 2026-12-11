package com.classsight.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * One row per tenant per PrivacyRetentionService run (B3). Plain entity with an
 * explicit tenant_id FK (like AuthEvent) — written under TenantContext during
 * the per-tenant sweep.
 */
@Entity
@Table(name = "purge_reports")
public class PurgeReport {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "ran_at", nullable = false)
    private LocalDateTime ranAt;

    @Column(name = "dry_run", nullable = false)
    private boolean dryRun;

    @Column(name = "sessions_scanned", nullable = false)
    private int sessionsScanned;

    @Column(name = "photos_deleted", nullable = false)
    private int photosDeleted;

    @Column(name = "rows_cleared", nullable = false)
    private int rowsCleared;

    @Column(name = "storage_deleted", nullable = false)
    private int storageDeleted;

    @Column(name = "errors", nullable = false)
    private int errors;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "details", columnDefinition = "jsonb")
    private String details;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getTenantId() { return tenantId; }
    public void setTenantId(Long tenantId) { this.tenantId = tenantId; }

    public LocalDateTime getRanAt() { return ranAt; }
    public void setRanAt(LocalDateTime ranAt) { this.ranAt = ranAt; }

    public boolean isDryRun() { return dryRun; }
    public void setDryRun(boolean dryRun) { this.dryRun = dryRun; }

    public int getSessionsScanned() { return sessionsScanned; }
    public void setSessionsScanned(int sessionsScanned) { this.sessionsScanned = sessionsScanned; }

    public int getPhotosDeleted() { return photosDeleted; }
    public void setPhotosDeleted(int photosDeleted) { this.photosDeleted = photosDeleted; }

    public int getRowsCleared() { return rowsCleared; }
    public void setRowsCleared(int rowsCleared) { this.rowsCleared = rowsCleared; }

    public int getStorageDeleted() { return storageDeleted; }
    public void setStorageDeleted(int storageDeleted) { this.storageDeleted = storageDeleted; }

    public int getErrors() { return errors; }
    public void setErrors(int errors) { this.errors = errors; }

    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }
}
