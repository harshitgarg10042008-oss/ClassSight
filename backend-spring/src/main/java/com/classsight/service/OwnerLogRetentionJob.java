package com.classsight.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Scheduled optional log retention sweep. By default every log type is set to
 * NULL (keep forever); rows are only deleted when the owner enables retention.
 */
@Component
public class OwnerLogRetentionJob {

    private static final Logger log = LoggerFactory.getLogger(OwnerLogRetentionJob.class);
    private final OwnerLogsService logs;

    public OwnerLogRetentionJob(OwnerLogsService logs) {
        this.logs = logs;
    }

    @Scheduled(cron = "${owner.logs.retention-cron:0 15 3 * * *}")
    public void run() {
        try {
            Map<String, Integer> deleted = logs.runRetentionSweep();
            if (!deleted.isEmpty()) {
                log.info("Owner log retention sweep completed: {}", deleted);
            }
        } catch (Exception e) {
            log.warn("Owner log retention sweep failed: {}", e.getMessage());
        }
    }
}
