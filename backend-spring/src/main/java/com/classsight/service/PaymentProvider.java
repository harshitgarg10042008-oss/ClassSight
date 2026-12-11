package com.classsight.service;

import java.math.BigDecimal;

public interface PaymentProvider {
    record PaymentResult(boolean accepted, String reference) {}
    PaymentResult recordPlanChange(Long tenantId, String planKey, BigDecimal price);
}
