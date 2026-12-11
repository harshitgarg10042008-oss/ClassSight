package com.classsight.service.mail;

/**
 * Outbound mail transport. Implementations must never log message bodies or tokens.
 */
public interface EmailService {

    void send(String toAddress, String subject, String textBody, String htmlBody);
}
