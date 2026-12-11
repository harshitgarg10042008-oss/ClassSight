package com.classsight.service.mail;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

/**
 * SMTP implementation via JavaMailSender. NEVER logs bodies, subjects, or tokens —
 * only the template-independent envelope metadata at debug level on failure.
 */
@Service
public class SmtpEmailService implements EmailService {

    private static final Logger logger = LoggerFactory.getLogger(SmtpEmailService.class);

    private final JavaMailSender mailSender;
    private final String fromAddress;

    public SmtpEmailService(
            JavaMailSender mailSender,
            @Value("${mail.from:noreply@classsight.local}") String fromAddress) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
    }

    @Override
    public void send(String toAddress, String subject, String textBody, String htmlBody) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromAddress);
            helper.setTo(toAddress);
            helper.setSubject(subject);
            helper.setText(textBody, htmlBody);
            mailSender.send(message);
        } catch (Exception e) {
            // Do not include the exception message verbatim if it might embed content;
            // JavaMail exceptions only carry server responses, but keep it generic anyway.
            logger.warn("SMTP send failed for recipient ending '{}': {}", maskAddress(toAddress), e.getClass().getSimpleName());
            throw new IllegalStateException("SMTP send failed", e);
        }
    }

    private static String maskAddress(String address) {
        if (address == null || address.isBlank()) {
            return "unknown";
        }
        int at = address.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return address.charAt(0) + "***" + address.substring(at);
    }
}
