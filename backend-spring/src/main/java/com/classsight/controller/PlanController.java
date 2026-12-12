package com.classsight.controller;

import com.classsight.service.PlanCatalog;
import com.classsight.service.PlanService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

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

    @PostMapping("/public/plans/calculate")
    public Map<String, Object> calculate(@RequestBody Map<String, Object> request) {
        return catalog.calculate(request);
    }

    @GetMapping("/admin/plan")
    public Map<String, Object> currentPlan() {
        return planService.currentPlan();
    }
}
