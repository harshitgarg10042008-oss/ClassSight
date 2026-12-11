package com.classsight.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WebhookDeliverySignatureTest {
    @Test
    void signatureUsesTimestampAndExactBodyBytes() {
        byte[] key = new byte[20];
        java.util.Arrays.fill(key, (byte) 0x0b);
        String signature = WebhookDeliveryService.signature(key, 1, "Hi There");
        assertEquals("7e2be3293e773b88f860c016eece700da2129824630d340e350a4a931c63f40f", signature);
        assertNotEquals(signature, WebhookDeliveryService.signature(key, 2, "Hi There"));
        assertNotEquals(signature, WebhookDeliveryService.signature(key, 1, "Hi There "));
    }
}
