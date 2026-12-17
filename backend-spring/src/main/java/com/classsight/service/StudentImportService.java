package com.classsight.service;

import com.classsight.entity.*;
import com.classsight.exception.ResourceNotFoundException;
import com.classsight.repository.*;
import com.classsight.security.TenantContext;
import com.classsight.security.TenantGuard;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.*;

/**
 * Bulk student CSV/Excel import: preview with row errors and duplicate checks,
 * commit that groups students into classrooms and writes roster entries, and
 * safe undo. Consent is NEVER marked automatically by an import.
 */
@Service
public class StudentImportService {

    private static final List<String> REQUIRED = List.of("rollNo", "name");

    private final StudentRepository studentRepo;
    private final ClassSectionRepository classSectionRepo;
    private final ClassRosterEntryRepository rosterRepo;
    private final StudentImportBatchRepository batchRepo;

    public StudentImportService(StudentRepository studentRepo,
                                ClassSectionRepository classSectionRepo,
                                ClassRosterEntryRepository rosterRepo,
                                StudentImportBatchRepository batchRepo) {
        this.studentRepo = studentRepo;
        this.classSectionRepo = classSectionRepo;
        this.rosterRepo = rosterRepo;
        this.batchRepo = batchRepo;
    }

    // ── Parsing ─────────────────────────────────────────────────────────────

    public static final long MAX_IMPORT_BYTES = 15L * 1024L * 1024L;

    /** Parse CSV or XLSX upload into normalized row maps. */
    public List<Map<String, String>> parse(MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("An import file is required");
        if (file.getSize() > MAX_IMPORT_BYTES) throw new IllegalArgumentException("Import file exceeds the 15 MB upload limit");
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        if (name.endsWith(".xlsx") || name.endsWith(".xlsm")) {
            return parseExcel(file.getInputStream());
        }
        if (!name.endsWith(".csv")) {
            throw new IllegalArgumentException("Only .csv, .xlsx or .xlsm import files are allowed");
        }
        return parseCsv(new String(file.getBytes(), java.nio.charset.StandardCharsets.UTF_8));
    }

    public List<Map<String, String>> parseCsv(String text) {
        List<Map<String, String>> rows = new ArrayList<>();
        if (text == null || text.isBlank()) return rows;
        String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        if (lines.length == 0) return rows;
        Map<String, Integer> header = headerIndex(splitCsvLine(lines[0]));
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i];
            if (line == null || line.isBlank()) continue;
            String[] cells = splitCsvLine(line);
            Map<String, String> row = new LinkedHashMap<>();
            header.forEach((key, idx) -> row.put(key, idx < cells.length ? cells[idx].trim() : ""));
            row.put("_row", String.valueOf(i + 1));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, String>> parseExcel(InputStream in) throws Exception {
        List<Map<String, String>> rows = new ArrayList<>();
        try (Workbook wb = new XSSFWorkbook(in)) {
            Sheet sheet = wb.getSheetAt(0);
            if (sheet == null) return rows;
            Row headerRow = sheet.getRow(0);
            if (headerRow == null) return rows;
            Map<String, Integer> header = new LinkedHashMap<>();
            for (Cell cell : headerRow) {
                header.put(normalizeHeader(cell.getStringCellValue()), cell.getColumnIndex());
            }
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                Map<String, String> map = new LinkedHashMap<>();
                header.forEach((key, idx) -> {
                    Cell c = row.getCell(idx, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                    map.put(key, c == null ? "" : cellText(c));
                });
                map.put("_row", String.valueOf(r + 1));
                if (map.values().stream().anyMatch(v -> v != null && !v.isBlank())) rows.add(map);
            }
        }
        return rows;
    }

    private String cellText(Cell c) {
        return switch (c.getCellType()) {
            case STRING -> c.getStringCellValue().trim();
            case NUMERIC -> {
                double d = c.getNumericCellValue();
                yield d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d);
            }
            case BOOLEAN -> String.valueOf(c.getBooleanCellValue());
            default -> "";
        };
    }

    private Map<String, Integer> headerIndex(String[] cells) {
        Map<String, Integer> header = new LinkedHashMap<>();
        for (int i = 0; i < cells.length; i++) {
            header.put(normalizeHeader(cells[i]), i);
        }
        return header;
    }

    private String normalizeHeader(String raw) {
        if (raw == null) return "";
        String h = raw.trim().toLowerCase().replaceAll("[\\s\\-_/]+", "");
        return switch (h) {
            case "rollno", "roll", "rollnumber" -> "rollNo";
            case "name", "studentname", "fullname" -> "name";
            case "email", "emailid", "studentemail" -> "email";
            case "branch", "dept", "department" -> "branch";
            case "year", "yearofstudy", "classyear" -> "year";
            case "section", "classsection", "class" -> "section";
            case "batch", "labbatch", "lab" -> "labBatch";
            case "phone", "studentphone", "mobileno" -> "studentPhone";
            case "parentname", "guardianname", "fathername" -> "parentName";
            case "parentphone", "guardianphone", "parentmobileno" -> "parentPhone";
            default -> h;
        };
    }

    private String[] splitCsvLine(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; }
                    else inQuotes = false;
                } else cur.append(ch);
            } else if (ch == '"') inQuotes = true;
            else if (ch == ',') { out.add(cur.toString()); cur.setLength(0); }
            else cur.append(ch);
        }
        out.add(cur.toString());
        return out.toArray(new String[0]);
    }

    // ── Preview ─────────────────────────────────────────────────────────────

    public record PreviewRow(int rowNumber, Map<String, String> data, List<String> errors, boolean duplicate) {}

    @Transactional(readOnly = true)
    public List<PreviewRow> preview(List<Map<String, String>> rows) {
        Set<String> seenRolls = new HashSet<>();
        List<PreviewRow> result = new ArrayList<>();
        for (Map<String, String> row : rows) {
            List<String> errors = new ArrayList<>();
            String roll = value(row, "rollNo");
            String name = value(row, "name");
            if (roll.isBlank()) errors.add("rollNo is required");
            if (name.isBlank()) errors.add("name is required");
            String email = value(row, "email");
            if (!email.isBlank() && !email.contains("@")) errors.add("email looks invalid");
            boolean dup = false;
            if (!roll.isBlank()) {
                if (!seenRolls.add(roll)) { errors.add("duplicate rollNo inside file"); dup = true; }
                else if (studentRepo.findByRollNumber(roll).isPresent()) {
                    errors.add("rollNo already exists"); dup = true;
                }
            }
            String section = value(row, "section");
            if (!section.isBlank() && classSectionRepo.findByName(section).isEmpty()) {
                errors.add("unknown section: " + section);
            }
            result.add(new PreviewRow(Integer.parseInt(row.getOrDefault("_row", "0")), row, errors, dup));
        }
        return result;
    }

    // ── Commit / undo ───────────────────────────────────────────────────────

    @Transactional
    public StudentImportBatch commit(User actor, List<Map<String, String>> rows, String filename,
                                     Long defaultSectionId, String defaultEntryType) {
        if (actor == null || (actor.getRole() != User.Role.HOD
                && actor.getRole() != User.Role.INSTITUTION_ADMIN
                && actor.getRole() != User.Role.TEACHER)) {
            throw new AccessDeniedException("Only HOD, admin or a teacher can import students");
        }
        List<PreviewRow> previewed = preview(rows);
        List<Long> studentIds = new ArrayList<>();
        List<Long> rosterIds = new ArrayList<>();
        int committed = 0;
        for (PreviewRow pr : previewed) {
            if (!pr.errors().isEmpty()) continue;
            Map<String, String> row = pr.data();
            Student s = new Student();
            s.setRollNumber(value(row, "rollNo"));
            String[] nameParts = value(row, "name").trim().split("\\s+", 2);
            s.setFirstName(nameParts[0]);
            s.setLastName(nameParts.length > 1 ? nameParts[1] : "");
            s.setEmail(value(row, "email").isBlank() ? null : value(row, "email"));
            s.setBranch(blankToNull(value(row, "branch")));
            s.setYearOfStudy(blankToNull(value(row, "year")));
            s.setStudentPhone(blankToNull(value(row, "studentPhone")));
            s.setParentName(blankToNull(value(row, "parentName")));
            s.setParentPhone(blankToNull(value(row, "parentPhone")));
            s.setActive(true);
            s.setConsentGiven(false); // never auto-consent
            s.setConsentGivenAt(null);
            s.setGuardianConsentRecorded(false);

            ClassSection section = resolveSection(row, defaultSectionId);
            if (section == null) continue; // students.class_section_id is NOT NULL
            s.setClassSection(section);
            s = studentRepo.save(s);
            studentIds.add(s.getId());
            committed++;

            {
                ClassRosterEntry entry = new ClassRosterEntry();
                entry.setClassSection(section);
                entry.setStudent(s);
                entry.setEntryType(parseEntryType(defaultEntryType, value(row, "labBatch")));
                entry.setLabBatch(entry.getEntryType() == ClassRosterEntry.EntryType.LAB_BATCH
                        ? blankToNull(value(row, "labBatch")) : null);
                entry.setActive(true);
                rosterIds.add(rosterRepo.save(entry).getId());
            }
        }

        StudentImportBatch batch = new StudentImportBatch();
        batch.setTenantId(TenantContext.requireTenantId());
        batch.setActorUsername(actor.getUsername());
        batch.setFilename(filename);
        batch.setStatus(StudentImportBatch.Status.COMMITTED);
        batch.setCreatedStudentIds(joinIds(studentIds));
        batch.setCreatedRosterEntryIds(joinIds(rosterIds));
        batch.setRowCount(committed);
        return batchRepo.save(batch);
    }

    @Transactional
    public StudentImportBatch undo(User actor, Long batchId) {
        if (actor == null || (actor.getRole() != User.Role.HOD
                && actor.getRole() != User.Role.INSTITUTION_ADMIN)) {
            throw new AccessDeniedException("Only HOD or admin can undo an import");
        }
        StudentImportBatch batch = batchRepo.findById(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("Import batch not found: " + batchId));
        TenantGuard.requireSameTenant(batch.getTenantId(), "Import batch");
        if (batch.getStatus() != StudentImportBatch.Status.COMMITTED) {
            throw new IllegalStateException("Import batch already undone");
        }
        for (Long id : parseIds(batch.getCreatedStudentIds())) {
            studentRepo.findById(id).ifPresent(s -> {
                s.setActive(false);
                studentRepo.save(s);
            });
        }
        for (Long id : parseIds(batch.getCreatedRosterEntryIds())) {
            rosterRepo.findById(id).ifPresent(e -> {
                e.setActive(false);
                rosterRepo.save(e);
            });
        }
        batch.setStatus(StudentImportBatch.Status.UNDONE);
        batch.setUndoneAt(java.time.LocalDateTime.now());
        return batchRepo.save(batch);
    }

    @Transactional(readOnly = true)
    public List<StudentImportBatch> listBatches() {
        return batchRepo.findByTenantIdOrderByCreatedAtDesc(TenantContext.requireTenantId());
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private ClassSection resolveSection(Map<String, String> row, Long defaultSectionId) {
        String sectionName = value(row, "section");
        if (!sectionName.isBlank()) {
            ClassSection s = classSectionRepo.findByName(sectionName).orElse(null);
            if (s != null) return s;
        }
        if (defaultSectionId != null) {
            return classSectionRepo.findById(defaultSectionId).orElse(null);
        }
        return null;
    }

    private ClassRosterEntry.EntryType parseEntryType(String defaultType, String labBatch) {
        if (defaultType != null && !defaultType.isBlank()) {
            try { return ClassRosterEntry.EntryType.valueOf(defaultType.toUpperCase()); }
            catch (IllegalArgumentException ignored) {}
        }
        return (labBatch != null && !labBatch.isBlank())
                ? ClassRosterEntry.EntryType.LAB_BATCH : ClassRosterEntry.EntryType.REGULAR;
    }

    private String value(Map<String, String> row, String key) {
        String v = row.get(key);
        return v == null ? "" : v.trim();
    }

    private String blankToNull(String v) { return v == null || v.isBlank() ? null : v; }

    private String joinIds(List<Long> ids) {
        StringBuilder sb = new StringBuilder();
        for (Long id : ids) { if (sb.length() > 0) sb.append(','); sb.append(id); }
        return sb.toString();
    }

    private List<Long> parseIds(String csv) {
        List<Long> ids = new ArrayList<>();
        if (csv == null || csv.isBlank()) return ids;
        for (String part : csv.split(",")) {
            try { ids.add(Long.valueOf(part.trim())); } catch (NumberFormatException ignored) {}
        }
        return ids;
    }
}
