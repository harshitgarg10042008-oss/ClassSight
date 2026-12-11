package com.classsight.service;

import com.classsight.entity.Tenant;
import com.classsight.repository.TenantRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class NotificationScheduler {
    private static final Logger log = LoggerFactory.getLogger(NotificationScheduler.class);
    private final TenantRepository tenants;
    private final NotificationGenerationService generationService;

    public NotificationScheduler(TenantRepository tenants, NotificationGenerationService generationService) {
        this.tenants = tenants;
        this.generationService = generationService;
    }

    @Scheduled(cron = "${classsight.notifications.generator-cron:0 15 8 * * *}", zone = "UTC")
    public void generateDailyNotifications() {
        List<Tenant> activeTenants = tenants.findByStatus(Tenant.TenantStatus.ACTIVE);
        for (Tenant tenant : activeTenants) {
            try {
                generationService.generateForTenant(tenant.getId());
            } catch (Exception e) {
                log.warn("Notification generation failed for tenant {} ({})",
                        tenant.getId(), e.getClass().getSimpleName());
            }
        }
    }
}
