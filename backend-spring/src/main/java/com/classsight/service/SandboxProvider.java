package com.classsight.service;

import java.math.BigDecimal;

/** Test-only billing model double. It records no card data and contacts no gateway. */
public class SandboxProvider implements PaymentProvider {
    @Override
    public PaymentResult recordPlanChange(Long tenantId, String planKey, BigDecimal price) {
        return new PaymentResult(true, "SANDBOX_ONLY");
    }
}
