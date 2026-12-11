package com.classsight.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Component
public class ProdConfigValidator implements InitializingBean {

    private static final String DEFAULT_JWT_SECRET = "your_jwt_secret_here_change_in_production";
    private static final String DEFAULT_DB_PASSWORD = "classsight_password";
    private static final String DEFAULT_MINIO_SECRET = "minioadmin";
    private static final String DEFAULT_RABBIT_PASSWORD = "classsight_rabbit_password";

    private final Environment environment;

    public ProdConfigValidator(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        validate();
    }

    public void validate() {
        if (environment == null || !environment.acceptsProfiles(Profiles.of("prod"))) {
            return;
        }

        List<String> errors = new ArrayList<>();

        String jwtSecret = environment.getProperty("jwt.secret", "");
        if (jwtSecret.isBlank()
                || DEFAULT_JWT_SECRET.equals(jwtSecret)
                || jwtSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            errors.add("jwt.secret (JWT_SECRET) must be non-default and at least 32 bytes in prod");
        }

        String dbPassword = environment.getProperty("spring.datasource.password", "");
        if (dbPassword.isBlank() || DEFAULT_DB_PASSWORD.equals(dbPassword)) {
            errors.add("spring.datasource.password (POSTGRES_PASSWORD) must not be blank or the dev default in prod");
        }

        String minioSecret = environment.getProperty("attendance.capture.minio.secret-key", "");
        if (minioSecret.isBlank() || DEFAULT_MINIO_SECRET.equals(minioSecret)) {
            errors.add("attendance.capture.minio.secret-key (MINIO_SECRET_KEY) must not be blank or 'minioadmin' in prod");
        }

        String rabbitPassword = environment.getProperty("spring.rabbitmq.password", "");
        if (rabbitPassword.isBlank() || DEFAULT_RABBIT_PASSWORD.equals(rabbitPassword)) {
            errors.add("spring.rabbitmq.password (RABBITMQ_PASSWORD) must not be blank or the dev default in prod");
        }

        boolean cookieSecure = Boolean.parseBoolean(environment.getProperty("auth.cookie.secure", "true"));
        if (!cookieSecure) {
            errors.add("auth.cookie.secure (COOKIE_SECURE) must be true in prod");
        }

        String corsOrigins = environment.getProperty("app.cors.allowed-origins", "");
        List<String> origins = Arrays.stream(corsOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        if (origins.isEmpty() || origins.stream().anyMatch(ProdConfigValidator::isWildcardAll)) {
            errors.add("app.cors.allowed-origins (CORS_ALLOWED_ORIGINS) must be configured and must not allow '*' in prod");
        }

        // B1c: outbound mail must be a real provider in prod — never Mailpit/localhost and
        // never a placeholder sender address.
        String mailHost = environment.getProperty("spring.mail.host", "").trim().toLowerCase();
        if (mailHost.isEmpty()
                || "mailpit".equals(mailHost)
                || "localhost".equals(mailHost)
                || "127.0.0.1".equals(mailHost)
                || "::1".equals(mailHost)) {
            errors.add("spring.mail.host (MAIL_HOST) must be a real SMTP host in prod (mailpit/localhost/blank refused)");
        }

        String mailFrom = environment.getProperty("mail.from", "").toLowerCase();
        if (mailFrom.contains("classsight.local") || mailFrom.contains("example")) {
            errors.add("mail.from (MAIL_FROM) must be a real sender address in prod (placeholder domains refused)");
        }

        String mailTokenKey = environment.getProperty("app.mail.token-encryption-key", "");
        if (mailTokenKey.isBlank()
                || "dev-only-insecure-mail-token-key".equals(mailTokenKey)) {
            errors.add("app.mail.token-encryption-key (MAIL_TOKEN_ENCRYPTION_KEY) must be set to a non-default secret in prod");
        }

        // B3: face-embedding envelope encryption must use real master keys in prod —
        // never blank, never the publicly known dev key id/value.
        String masterKeys = environment.getProperty("encryption.master-keys", "");
        if (com.classsight.service.crypto.EncryptionKeyService.isDevKeySpec(masterKeys)) {
            errors.add("encryption.master-keys (ENCRYPTION_MASTER_KEYS) must be set to real "
                    + "\"kid:base64key\" AES-256 keys in prod; the dev default key is refused");
        } else {
            try {
                com.classsight.service.crypto.EncryptionKeyService.parseForValidation(masterKeys);
            } catch (IllegalStateException e) {
                errors.add("encryption.master-keys (ENCRYPTION_MASTER_KEYS) is invalid: " + e.getMessage());
            }
        }

        if (!errors.isEmpty()) {
            throw new IllegalStateException("Production configuration validation failed: " + String.join("; ", errors));
        }
    }

    private static boolean isWildcardAll(String origin) {
        return "*".equals(origin)
                || "http://*".equalsIgnoreCase(origin)
                || "https://*".equalsIgnoreCase(origin);
    }
}
