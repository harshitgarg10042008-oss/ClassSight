package com.classsight.service;

import org.springframework.stereotype.Component;

@Component
public class PlanGuard {
    private final PlanService plans;

    public PlanGuard(PlanService plans) {
        this.plans = plans;
    }

    public void requireFeature(String feature) {
        plans.requireFeature(feature);
    }

    public void enforceResource(String limit, String feature) {
        plans.enforceResource(limit, feature);
    }

    public void enforceCapture() {
        plans.enforceCapture();
    }
}
