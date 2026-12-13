package com.classsight.service;

import com.classsight.entity.*;
import com.classsight.repository.*;
import com.classsight.security.TenantContext;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * ERP grid export: one row per student, one column per lecture in timetable
 * order. P = present (also late; on-duty counts as present unless the
 * institution disables it), A = absent, L = approved leave. Cancelled or
 * non-finalised lectures export as empty cells. Spreadsheet formula
 * injection is neutralised by prefixing risky leading characters with '.
 */
@Service
public class ErpGridService {

    private final AttendanceSessionRepository sessionRepo;
    private final AttendanceRecordRepository recordRepo;
    private final ClassSectionRepository classSectionRepo;
    private final ClassRosterEntryRepository rosterRepo;
    private final StudentRepository studentRepo;
    private final InstitutionSettingsRepository settingsRepo;

    public ErpGridService(AttendanceSessionRepository sessionRepo,
                          AttendanceRecordRepository recordRepo,
                          ClassSectionRepository classSectionRepo,
                          ClassRosterEntryRepository rosterRepo,
                          StudentRepository studentRepo,
                          InstitutionSettingsRepository settingsRepo) {
        this.sessionRepo = sessionRepo;
        this.recordRepo = recordRepo;
        this.classSectionRepo = classSectionRepo;
        this.rosterRepo = rosterRepo;
        this.studentRepo = studentRepo;
        this.settingsRepo = settingsRepo;
    }

    public record GridColumn(Long sessionId, String label) {}
    public record Grid(String csv, byte[] xlsx, List<GridColumn> columns, int studentCount) {}

    @Transactional(readOnly = true)
    public Grid build(Long classSectionId, Long subjectId, LocalDate from, LocalDate to) {
        ClassSection section = classSectionRepo.findById(classSectionId)
                .orElseThrow(() -> new IllegalArgumentException("Class section not found: " + classSectionId));
        LocalDateTime fromTs = from != null ? from.atStartOfDay() : LocalDateTime.of(2000, 1, 1, 0, 0);
        LocalDateTime toTs = to != null ? to.plusDays(1).atStartOfDay() : LocalDateTime.of(2999, 1, 1, 0, 0);

        List<AttendanceSession> sessions = sessionRepo
                .findByClassSectionIdAndStatusAndStartedAtBetweenOrderByStartedAtAsc(
                        classSectionId, AttendanceSession.SessionStatus.FINALIZED, fromTs, toTs)
                .stream()
                .filter(s -> subjectId == null || (s.getSubject() != null && subjectId.equals(s.getSubject().getId())))
                .sorted(Comparator.comparing(this::lectureSortKey))
                .toList();

        // Students: active roster entries when present, else enrolled students.
        List<Student> students;
        List<ClassRosterEntry> roster = rosterRepo.findByClassSection_IdAndActiveTrue(classSectionId);
        if (!roster.isEmpty()) {
            students = roster.stream().map(ClassRosterEntry::getStudent)
                    .filter(s -> Boolean.TRUE.equals(s.getActive())).toList();
        } else {
            students = studentRepo.findByClassSectionId(classSectionId).stream()
                    .filter(s -> Boolean.TRUE.equals(s.getActive())).toList();
        }
        students = students.stream()
                .sorted(Comparator.comparing(Student::getRollNumber, Comparator.nullsLast(String::compareTo)))
                .toList();

        Map<Long, Map<Long, AttendanceRecord>> bySession = new HashMap<>();
        for (AttendanceSession s : sessions) {
            Map<Long, AttendanceRecord> m = new HashMap<>();
            for (AttendanceRecord r : s.getAttendanceRecords()) {
                if (r.getStudent() != null) m.put(r.getStudent().getId(), r);
            }
            bySession.put(s.getId(), m);
        }

        boolean onDutyAsPresent = settingsRepo.findById(TenantContext.requireTenantId())
                .map(InstitutionSettings::getOnDutyAsPresent).orElse(true);

        List<GridColumn> columns = sessions.stream()
                .map(s -> new GridColumn(s.getId(), columnLabel(s)))
                .toList();

        List<List<String>> csvRows = new ArrayList<>();
        List<String> header = new ArrayList<>(List.of("Roll No", "Name", "Email"));
        header.addAll(columns.stream().map(GridColumn::label).toList());
        csvRows.add(header);

        for (Student st : students) {
            List<String> row = new ArrayList<>();
            row.add(safe(st.getRollNumber()));
            row.add(safe(((st.getFirstName() == null ? "" : st.getFirstName()) + " "
                    + (st.getLastName() == null ? "" : st.getLastName())).trim()));
            row.add(safe(st.getEmail()));
            for (GridColumn col : columns) {
                AttendanceRecord rec = bySession.getOrDefault(col.sessionId(), Map.of()).get(st.getId());
                row.add(safe(cellFor(rec, onDutyAsPresent)));
            }
            csvRows.add(row);
        }

        StringBuilder csv = new StringBuilder();
        for (List<String> r : csvRows) {
            for (int i = 0; i < r.size(); i++) {
                if (i > 0) csv.append(',');
                csv.append(escapeCsv(r.get(i)));
            }
            csv.append('\n');
        }
        return new Grid(csv.toString(), buildXlsx(header, csvRows), columns, students.size());
    }

    private LocalDateTime lectureSortKey(AttendanceSession s) {
        ClassSession cs = s.getClassSession();
        if (cs != null && cs.getDate() != null) {
            return cs.getDate().atTime(cs.getStartTime() == null ? java.time.LocalTime.MIDNIGHT : cs.getStartTime());
        }
        return s.getStartedAt() != null ? s.getStartedAt() : s.getCreatedAt();
    }

    private String columnLabel(AttendanceSession s) {
        ClassSession cs = s.getClassSession();
        String subject = s.getSubject() != null ? s.getSubject().getName() : "Lecture";
        if (cs != null && cs.getDate() != null) {
            String time = cs.getStartTime() == null ? "" : " " + cs.getStartTime();
            return cs.getDate() + time + " " + subject;
        }
        LocalDateTime at = s.getStartedAt() != null ? s.getStartedAt() : s.getCreatedAt();
        return (at == null ? "" : at.toString()) + " " + subject;
    }

    private String cellFor(AttendanceRecord rec, boolean onDutyAsPresent) {
        if (rec == null || rec.getStatus() == null) return "";
        return switch (rec.getStatus()) {
            case PRESENT, LATE -> "P";
            case ON_DUTY -> onDutyAsPresent ? "P" : "OD";
            case APPROVED_LEAVE -> "L";
            case ABSENT -> "A";
            default -> "";
        };
    }

    /** Neutralise spreadsheet formula injection (=, +, -, @, tab, CR leading). */
    private String safe(String value) {
        if (value == null) return "";
        String v = value;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0) v = "'" + v;
        return v;
    }

    private String escapeCsv(String value) {
        if (value == null) return "";
        // CSV formula-injection guard: neutralise leading = + - @ tab CR
        String v = value;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        if (v.contains(",") || v.contains("\"") || v.contains("\n")) {
            return "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }

    private byte[] buildXlsx(List<String> header, List<List<String>> rows) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Attendance");
            Row h = sheet.createRow(0);
            for (int i = 0; i < header.size(); i++) h.createCell(i).setCellValue(header.get(i));
            for (int r = 1; r < rows.size(); r++) {
                Row row = sheet.createRow(r);
                List<String> cells = rows.get(r);
                for (int i = 0; i < cells.size(); i++) row.createCell(i).setCellValue(cells.get(i));
            }
            wb.write(out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Could not build XLSX export", e);
        }
    }
}
