package com.classsight.service;

import com.classsight.entity.AttendanceSession;
import com.classsight.entity.Tenant;
import com.classsight.repository.AttendanceSessionRepository;
import com.classsight.repository.TenantRepository;
import com.classsight.security.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class PrivacyRetentionService {
    private final AttendanceSessionRepository sessionRepository;
    private final int retentionDays;
    private final StorageService storageService;
    private TenantRepository tenantRepository;

    public PrivacyRetentionService(
            AttendanceSessionRepository sessionRepository,
            @Value("${privacy.retention-days:30}") int retentionDays,
            StorageService storageService) {
        this.sessionRepository = sessionRepository;
        this.retentionDays = retentionDays;
        this.storageService = storageService;
    }

    @Autowired(required = false)
    void setTenantRepository(TenantRepository tenantRepository) {
        this.tenantRepository = tenantRepository;
    }

    @Scheduled(cron = "${privacy.retention-cron:0 0 3 * * *}")
    @Transactional
    public int deleteExpiredRawCaptures() {
        if (tenantRepository != null && !TenantContext.isActive()) {
            int total = 0;
            for (Tenant tenant : tenantRepository.findByStatus(Tenant.TenantStatus.ACTIVE)) {
                total += TenantContext.callWithTenant(tenant.getId(), this::deleteExpiredRawCapturesInCurrentTenant);
            }
            return total;
        }
        return deleteExpiredRawCapturesInCurrentTenant();
    }

    private int deleteExpiredRawCapturesInCurrentTenant() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(retentionDays);
        List<AttendanceSession> sessions = sessionRepository
                .findByCreatedAtBeforeAndCapturedPhotoPathIsNotNull(cutoff);
        int deleted = 0;
        for (AttendanceSession session : sessions) {
            String rawPath = session.getCapturedPhotoPath();
            try {
                if (rawPath != null && storageService.exists(rawPath)) {
                    storageService.delete(rawPath);
                    deleted++;
                }
                // Keep the attendance session and records, but remove the retrievable raw path.
                session.setCapturedPhotoPath(null);
                sessionRepository.save(session);
            } catch (IOException | RuntimeException ignored) {
                // A missing or invalid path must not delete the attendance decision.
            }
        }
        return deleted;
    }

    public int retentionDays() {
        return retentionDays;
    }
}
