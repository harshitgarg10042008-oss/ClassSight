package com.classsight.service;

import org.springframework.stereotype.Component;

@Component
public class PlanGuard {
    private final PlanService plans;
    private final BillingService billing;

    public PlanGuard(PlanService plans, BillingService billing) {
        this.plans = plans;
        this.billing = billing;
    }

    public void requireFeature(String feature) {
        plans.requireFeature(feature);
    }

    public void enforceResource(String limit, String feature) {
        billing.assertWritable();
        plans.enforceResource(limit, feature);
    }

    public void enforceCapture() {
        billing.assertWritable();
        plans.enforceCapture();
    }
}
