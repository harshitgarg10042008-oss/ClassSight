package com.classsight.service;

import com.classsight.entity.EmailOutbox;
import com.classsight.repository.EmailOutboxRepository;
import com.classsight.service.mail.EmailService;
import com.classsight.service.mail.EmailTemplateService;
import com.classsight.service.mail.MailTokenCipher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Transactional email outbox: enqueue is a plain DB write inside the caller's
 * transaction; a scheduled sender drains PENDING rows with exponential backoff.
 * Mail failures NEVER propagate to the request path — worst case the row ends FAILED.
 *
 * Secret handling: callers pass the raw single-use token separately; it is stored
 * AES-256-GCM-encrypted in secret_ciphertext and decrypted only in memory at send
 * time. It never appears in payload JSON or in logs.
 */
@Service
public class EmailOutboxService {

    private static final Logger logger = LoggerFactory.getLogger(EmailOutboxService.class);

    private final EmailOutboxRepository outboxRepository;
    private final EmailService emailService;
    private final EmailTemplateService templateService;
    private final MailTokenCipher tokenCipher;
    private final int batchSize;
    private final int maxAttempts;
    private final Duration retryBackoffBase;
    private final String actionBaseUrl;
    private final Clock clock;

    public EmailOutboxService(
            EmailOutboxRepository outboxRepository,
            EmailService emailService,
            EmailTemplateService templateService,
            MailTokenCipher tokenCipher,
            @Value("${app.mail.outbox-batch-size:20}") int batchSize,
            @Value("${app.mail.max-attempts:5}") int maxAttempts,
            @Value("${app.mail.retry-backoff-seconds:30}") long retryBackoffSeconds,
            @Value("${app.mail.action-base-url:http://localhost:3000}") String actionBaseUrl,
            Clock clock) {
        this.outboxRepository = outboxRepository;
        this.emailService = emailService;
        this.templateService = templateService;
        this.tokenCipher = tokenCipher;
        this.batchSize = Math.max(1, batchSize);
        this.maxAttempts = Math.max(1, maxAttempts);
        this.retryBackoffBase = Duration.ofSeconds(Math.max(1, retryBackoffSeconds));
        this.actionBaseUrl = actionBaseUrl == null ? "" : actionBaseUrl.replaceAll("/+$", "");
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Enqueue an email. payloadVars must contain ONLY non-secret template variables.
     * rawSecret (the single-use token) is encrypted into secret_ciphertext; pass null
     * for token-less emails. Convention: payload key "actionPath" (e.g. "/verify-email?token=")
     * is combined with actionBaseUrl + rawSecret to produce the {{actionUrl}} variable.
     */
    @Transactional
    public EmailOutbox enqueue(Long tenantId, String toAddress, String template,
                               Map<String, String> payloadVars, String rawSecret) {
        EmailOutbox row = new EmailOutbox();
        row.setTenantId(tenantId);
        row.setToAddress(toAddress);
        row.setTemplate(template);
        row.setPayload(payloadVars == null ? Map.of() : new HashMap<>(payloadVars));
        row.setSecretCiphertext(tokenCipher.encrypt(rawSecret));
        row.setChannel("EMAIL");
        row.setStatus(EmailOutbox.Status.PENDING);
        row.setAttempts(0);
        row.setNextAttemptAt(null);
        return outboxRepository.save(row);
    }

    @Transactional
    public EmailOutbox enqueueStub(Long tenantId, String channel, String destination, String template,
                                   Map<String, String> payloadVars) {
        if (!"SMS".equals(channel) && !"WHATSAPP".equals(channel)) {
            throw new IllegalArgumentException("Only SMS and WHATSAPP are supported stub channels");
        }
        EmailOutbox row = new EmailOutbox();
        row.setTenantId(tenantId);
        row.setToAddress(destination == null || destination.isBlank() ? "not-configured" : destination);
        row.setTemplate(template);
        row.setPayload(payloadVars == null ? Map.of() : new HashMap<>(payloadVars));
        row.setSecretCiphertext(null);
        row.setChannel(channel);
        row.setStatus(EmailOutbox.Status.STUB_NOT_SENT);
        row.setAttempts(0);
        return outboxRepository.save(row);
    }

    @Scheduled(
            fixedDelayString = "${app.mail.sender-interval-ms:15000}",
            initialDelayString = "${app.mail.sender-initial-delay-ms:10000}")
    public void processPending() {
        try {
            LocalDateTime now = nowUtc();
            List<EmailOutbox> pending = outboxRepository.findPending(now, PageRequest.of(0, batchSize));
            for (EmailOutbox row : pending) {
                try {
                    deliver(row, now);
                } catch (Exception e) {
                    handleFailure(row, e, now);
                }
            }
        } catch (Exception e) {
            // The sender must never take down the scheduler or leak into request paths.
            logger.warn("Email outbox sweep failed: {}", e.getClass().getSimpleName());
        }
    }

    private void deliver(EmailOutbox row, LocalDateTime now) {
        String secret = tokenCipher.decrypt(row.getSecretCiphertext());
        Map<String, String> vars = row.getPayload() == null
                ? new HashMap<>()
                : new HashMap<>(row.getPayload());

        String actionPath = vars.get("actionPath");
        if (actionPath != null && !actionPath.isBlank()) {
            StringBuilder url = new StringBuilder(actionBaseUrl).append(actionPath);
            if (secret != null) {
                url.append(secret);
            }
            vars.put("actionUrl", url.toString());
        } else {
            vars.putIfAbsent("actionUrl", "");
        }

        EmailTemplateService.RenderedEmail rendered = templateService.render(row.getTemplate(), vars);
        emailService.send(row.getToAddress(), rendered.subject(), rendered.textBody(), rendered.htmlBody());

        row.setStatus(EmailOutbox.Status.SENT);
        row.setSentAt(now);
        row.setLastError(null);
        outboxRepository.save(row);
        logger.debug("Email outbox row {} sent (template={})", row.getId(), row.getTemplate());
    }

    private void handleFailure(EmailOutbox row, Exception e, LocalDateTime now) {
        int attempts = (row.getAttempts() == null ? 0 : row.getAttempts()) + 1;
        row.setAttempts(attempts);
        row.setLastError(truncate(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), 1000));
        if (attempts >= maxAttempts) {
            row.setStatus(EmailOutbox.Status.FAILED);
            row.setNextAttemptAt(null);
            logger.warn("Email outbox row {} marked FAILED after {} attempts (template={})",
                    row.getId(), attempts, row.getTemplate());
        } else {
            row.setStatus(EmailOutbox.Status.PENDING);
            long backoffSeconds = retryBackoffBase.getSeconds() * (1L << Math.min(attempts - 1, 20));
            row.setNextAttemptAt(now.plusSeconds(backoffSeconds));
            logger.debug("Email outbox row {} attempt {} failed; next attempt at {}",
                    row.getId(), attempts, row.getNextAttemptAt());
        }
        outboxRepository.save(row);
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static String truncate(String val, int maxLen) {
        if (val == null) {
            return null;
        }
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }
}
