package com.classsight.controller;

import com.classsight.service.PlanCatalog;
import com.classsight.service.PlanService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PlanController {
    private final PlanCatalog catalog;
    private final PlanService planService;

    public PlanController(PlanCatalog catalog, PlanService planService) {
        this.catalog = catalog;
        this.planService = planService;
    }

    @GetMapping("/public/plans")
    public Map<String, Object> publicPlans() {
        return catalog.publicDocument();
    }

    @GetMapping("/admin/plan")
    public Map<String, Object> currentPlan() {
        return planService.currentPlan();
    }
}
