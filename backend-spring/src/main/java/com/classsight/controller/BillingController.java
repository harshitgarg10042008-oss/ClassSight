package com.classsight.controller;

import com.classsight.entity.Invoice;
import com.classsight.entity.Subscription;
import com.classsight.entity.User;
import com.classsight.repository.UserRepository;
import com.classsight.service.BillingService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** Tenant billing status, pause-a-month and invoice list. */
@RestController
@RequestMapping("/api/billing")
public class BillingController {

    private final BillingService billing;
    private final UserRepository userRepo;

    public BillingController(BillingService billing, UserRepository userRepo) {
        this.billing = billing;
        this.userRepo = userRepo;
    }

    private User actor(UserDetails details) {
        return userRepo.findByUsername(details.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));
    }

    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> status() {
        return ResponseEntity.ok(billing.billingStatus());
    }

    @PostMapping("/pause")
    public ResponseEntity<Subscription> pause(@AuthenticationPrincipal UserDetails details) {
        return ResponseEntity.ok(billing.pause(actor(details)));
    }

    @GetMapping("/invoices")
    public ResponseEntity<List<Invoice>> invoices() {
        return ResponseEntity.ok(billing.listInvoices());
    }
}
