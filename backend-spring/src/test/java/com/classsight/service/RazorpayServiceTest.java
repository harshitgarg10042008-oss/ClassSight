package com.classsight.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class RazorpayServiceTest {

    private RazorpayService serviceWith(String keyId, String secret, String webhook, boolean live) {
        RazorpayService s = new RazorpayService();
        ReflectionTestUtils.setField(s, "keyId", keyId);
        ReflectionTestUtils.setField(s, "keySecret", secret);
        ReflectionTestUtils.setField(s, "webhookSecret", webhook);
        ReflectionTestUtils.setField(s, "liveEnabled", live);
        return s;
    }

    @Test
    void blankKeysMeanNotConfigured() {
        RazorpayService s = serviceWith("", "", "", false);
        assertFalse(s.isConfigured());
        assertFalse(s.isWebhookConfigured());
    }

    @Test
    void liveKeysAreRefusedUnlessFlagSet() {
        RazorpayService refused = serviceWith("rzp_live_abc", "sec", "wh", false);
        assertFalse(refused.isConfigured());
        RazorpayService allowed = serviceWith("rzp_live_abc", "sec", "wh", true);
        assertTrue(allowed.isConfigured());
        RazorpayService test = serviceWith("rzp_test_abc", "sec", "wh", false);
        assertTrue(test.isConfigured());
    }

    @Test
    void paymentSignatureVerification() {
        RazorpayService s = serviceWith("rzp_test_k", "secret123", "", false);
        String orderId = "order_Test123";
        String paymentId = "pay_Test456";
        String signature = RazorpayService.hmacHex("secret123", orderId + "|" + paymentId);
        assertTrue(s.verifyPaymentSignature(orderId, paymentId, signature));
        assertFalse(s.verifyPaymentSignature(orderId, paymentId, signature + "0"));
        assertFalse(s.verifyPaymentSignature(orderId, "pay_Other", signature));
        assertFalse(s.verifyPaymentSignature(null, paymentId, signature));
    }

    @Test
    void webhookSignatureVerification() {
        RazorpayService s = serviceWith("rzp_test_k", "sec", "whsec", false);
        String body = "{\"event\":\"payment.captured\"}";
        String sig = RazorpayService.hmacHex("whsec", body);
        assertTrue(s.verifyWebhookSignature(body, sig));
        assertFalse(s.verifyWebhookSignature(body + " ", sig));
        assertFalse(s.verifyWebhookSignature(body, "deadbeef"));
    }

    @Test
    void orderIdExtractionFromWebhookPayload() {
        String body = "{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"order_id\":\"order_ABC\",\"id\":\"pay_X\"}}}}";
        assertEquals("order_ABC", RazorpayService.orderIdFromWebhook(body));
        assertEquals(null, RazorpayService.orderIdFromWebhook("{\"event\":\"x\"}"));
        assertEquals(null, RazorpayService.orderIdFromWebhook("not json"));
    }
}
