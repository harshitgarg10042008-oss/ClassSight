package com.classsight.controller;

import com.classsight.entity.Payment;
import com.classsight.entity.User;
import com.classsight.repository.UserRepository;
import com.classsight.service.RazorpayBillingService;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Razorpay test-mode checkout, verification and webhook. */
@RestController
@RequestMapping("/api/billing")
public class RazorpayController {

    private final RazorpayBillingService billing;
    private final UserRepository userRepo;

    public RazorpayController(RazorpayBillingService billing, UserRepository userRepo) {
        this.billing = billing;
        this.userRepo = userRepo;
    }

    private User actor(UserDetails details) {
        return userRepo.findByUsername(details.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));
    }

    @GetMapping("/payments/status")
    public ResponseEntity<Map<String, Object>> status() {
        return ResponseEntity.ok(Map.of("onlinePaymentsEnabled", billing.onlinePaymentsEnabled()));
    }

    @PostMapping("/checkout")
    public ResponseEntity<Map<String, Object>> checkout(
            @AuthenticationPrincipal UserDetails details,
            @RequestBody Map<String, Object> request) {
        String planKey = String.valueOf(request.getOrDefault("planKey", "essential"));
        int months = request.get("months") instanceof Number n ? n.intValue() : 1;
        return ResponseEntity.ok(billing.checkout(actor(details), planKey, months));
    }

    @PostMapping("/verify")
    public ResponseEntity<Map<String, Object>> verify(
            @AuthenticationPrincipal UserDetails details,
            @RequestBody Map<String, Object> request) {
        Object pid = request.get("paymentId");
        if (!(pid instanceof Number)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "paymentId required");
        }
        return ResponseEntity.ok(billing.verify(actor(details),
                ((Number) pid).longValue(),
                String.valueOf(request.getOrDefault("razorpay_order_id", "")),
                String.valueOf(request.getOrDefault("razorpay_payment_id", "")),
                String.valueOf(request.getOrDefault("razorpay_signature", ""))));
    }

    @PostMapping("/payments")
    public ResponseEntity<List<Payment>> payments(@AuthenticationPrincipal UserDetails details) {
        User actor = actor(details);
        return ResponseEntity.ok(billing.listPayments(actor.getTenantId()));
    }

    /** Server-to-server webhook. Public path; authenticity = signature only. */
    @PostMapping("/webhook")
    public ResponseEntity<Map<String, String>> webhook(
            @RequestBody String rawBody,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature) {
        billing.handleWebhook(rawBody, signature);
        return ResponseEntity.ok(Map.of("status", "ok"));
    }
}
