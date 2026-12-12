package com.classsight.controller;

import com.classsight.entity.Invoice;
import com.classsight.service.BillingService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;

/** Owner-only manual billing: generate invoices and mark them paid. No gateway. */
@RestController
@RequestMapping("/owner")
public class OwnerBillingController {

    private final BillingService billing;

    public OwnerBillingController(BillingService billing) {
        this.billing = billing;
    }

    @GetMapping("/tenants/{tenantId}/invoices")
    public ResponseEntity<List<Invoice>> list(@PathVariable Long tenantId) {
        return ResponseEntity.ok(billing.listForTenant(tenantId));
    }

    @PostMapping("/tenants/{tenantId}/invoices")
    public ResponseEntity<Invoice> generate(@PathVariable Long tenantId,
                                            @RequestParam YearMonth month) {
        return ResponseEntity.ok(billing.generateInvoice(tenantId, month));
    }

    @PostMapping("/invoices/{invoiceId}/mark-paid")
    public ResponseEntity<Invoice> markPaid(@PathVariable Long invoiceId, Authentication authentication) {
        String actor = authentication != null && authentication.getPrincipal() != null
                ? authentication.getPrincipal().toString() : "owner";
        return ResponseEntity.ok(billing.markPaid(invoiceId, actor));
    }
}
