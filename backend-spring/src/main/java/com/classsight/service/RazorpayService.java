package com.classsight.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Razorpay TEST-mode gateway client. Card/UPI data never touches this app —
 * the browser talks to Razorpay's hosted Checkout and we only verify
 * signatures server-side. Live keys are refused unless LIVE_ENABLED=true.
 */
@Component
public class RazorpayService {

    private static final String API_BASE = "https://api.razorpay.com/v1";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Value("${razorpay.key-id:}")
    private String keyId;
    @Value("${razorpay.key-secret:}")
    private String keySecret;
    @Value("${razorpay.webhook-secret:}")
    private String webhookSecret;
    @Value("${razorpay.live-enabled:false}")
    private boolean liveEnabled;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();

    public boolean isConfigured() {
        return nonBlank(keyId) && nonBlank(keySecret) && allowedMode();
    }

    public boolean isWebhookConfigured() {
        return isConfigured() && nonBlank(webhookSecret);
    }

    public String keyIdForClient() {
        return isConfigured() ? keyId : null;
    }

    private boolean allowedMode() {
        // Test keys always allowed; live keys only behind the explicit flag.
        return !keyId.trim().startsWith("rzp_live_") || liveEnabled;
    }

    private static boolean nonBlank(String v) {
        return v != null && !v.isBlank();
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Online payment is not set up yet");
        }
    }

    /** Create a Razorpay order. amountPaise is computed server-side only. */
    public Map<String, Object> createOrder(long amountPaise, String receipt, Map<String, String> notes) {
        requireConfigured();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", amountPaise);
        body.put("currency", "INR");
        body.put("receipt", receipt);
        if (notes != null && !notes.isEmpty()) body.put("notes", notes);
        try {
            String payload = MAPPER.writeValueAsString(body);
            String auth = Base64.getEncoder().encodeToString(
                    (keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder(URI.create(API_BASE + "/orders"))
                    .timeout(Duration.ofSeconds(20))
                    .header("Authorization", "Basic " + auth)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            HttpResponse<String> res = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Payment provider rejected the order (" + res.statusCode() + ")");
            }
            return MAPPER.readValue(res.body(), Map.class);
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Could not reach the payment provider");
        }
    }

    /** Razorpay checkout signature: HMAC_SHA256(order_id + "|" + payment_id, secret). */
    public boolean verifyPaymentSignature(String orderId, String paymentId, String signature) {
        if (!nonBlank(orderId) || !nonBlank(paymentId) || !nonBlank(signature)) return false;
        String expected = hmacHex(keySecret, orderId + "|" + paymentId);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signature.trim().getBytes(StandardCharsets.UTF_8));
    }

    /** Webhook signature: HMAC_SHA256(raw body, webhook secret) hex. */
    public boolean verifyWebhookSignature(String rawBody, String signatureHeader) {
        if (!nonBlank(webhookSecret) || !nonBlank(signatureHeader) || rawBody == null) return false;
        String expected = hmacHex(webhookSecret, rawBody);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signatureHeader.trim().getBytes(StandardCharsets.UTF_8));
    }

    /** Extract razorpay_order_id from a webhook payload (payment.* entities). */
    public static String orderIdFromWebhook(String rawBody) {
        try {
            JsonNode root = MAPPER.readTree(rawBody);
            JsonNode entity = root.path("payload").path("payment").path("entity");
            if (entity.isMissingNode()) {
                entity = root.path("payload").path("order").path("entity");
            }
            String id = entity.path("order_id").asText("");
            if (id.isEmpty()) id = entity.path("id").asText("");
            return id.isEmpty() ? null : id;
        } catch (Exception e) {
            return null;
        }
    }

    public static String hmacHex(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC unavailable", e);
        }
    }
}
