package com.classsight.controller;

import com.classsight.entity.AuditLog;
import com.classsight.repository.AuditLogRepository;
import com.classsight.service.PlanGuard;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AdminAuditLogController {
    private final AuditLogRepository repository;
    private final PlanGuard planGuard;

    public AdminAuditLogController(AuditLogRepository repository, PlanGuard planGuard) {
        this.repository = repository;
        this.planGuard = planGuard;
    }

    @GetMapping("/admin/audit-log")
    public Page<AuditLog> list(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        planGuard.requireFeature("FT13");
        int boundedPage = Math.max(0, page);
        int boundedSize = Math.max(1, Math.min(100, size));
        Specification<AuditLog> filters = (root, query, criteria) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (action != null && !action.isBlank()) {
                predicates.add(criteria.like(criteria.lower(root.get("action")),
                        "%" + action.trim().toLowerCase(Locale.ROOT) + "%"));
            }
            if (entityType != null && !entityType.isBlank()) {
                predicates.add(criteria.equal(criteria.lower(root.get("entityType")),
                        entityType.trim().toLowerCase(Locale.ROOT)));
            }
            if (from != null) predicates.add(criteria.greaterThanOrEqualTo(root.<LocalDateTime>get("ts"), from));
            if (to != null) predicates.add(criteria.lessThanOrEqualTo(root.<LocalDateTime>get("ts"), to));
            return criteria.and(predicates.toArray(Predicate[]::new));
        };
        return repository.findAll(filters,
                PageRequest.of(boundedPage, boundedSize, Sort.by(Sort.Direction.DESC, "ts")));
    }
}
