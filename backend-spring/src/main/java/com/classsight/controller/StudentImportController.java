package com.classsight.controller;

import com.classsight.entity.StudentImportBatch;
import com.classsight.entity.User;
import com.classsight.repository.UserRepository;
import com.classsight.service.StudentImportService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

/** Bulk student import: preview → commit → safe undo. */
@RestController
@RequestMapping("/api/students/import")
public class StudentImportController {

    private final StudentImportService importService;
    private final UserRepository userRepo;

    public StudentImportController(StudentImportService importService, UserRepository userRepo) {
        this.importService = importService;
        this.userRepo = userRepo;
    }

    private User actor(UserDetails details) {
        return userRepo.findByUsername(details.getUsername())
                .orElseThrow(() -> new IllegalStateException("User not found"));
    }

    /** POST /preview — multipart file; returns per-row errors and duplicates. */
    @PostMapping("/preview")
    public ResponseEntity<Map<String, Object>> preview(@RequestParam("file") MultipartFile file) {
        try {
            List<Map<String, String>> rows = importService.parse(file);
            List<StudentImportService.PreviewRow> preview = importService.preview(rows);
            long errorCount = preview.stream().filter(r -> !r.errors().isEmpty()).count();
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("totalRows", rows.size());
            body.put("errorRows", errorCount);
            body.put("rows", preview);
            return ResponseEntity.ok(body);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Could not parse file: " + e.getMessage()));
        }
    }

    /** POST /commit — re-parse the same file and import all valid rows. */
    @PostMapping("/commit")
    public ResponseEntity<?> commit(@RequestParam("file") MultipartFile file,
                                    @RequestParam(required = false) Long classSectionId,
                                    @RequestParam(required = false) String entryType,
                                    @AuthenticationPrincipal UserDetails details) {
        try {
            List<Map<String, String>> rows = importService.parse(file);
            StudentImportBatch batch = importService.commit(actor(details), rows,
                    file.getOriginalFilename(), classSectionId, entryType);
            return ResponseEntity.ok(batch);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{batchId}/undo")
    public ResponseEntity<StudentImportBatch> undo(@PathVariable Long batchId,
                                                   @AuthenticationPrincipal UserDetails details) {
        return ResponseEntity.ok(importService.undo(actor(details), batchId));
    }

    @GetMapping("/batches")
    public ResponseEntity<List<StudentImportBatch>> batches() {
        return ResponseEntity.ok(importService.listBatches());
    }
}
