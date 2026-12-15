package com.classsight.controller;

import com.classsight.service.OwnerConsoleService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Platform-owner console API. Secured by SecurityConfig: /api/owner/** requires
 * PLATFORM_OWNER. Responses contain institutional counts and billing only —
 * never student names, photos or face data.
 */
@RestController
@RequestMapping("/api/owner")
public class OwnerConsoleController {

    private final OwnerConsoleService console;

    public OwnerConsoleController(OwnerConsoleService console) {
        this.console = console;
    }

    @GetMapping("/overview")
    public ResponseEntity<Map<String, Object>> overview() {
        return ResponseEntity.ok(console.overview());
    }

    @GetMapping("/institutions")
    public ResponseEntity<Map<String, Object>> institutions(
            @RequestParam(required = false) String plan,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(console.institutions(plan, status, city, state, type, q,
                Math.max(0, page), Math.min(Math.max(1, size), 100)));
    }

    @GetMapping("/institutions/{id}")
    public ResponseEntity<Map<String, Object>> institution(@PathVariable long id) {
        Map<String, Object> detail = console.institutionDetail(id);
        return detail == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(detail);
    }

    @GetMapping("/payments")
    public ResponseEntity<Map<String, Object>> payments(
            @RequestParam(required = false) Long tenantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(console.payments(tenantId, Math.max(0, page), Math.min(Math.max(1, size), 100)));
    }

    @GetMapping("/faculty-students")
    public ResponseEntity<?> facultyAndStudents() {
        return ResponseEntity.ok(console.facultyAndStudents());
    }

    @GetMapping("/pilots")
    public ResponseEntity<?> pilots() {
        return ResponseEntity.ok(console.pilots());
    }

    @GetMapping("/usage")
    public ResponseEntity<Map<String, Object>> usage() {
        return ResponseEntity.ok(console.usage());
    }

    @GetMapping("/audit-log")
    public ResponseEntity<Map<String, Object>> auditLog(
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(console.auditLog(action, Math.max(0, page), Math.min(Math.max(1, size), 100)));
    }

    @GetMapping("/support")
    public ResponseEntity<Map<String, Object>> support() {
        return ResponseEntity.ok(console.support());
    }
}
