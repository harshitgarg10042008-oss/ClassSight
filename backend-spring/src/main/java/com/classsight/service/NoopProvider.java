package com.classsight.service;

import java.math.BigDecimal;
import org.springframework.stereotype.Component;

@Component
public class NoopProvider implements PaymentProvider {
    @Override
    public PaymentResult recordPlanChange(Long tenantId, String planKey, BigDecimal price) {
        return new PaymentResult(false, "NO_PAYMENT_PROVIDER");
    }
}
