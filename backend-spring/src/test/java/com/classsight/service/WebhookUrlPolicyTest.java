package com.classsight.service;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;

import static org.junit.jupiter.api.Assertions.*;

class WebhookUrlPolicyTest {

    @Test
    void developmentRequiresExactConfiguredHostAndHttpScheme() {
        WebhookUrlPolicy policy = new WebhookUrlPolicy("dev", "localhost,127.0.0.1");
        assertDoesNotThrow(() -> policy.validate("http://localhost:9000/events"));
        assertThrows(IllegalArgumentException.class, () -> policy.validate("http://example.test/events"));
        assertThrows(IllegalArgumentException.class, () -> policy.validate("file:///etc/passwd"));
        assertThrows(IllegalArgumentException.class, () -> policy.validate("http://user:pass@localhost/events"));
    }

    @Test
    void productionRejectsLoopbackAndPrivateDnsResults() {
        WebhookUrlPolicy policy = new WebhookUrlPolicy("prod", "");
        assertThrows(IllegalArgumentException.class, () -> policy.validate("http://127.0.0.1:8080/"));
        assertThrows(IllegalArgumentException.class, () -> policy.validate("http://localhost/"));
        assertTrue(WebhookUrlPolicy.isPublicAddress(address("8.8.8.8")));
        assertFalse(WebhookUrlPolicy.isPublicAddress(address("10.2.3.4")));
        assertFalse(WebhookUrlPolicy.isPublicAddress(address("169.254.169.254")));
        assertFalse(WebhookUrlPolicy.isPublicAddress(address("::1")));
    }

    private static InetAddress address(String value) {
        try {
            return InetAddress.getByName(value);
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }
}
