package com.classsight.service;

import com.classsight.repository.EmailOutboxRepository;
import com.classsight.repository.EmailVerificationTokenRepository;
import com.classsight.repository.PasswordResetTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Daily cleanup: deletes expired/used email verification + password reset tokens
 * older than the configured retention, plus SENT (and long-failed) outbox rows.
 * Payload/secret ciphertext is removed with the row; nothing else is touched.
 */
@Component
public class EmailCleanupJob {

    private static final Logger logger = LoggerFactory.getLogger(EmailCleanupJob.class);

    private final EmailVerificationTokenRepository verificationTokenRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final EmailOutboxRepository outboxRepository;
    private final int tokenRetentionDays;
    private final int outboxRetentionDays;
    private final Clock clock;

    public EmailCleanupJob(
            EmailVerificationTokenRepository verificationTokenRepository,
            PasswordResetTokenRepository resetTokenRepository,
            EmailOutboxRepository outboxRepository,
            @Value("${app.mail.token-retention-days:7}") int tokenRetentionDays,
            @Value("${app.mail.outbox-retention-days:30}") int outboxRetentionDays,
            Clock clock) {
        this.verificationTokenRepository = verificationTokenRepository;
        this.resetTokenRepository = resetTokenRepository;
        this.outboxRepository = outboxRepository;
        this.tokenRetentionDays = Math.max(1, tokenRetentionDays);
        this.outboxRetentionDays = Math.max(1, outboxRetentionDays);
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Scheduled(cron = "${app.mail.cleanup-cron:0 30 3 * * *}")
    @Transactional
    public void cleanup() {
        try {
            LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
            LocalDateTime tokenCutoff = now.minusDays(tokenRetentionDays);
            LocalDateTime outboxCutoff = now.minusDays(outboxRetentionDays);
            LocalDateTime failedCutoff = now.minusDays(Math.max(outboxRetentionDays, tokenRetentionDays));

            int verificationDeleted = verificationTokenRepository.deleteExpiredOrUsedOlderThan(tokenCutoff, now);
            int resetDeleted = resetTokenRepository.deleteExpiredOrUsedOlderThan(tokenCutoff, now);
            int sentDeleted = outboxRepository.deleteSentOlderThan(outboxCutoff);
            int failedDeleted = outboxRepository.deleteFailedOlderThan(failedCutoff);

            if (verificationDeleted + resetDeleted + sentDeleted + failedDeleted > 0) {
                logger.info("Email cleanup removed {} verification tokens, {} reset tokens, {} sent outbox rows, {} failed outbox rows",
                        verificationDeleted, resetDeleted, sentDeleted, failedDeleted);
            }
        } catch (Exception e) {
            logger.warn("Email cleanup job failed: {}", e.getClass().getSimpleName());
        }
    }
}
