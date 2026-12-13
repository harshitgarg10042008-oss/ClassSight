package com.classsight.controller;

import com.classsight.entity.AuditLog;
import com.classsight.repository.AuditLogRepository;
import com.classsight.service.PlanGuard;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

    private static final int EXPORT_LIMIT = 10_000;
    private final ObjectMapper objectMapper = new ObjectMapper();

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
        return repository.findAll(filters(action, entityType, from, to),
                PageRequest.of(boundedPage, boundedSize, Sort.by(Sort.Direction.DESC, "ts")));
    }

    @GetMapping("/admin/audit-log/export")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "csv") String format) {
        planGuard.requireFeature("FT27");
        List<AuditLog> logs = repository.findAll(filters(action, entityType, from, to),
                PageRequest.of(0, EXPORT_LIMIT, Sort.by(Sort.Direction.DESC, "ts"))).getContent();
        boolean json = "json".equalsIgnoreCase(format);
        byte[] body = json ? exportJson(logs) : exportCsv(logs);
        String filename = "audit-log." + (json ? "json" : "csv");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(json ? MediaType.APPLICATION_JSON : new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(body);
    }

    private Specification<AuditLog> filters(String action, String entityType, LocalDateTime from, LocalDateTime to) {
        return (root, query, criteria) -> {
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
    }

    private byte[] exportJson(List<AuditLog> logs) {
        try {
            List<Map<String, Object>> rows = logs.stream().map(this::jsonRow).toList();
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(rows);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to export audit log", e);
        }
    }

    private Map<String, Object> jsonRow(AuditLog log) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", log.getId());
        row.put("ts", log.getTs() == null ? null : log.getTs().toString());
        row.put("action", log.getAction());
        row.put("entityType", log.getEntityType());
        row.put("entityId", log.getEntityId());
        row.put("actorUserId", log.getActorUserId());
        row.put("ip", log.getIp());
        row.put("summary", log.getSummary());
        return row;
    }

    private byte[] exportCsv(List<AuditLog> logs) {
        StringBuilder csv = new StringBuilder("ts,action,entity_type,entity_id,actor_user_id,ip,summary\n");
        for (AuditLog log : logs) {
            csv.append(csvCell(log.getTs() == null ? null : log.getTs().toString())).append(',')
                    .append(csvCell(log.getAction())).append(',')
                    .append(csvCell(log.getEntityType())).append(',')
                    .append(csvCell(log.getEntityId() == null ? null : String.valueOf(log.getEntityId()))).append(',')
                    .append(csvCell(log.getActorUserId() == null ? null : String.valueOf(log.getActorUserId()))).append(',')
                    .append(csvCell(log.getIp())).append(',')
                    .append(csvCell(summaryJson(log))).append('\n');
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String summaryJson(AuditLog log) {
        try {
            return objectMapper.writeValueAsString(log.getSummary() == null ? Map.of() : log.getSummary());
        } catch (Exception e) {
            return String.valueOf(log.getSummary());
        }
    }

    private String csvCell(String value) {
        String safe = value == null ? "" : value;
        if (safe.startsWith("=") || safe.startsWith("+") || safe.startsWith("-")
                || safe.startsWith("@") || safe.startsWith("\t") || safe.startsWith("\r")) {
            safe = "'" + safe;
        }
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}
