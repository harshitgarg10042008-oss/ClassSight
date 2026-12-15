package com.classsight.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Scheduled sweep for the owner trash: purges items whose 7-day soft-delete
 * window has elapsed. Each item is purged through the service's transactional
 * proxy (REQUIRES_NEW per item) so one failure cannot roll back the rest.
 */
@Component
public class OwnerTrashPurgeJob {

    private static final Logger log = LoggerFactory.getLogger(OwnerTrashPurgeJob.class);

    private final OwnerTrashService trash;

    public OwnerTrashPurgeJob(OwnerTrashService trash) {
        this.trash = trash;
    }

    @Scheduled(fixedDelayString = "${owner.trash.purge-interval-ms:3600000}",
            initialDelayString = "${owner.trash.purge-initial-delay-ms:120000}")
    public void run() {
        List<Long> due;
        try {
            due = trash.duePurgeIds();
        } catch (Exception e) {
            log.warn("Trash purge sweep could not list due items: {}", e.getMessage());
            return;
        }
        for (Long id : due) {
            try {
                trash.purgeOneDue(id);
            } catch (Exception e) {
                log.error("Trash purge failed for item {}: {}", id, e.getMessage());
            }
        }
    }
}
