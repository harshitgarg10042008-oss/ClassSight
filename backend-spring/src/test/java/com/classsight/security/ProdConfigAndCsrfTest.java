package com.classsight.security;

import com.classsight.config.ProdConfigValidator;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProdConfigAndCsrfTest {

    @Configuration
    @Import(ProdConfigValidator.class)
    static class ProdValidatorBootConfig {}

    private Throwable rootFailure(String... args) {
        String[] fullArgs = new String[args.length + 1];
        fullArgs[0] = "--spring.main.banner-mode=off";
        for (int i = 0; i < args.length; i++) {
            fullArgs[i + 1] = "--" + args[i];
        }
        try (ConfigurableApplicationContext ctx = new SpringApplicationBuilder(ProdValidatorBootConfig.class)
                .web(WebApplicationType.NONE)
                .profiles("prod")
                .run(fullArgs)) {
            fail("Expected prod startup validation failure, but context started with "
                    + String.join(", ", args));
            return null;
        } catch (Exception ex) {
            Throwable cur = ex;
            while (cur.getCause() != null && cur.getCause() != cur) {
                cur = cur.getCause();
            }
            return cur;
        }
    }

    @Test
    void prodProfileWithDefaultsFailsFastWithClearMessages() {
        Throwable err = rootFailure();
        assertInstanceOf(IllegalStateException.class, err);
        String msg = err.getMessage();
        assertTrue(msg.contains("JWT_SECRET"), "Expected JWT_SECRET message, got: " + msg);
        assertTrue(msg.contains("POSTGRES_PASSWORD"), "Expected POSTGRES_PASSWORD message, got: " + msg);
        assertTrue(msg.contains("MINIO_SECRET_KEY"), "Expected MINIO_SECRET_KEY message, got: " + msg);
        assertTrue(msg.contains("RABBITMQ_PASSWORD"), "Expected RABBITMQ_PASSWORD message, got: " + msg);
        assertTrue(msg.contains("CORS_ALLOWED_ORIGINS"), "Expected CORS_ALLOWED_ORIGINS message, got: " + msg);
    }

    @Test
    void prodProfileRejectsShortSecretInsecureCookieWildcardCorsAndDevPasswords() {
        Throwable err = rootFailure(
                "jwt.secret=too-short-secret",
                "spring.datasource.password=classsight_password",
                "attendance.capture.minio.secret-key=minioadmin",
                "spring.rabbitmq.password=classsight_rabbit_password",
                "auth.cookie.secure=false",
                "app.cors.allowed-origins=*"
        );
        assertInstanceOf(IllegalStateException.class, err);
        String msg = err.getMessage();
        assertTrue(msg.contains("32 bytes"), msg);
        assertTrue(msg.contains("POSTGRES_PASSWORD"), msg);
        assertTrue(msg.contains("MINIO_SECRET_KEY"), msg);
        assertTrue(msg.contains("RABBITMQ_PASSWORD"), msg);
        assertTrue(msg.contains("COOKIE_SECURE"), msg);
        assertTrue(msg.contains("CORS_ALLOWED_ORIGINS"), msg);
    }

    @Test
    void prodGuardMatrixRejectsEachRequiredViolationIndependently() {
        List<String> baseline = new ArrayList<>(List.of(
                "jwt.secret=prod-strong-jwt-secret-key-at-least-32-bytes-long",
                "spring.datasource.password=strong-prod-db-pass-9876",
                "attendance.capture.minio.secret-key=strong-prod-minio-key-9876",
                "spring.rabbitmq.password=strong-prod-rabbit-pass-9876",
                "auth.cookie.secure=true",
                "app.cors.allowed-origins=https://localhost",
                "spring.mail.host=smtp.provider.invalid",
                "mail.from=noreply@mail.provider.invalid",
                "app.mail.token-encryption-key=prod-strong-mail-token-key-32bytes!!",
                "encryption.master-keys=prodk1:" + java.util.Base64.getEncoder()
                        .encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8))
        ));
        List<GuardCase> cases = List.of(
                new GuardCase("jwt.secret=short", "JWT_SECRET"),
                new GuardCase("spring.datasource.password=classsight_password", "POSTGRES_PASSWORD"),
                new GuardCase("auth.cookie.secure=false", "COOKIE_SECURE"),
                new GuardCase("app.cors.allowed-origins=*", "CORS_ALLOWED_ORIGINS"),
                new GuardCase("encryption.master-keys=dev:AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=", "ENCRYPTION_MASTER_KEYS"),
                new GuardCase("spring.mail.host=mailpit", "MAIL_HOST")
        );

        for (GuardCase guardCase : cases) {
            List<String> args = new ArrayList<>(baseline);
            String propertyName = guardCase.invalidProperty().substring(
                    0, guardCase.invalidProperty().indexOf('='));
            args.removeIf(arg -> arg.startsWith(propertyName + "="));
            args.add(guardCase.invalidProperty());
            Throwable err = rootFailure(args.toArray(String[]::new));
            assertInstanceOf(IllegalStateException.class, err, guardCase.invalidProperty());
            assertTrue(err.getMessage().contains(guardCase.expectedMessage()),
                    guardCase.invalidProperty() + " did not report " + guardCase.expectedMessage() + ": " + err.getMessage());
        }
    }

    private record GuardCase(String invalidProperty, String expectedMessage) {}

    @Test
    void prodProfileWithStrongValuesStartsCleanly() {
        try (ConfigurableApplicationContext ctx = new SpringApplicationBuilder(ProdValidatorBootConfig.class)
                .web(WebApplicationType.NONE)
                .profiles("prod")
                .run(
                        "--spring.main.banner-mode=off",
                        "--jwt.secret=prod-strong-jwt-secret-key-at-least-32-bytes-long",
                        "--spring.datasource.password=strong-prod-db-pass-9876",
                        "--attendance.capture.minio.secret-key=strong-prod-minio-key-9876",
                        "--spring.rabbitmq.password=strong-prod-rabbit-pass-9876",
                        "--auth.cookie.secure=true",
                        "--app.cors.allowed-origins=https://app.classsight.example",
                        "--spring.mail.host=smtp.provider.example.org",
                        "--mail.from=noreply@mail.provider.io",
                        "--app.mail.token-encryption-key=prod-strong-mail-token-key-32bytes!!",
                        "--encryption.master-keys=prodk1:" + java.util.Base64.getEncoder()
                                .encodeToString("0123456789abcdef0123456789abcdef".getBytes(java.nio.charset.StandardCharsets.UTF_8))
                )) {
            assertTrue(ctx.isActive());
            assertNotNull(ctx.getBean(ProdConfigValidator.class));
        }
    }

    @Test
    void prodProfileRefusesMissingOrDevEncryptionMasterKeys() {
        // All other prod values strong; encryption.master-keys left at the
        // application.yml dev default -> must be refused.
        Throwable err = rootFailure(
                "jwt.secret=prod-strong-jwt-secret-key-at-least-32-bytes-long",
                "spring.datasource.password=strong-prod-db-pass-9876",
                "attendance.capture.minio.secret-key=strong-prod-minio-key-9876",
                "spring.rabbitmq.password=strong-prod-rabbit-pass-9876",
                "auth.cookie.secure=true",
                "app.cors.allowed-origins=https://app.classsight.example",
                "spring.mail.host=smtp.provider.example.org",
                "mail.from=noreply@mail.provider.io",
                "app.mail.token-encryption-key=prod-strong-mail-token-key-32bytes!!"
        );
        assertInstanceOf(IllegalStateException.class, err);
        assertTrue(err.getMessage().contains("ENCRYPTION_MASTER_KEYS"), err.getMessage());

        // Explicit dev key id with different material is still refused.
        String devKid = "--encryption.master-keys=dev:"
                + java.util.Base64.getEncoder().encodeToString(
                        "abcdefghijklmnopqrstuvwxyzABCDEF".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Throwable err2 = rootFailure(
                "jwt.secret=prod-strong-jwt-secret-key-at-least-32-bytes-long",
                "spring.datasource.password=strong-prod-db-pass-9876",
                "attendance.capture.minio.secret-key=strong-prod-minio-key-9876",
                "spring.rabbitmq.password=strong-prod-rabbit-pass-9876",
                "auth.cookie.secure=true",
                "app.cors.allowed-origins=https://app.classsight.example",
                "spring.mail.host=smtp.provider.example.org",
                "mail.from=noreply@mail.provider.io",
                "app.mail.token-encryption-key=prod-strong-mail-token-key-32bytes!!",
                devKid
        );
        assertInstanceOf(IllegalStateException.class, err2);
        assertTrue(err2.getMessage().contains("ENCRYPTION_MASTER_KEYS"), err2.getMessage());
    }

    @Test
    void devProfileAllowsWorkingDefaults() {
        try (ConfigurableApplicationContext ctx = new SpringApplicationBuilder(ProdValidatorBootConfig.class)
                .web(WebApplicationType.NONE)
                .run("--spring.main.banner-mode=off")) {
            assertTrue(ctx.isActive());
        }
    }

    @Test
    void csrfPostureFilterBlocksCrossSiteSimpleRequestsAndAllowsValidRequests() throws Exception {
        CsrfPostureFilter filter = new CsrfPostureFilter();

        // Simple POST form-urlencoded -> 403
        MockHttpServletRequest formReq = new MockHttpServletRequest("POST", "/auth/logout");
        formReq.setContentType("application/x-www-form-urlencoded");
        formReq.setCookies(new Cookie("cs_access", "cookie-val"));
        MockHttpServletResponse formRes = new MockHttpServletResponse();
        FilterChain blockedChain = mock(FilterChain.class);
        filter.doFilter(formReq, formRes, blockedChain);
        assertEquals(403, formRes.getStatus());
        assertTrue(formRes.getContentAsString().contains("CSRF_REJECTED"));
        verifyNoInteractions(blockedChain);

        // Simple POST multipart/form-data without custom header/CSRF -> 403
        MockHttpServletRequest multipartReq = new MockHttpServletRequest("POST", "/capture");
        multipartReq.setContentType("multipart/form-data; boundary=abc");
        MockHttpServletResponse multipartRes = new MockHttpServletResponse();
        filter.doFilter(multipartReq, multipartRes, blockedChain);
        assertEquals(403, multipartRes.getStatus());

        // Simple POST text/plain -> 403
        MockHttpServletRequest textReq = new MockHttpServletRequest("POST", "/api/disputes/1/resolve");
        textReq.setContentType("text/plain");
        MockHttpServletResponse textRes = new MockHttpServletResponse();
        filter.doFilter(textReq, textRes, blockedChain);
        assertEquals(403, textRes.getStatus());

        // Mismatched X-XSRF-TOKEN -> 403
        MockHttpServletRequest badCsrfReq = new MockHttpServletRequest("POST", "/capture");
        badCsrfReq.setContentType("multipart/form-data; boundary=abc");
        badCsrfReq.setCookies(new Cookie("XSRF-TOKEN", "expected-token"));
        badCsrfReq.addHeader("X-XSRF-TOKEN", "wrong-token");
        MockHttpServletResponse badCsrfRes = new MockHttpServletResponse();
        filter.doFilter(badCsrfReq, badCsrfRes, blockedChain);
        assertEquals(403, badCsrfRes.getStatus());

        // Allowed: JSON Content-Type
        FilterChain passChain = mock(FilterChain.class);
        MockHttpServletRequest jsonReq = new MockHttpServletRequest("POST", "/auth/login");
        jsonReq.setContentType("application/json");
        filter.doFilter(jsonReq, new MockHttpServletResponse(), passChain);

        // Allowed: X-Requested-With custom header
        MockHttpServletRequest xrwReq = new MockHttpServletRequest("POST", "/auth/refresh");
        xrwReq.addHeader("X-Requested-With", "XMLHttpRequest");
        filter.doFilter(xrwReq, new MockHttpServletResponse(), passChain);

        // Allowed: Matching XSRF-TOKEN cookie and X-XSRF-TOKEN header
        MockHttpServletRequest xsrfReq = new MockHttpServletRequest("POST", "/capture");
        xsrfReq.setContentType("multipart/form-data; boundary=abc");
        xsrfReq.setCookies(new Cookie("XSRF-TOKEN", "tok-123"));
        xsrfReq.addHeader("X-XSRF-TOKEN", "tok-123");
        filter.doFilter(xsrfReq, new MockHttpServletResponse(), passChain);

        // Allowed: Authorization Bearer
        MockHttpServletRequest bearerReq = new MockHttpServletRequest("DELETE", "/admin/rooms/1");
        bearerReq.addHeader("Authorization", "Bearer jwt-token");
        filter.doFilter(bearerReq, new MockHttpServletResponse(), passChain);

        // Allowed: GET
        MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/auth/me");
        filter.doFilter(getReq, new MockHttpServletResponse(), passChain);

        verify(passChain, times(5)).doFilter(any(), any());
    }
}
