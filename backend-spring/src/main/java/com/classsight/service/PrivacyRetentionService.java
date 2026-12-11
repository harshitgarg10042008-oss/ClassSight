package com.classsight.service;

import com.classsight.entity.AttendanceSession;
import com.classsight.entity.PurgeReport;
import com.classsight.entity.Tenant;
import com.classsight.repository.AttendanceSessionRepository;
import com.classsight.repository.PurgeReportRepository;
import com.classsight.repository.TenantRepository;
import com.classsight.security.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * B3 retention: purges expired raw capture photos per tenant.
 *
 * For every ACTIVE tenant (run under TenantContext so tenant-scoped queries and
 * the Hibernate tenant filter apply), sessions older than the tenant's
 * retention window have their captured photo references cleared
 * (captured_photo_path + every entry of the captured_photo_paths list) and the
 * corresponding storage objects deleted. The attendance session and its
 * records are always kept — only retrievable raw imagery is removed.
 *
 * tenants.retention_days overrides the global privacy.retention-days default
 * (30). Runs are idempotent (a second run finds no photo references) and every
 * run — including dry runs — writes one purge_reports row per tenant.
 */
@Service
public class PrivacyRetentionService {

    private static final Logger logger = LoggerFactory.getLogger(PrivacyRetentionService.class);

    private final AttendanceSessionRepository sessionRepository;
    private final int defaultRetentionDays;
    private final StorageService storageService;
    private final Clock clock;
    private final ObjectMapper objectMapper;
    private TenantRepository tenantRepository;
    private PurgeReportRepository purgeReportRepository;
    private PlanService planService;

    public PrivacyRetentionService(
            AttendanceSessionRepository sessionRepository,
            @Value("${privacy.retention-days:30}") int retentionDays,
            StorageService storageService,
            Clock clock,
            ObjectMapper objectMapper) {
        this.sessionRepository = sessionRepository;
        this.defaultRetentionDays = retentionDays;
        this.storageService = storageService;
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    @Autowired(required = false)
    void setTenantRepository(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    @Autowired(required = false)
    void setPurgeReportRepository(PurgeReportRepository purgeReportRepository) {
        this.purgeReportRepository = purgeReportRepository;
    }

    @Autowired(required = false)
    void setPlanService(PlanService planService) {
        this.planService = planService;
    }

    /** Scheduled nightly sweep across all active tenants (real deletes). */
    @Scheduled(cron = "${privacy.retention-cron:0 0 3 * * *}")
    public void scheduledRetentionSweep() {
        try {
            runRetention(false);
        } catch (RuntimeException e) {
            logger.error("Scheduled retention sweep failed", e);
        }
    }

    /**
     * Runs the retention sweep. Without an active TenantContext iterates all
     * ACTIVE tenants under TenantContext.runWithTenant; with an active context
     * (admin endpoint) purges only the current tenant. Returns one PurgeReport
     * per tenant processed.
     */
    public List<PurgeReport> runRetention(boolean dryRun) {
        if (tenantRepository == null) {
            return List.of(runForCurrentTenant(dryRun, defaultRetentionDays));
        }
        if (TenantContext.isActive()) {
            Long tenantId = TenantContext.getCurrentTenantId();
            Integer override = tenantId != null
                    ? tenantRepository.findById(tenantId).map(Tenant::getRetentionDays).orElse(null)
                    : null;
            return List.of(runForCurrentTenant(dryRun, effectiveDays(tenantId, override)));
        }
        List<PurgeReport> reports = new ArrayList<>();
        for (Tenant tenant : tenantRepository.findByStatus(Tenant.TenantStatus.ACTIVE)) {
            try {
                reports.add(TenantContext.callWithTenant(tenant.getId(),
                        () -> runForCurrentTenant(dryRun, effectiveDays(tenant.getId(), tenant.getRetentionDays()))));
            } catch (RuntimeException e) {
                logger.error("Retention sweep failed for tenant {}", tenant.getId(), e);
                reports.add(failedReport(tenant.getId(), dryRun, e));
            }
        }
        return reports;
    }

    /** Backwards-compatible entry point used by the scheduled job/tests. */
    @Transactional
    public int deleteExpiredRawCaptures() {
        List<PurgeReport> reports = runRetention(false);
        return reports.stream().mapToInt(PurgeReport::getStorageDeleted).sum();
    }

    /** Per-tenant purge for the tenant bound in TenantContext. */
    @Transactional
    public PurgeReport runForCurrentTenant(boolean dryRun, int retentionDays) {
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        LocalDateTime cutoff = now.minusDays(retentionDays);
        Long tenantId = TenantContext.getCurrentTenantId();

        // Union of both photo-reference columns, deduped by identity (ids may be
        // unset in unit tests).
        List<AttendanceSession> sessions = new ArrayList<>();
        Set<AttendanceSession> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (AttendanceSession s : sessionRepository.findByCreatedAtBeforeAndCapturedPhotoPathIsNotNull(cutoff)) {
            if (seen.add(s)) sessions.add(s);
        }
        for (AttendanceSession s : sessionRepository.findByCreatedAtBeforeAndCapturedPhotoPathsIsNotNull(cutoff)) {
            if (seen.add(s)) sessions.add(s);
        }

        PurgeReport report = new PurgeReport();
        report.setTenantId(tenantId != null ? tenantId : 0L);
        report.setRanAt(now);
        report.setDryRun(dryRun);
        report.setSessionsScanned(sessions.size());

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("retentionDays", retentionDays);
        details.put("cutoff", cutoff.toString());
        List<String> clearedSessions = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        for (AttendanceSession session : sessions) {
            List<String> paths = capturePaths(session);
            if (paths.isEmpty()) {
                continue;
            }
            report.setPhotosDeleted(report.getPhotosDeleted() + paths.size());
            boolean sessionCleared = true;
            for (String path : paths) {
                try {
                    if (dryRun) {
                        // Count what exists without touching storage or the DB.
                        if (storageService.exists(path)) {
                            report.setStorageDeleted(report.getStorageDeleted() + 1);
                        }
                    } else {
                        if (storageService.exists(path)) {
                            storageService.delete(path);
                            report.setStorageDeleted(report.getStorageDeleted() + 1);
                        }
                    }
                } catch (IOException | RuntimeException e) {
                    sessionCleared = false;
                    report.setErrors(report.getErrors() + 1);
                    errors.add("session " + session.getId() + " path " + path + ": " + e.getMessage());
                    logger.warn("Retention: could not delete capture object for session {}", session.getId(), e);
                }
            }
            if (!dryRun) {
                // Keep the attendance decision; remove only retrievable raw imagery.
                session.setCapturedPhotoPath(null);
                session.setCapturedPhotoPaths(null);
                sessionRepository.save(session);
                report.setRowsCleared(report.getRowsCleared() + 1);
                clearedSessions.add(String.valueOf(session.getId()));
            } else if (sessionCleared) {
                clearedSessions.add(String.valueOf(session.getId()) + " (dry-run)");
            }
        }

        details.put("sessionsWithPhotos", clearedSessions);
        details.put("errors", errors);
        try {
            report.setDetails(objectMapper.writeValueAsString(details));
        } catch (Exception e) {
            report.setDetails("{}");
        }

        if (purgeReportRepository != null) {
            purgeReportRepository.save(report);
        }
        logger.info("Retention sweep tenant={} dryRun={} scanned={} photos={} storageDeleted={} rowsCleared={} errors={}",
                report.getTenantId(), dryRun, report.getSessionsScanned(), report.getPhotosDeleted(),
                report.getStorageDeleted(), report.getRowsCleared(), report.getErrors());
        return report;
    }

    /** All storage object keys referenced by a session's capture photo columns. */
    static List<String> capturePaths(AttendanceSession session) {
        Set<String> paths = new LinkedHashSet<>();
        if (session.getCapturedPhotoPath() != null && !session.getCapturedPhotoPath().isBlank()) {
            paths.add(session.getCapturedPhotoPath().trim());
        }
        String plural = session.getCapturedPhotoPaths();
        if (plural != null && !plural.isBlank()) {
            for (String line : plural.split("\\r?\\n")) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    paths.add(trimmed);
                }
            }
        }
        return new ArrayList<>(paths);
    }

    private int effectiveDays(Long tenantId, Integer tenantOverride) {
        Integer planLimit = planService == null ? null : planService.retentionDaysLimit(tenantId);
        int days = tenantOverride != null ? tenantOverride : planLimit != null ? planLimit : defaultRetentionDays;
        if (planLimit != null) days = Math.min(days, planLimit);
        return Math.max(days, 1);
    }

    private PurgeReport failedReport(Long tenantId, boolean dryRun, RuntimeException e) {
        PurgeReport report = new PurgeReport();
        report.setTenantId(tenantId != null ? tenantId : 0L);
        report.setRanAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        report.setDryRun(dryRun);
        report.setErrors(1);
        report.setDetails("{\"fatal\":\"" + String.valueOf(e.getMessage()).replace("\"", "'") + "\"}");
        if (purgeReportRepository != null) {
            try {
                purgeReportRepository.save(report);
            } catch (RuntimeException ignored) {
            }
        }
        return report;
    }

    public int retentionDays() {
        return defaultRetentionDays;
    }
}
