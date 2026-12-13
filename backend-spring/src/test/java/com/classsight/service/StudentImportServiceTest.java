package com.classsight.service;

import com.classsight.entity.*;
import com.classsight.repository.*;
import com.classsight.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class StudentImportServiceTest {

    private static final Long TENANT = 1L;

    private final StudentRepository studentRepo = mock(StudentRepository.class);
    private final ClassSectionRepository classSectionRepo = mock(ClassSectionRepository.class);
    private final ClassRosterEntryRepository rosterRepo = mock(ClassRosterEntryRepository.class);
    private final StudentImportBatchRepository batchRepo = mock(StudentImportBatchRepository.class);

    private final StudentImportService service = new StudentImportService(
            studentRepo, classSectionRepo, rosterRepo, batchRepo);

    @AfterEach
    void clear() { TenantContext.clear(); }

    private User hod() {
        User u = new User();
        u.setId(1L); u.setRole(User.Role.HOD); u.setUsername("hod");
        return u;
    }

    private ClassSection section() {
        ClassSection s = new ClassSection();
        s.setId(5L); s.setTenantId(TENANT); s.setName("CS-A"); s.setAcademicYear(2026);
        return s;
    }

    @Test
    void csvParsePreviewAndCommitWithUndo() throws Exception {
        String csv = "rollNo,name,email,branch,year,section,labBatch,studentPhone,parentName,parentPhone\n"
                + "R1,Asha Kumar,asha@x.edu,CSE,2,CS-A,,999,Mr K,888\n"
                + "R2,Bad Row,bad-email,CSE,2,NOPE,,\n"
                + "R1,Dup Name,d@x.edu,CSE,2,CS-A,,\n";
        MockMultipartFile file = new MockMultipartFile("file", "students.csv", "text/csv", csv.getBytes());
        List<Map<String, String>> rows = service.parse(file);
        assertEquals(3, rows.size());

        TenantContext.runWithTenant(TENANT, () -> {
            when(classSectionRepo.findByName("CS-A")).thenReturn(Optional.of(section()));
            when(studentRepo.findByRollNumber(anyString())).thenReturn(Optional.empty());
            when(studentRepo.save(any())).thenAnswer(inv -> {
                Student s = inv.getArgument(0);
                s.setId(100L + s.getRollNumber().hashCode() % 1000);
                return s;
            });
            when(rosterRepo.save(any())).thenAnswer(inv -> {
                ClassRosterEntry e = inv.getArgument(0);
                e.setId(55L);
                return e;
            });
            when(batchRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

            List<StudentImportService.PreviewRow> preview = service.preview(rows);
            assertTrue(preview.get(0).errors().isEmpty());
            assertFalse(preview.get(1).errors().isEmpty()); // bad email + unknown section
            assertTrue(preview.get(2).errors().stream().anyMatch(e -> e.contains("duplicate")));

            StudentImportBatch batch = service.commit(hod(), rows, "students.csv", 5L, null);
            assertEquals(StudentImportBatch.Status.COMMITTED, batch.getStatus());
            assertEquals(1, batch.getRowCount()); // only the valid row committed
            assertFalse(batch.getCreatedStudentIds().isBlank());
            verify(studentRepo, times(1)).save(any(Student.class));
            verify(rosterRepo, times(1)).save(any(ClassRosterEntry.class));

            // undo deactivates created rows
            batch.setId(9L);
            when(batchRepo.findById(9L)).thenReturn(Optional.of(batch));
            StudentImportBatch undone = service.undo(hod(), 9L);
            assertEquals(StudentImportBatch.Status.UNDONE, undone.getStatus());
            assertNotNull(undone.getUndoneAt());
        });
    }

    @Test
    void commitNeverMarksConsent() {
        TenantContext.runWithTenant(TENANT, () -> {
            when(classSectionRepo.findByName("CS-A")).thenReturn(Optional.of(section()));
            when(studentRepo.findByRollNumber(anyString())).thenReturn(Optional.empty());
            when(studentRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(rosterRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(batchRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

            Map<String, String> row = new LinkedHashMap<>();
            row.put("rollNo", "R9"); row.put("name", "Test Student"); row.put("section", "CS-A");
            row.put("_row", "2");

            service.commit(hod(), List.of(row), "x.csv", null, null);
            org.mockito.ArgumentCaptor<Student> captor = org.mockito.ArgumentCaptor.forClass(Student.class);
            verify(studentRepo).save(captor.capture());
            assertFalse(Boolean.TRUE.equals(captor.getValue().getConsentGiven()));
            assertNull(captor.getValue().getConsentGivenAt());
            assertFalse(Boolean.TRUE.equals(captor.getValue().getGuardianConsentRecorded()));
        });
    }

    @Test
    void xlsxParse() throws Exception {
        try (org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
            org.apache.poi.ss.usermodel.Sheet sh = wb.createSheet("s");
            org.apache.poi.ss.usermodel.Row h = sh.createRow(0);
            h.createCell(0).setCellValue("rollNo");
            h.createCell(1).setCellValue("name");
            org.apache.poi.ss.usermodel.Row r = sh.createRow(1);
            r.createCell(0).setCellValue("R1");
            r.createCell(1).setCellValue("Excel Student");
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            wb.write(bos);
            MockMultipartFile file = new MockMultipartFile("file", "students.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bos.toByteArray());
            List<Map<String, String>> rows = service.parse(file);
            assertEquals(1, rows.size());
            assertEquals("R1", rows.get(0).get("rollNo"));
            assertEquals("Excel Student", rows.get(0).get("name"));

            // Real .xlsx import: the parsed row must flow through preview + commit.
            TenantContext.runWithTenant(TENANT, () -> {
                when(classSectionRepo.findByName("CS-A")).thenReturn(Optional.of(section()));
                when(studentRepo.findByRollNumber(anyString())).thenReturn(Optional.empty());
                when(studentRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
                when(rosterRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
                when(batchRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

                rows.get(0).put("section", "CS-A");
                List<StudentImportService.PreviewRow> preview = service.preview(rows);
                assertTrue(preview.get(0).errors().isEmpty());

                StudentImportBatch batch = service.commit(hod(), rows, "students.xlsx", 5L, null);
                assertEquals(StudentImportBatch.Status.COMMITTED, batch.getStatus());
                assertEquals(1, batch.getRowCount());
                verify(studentRepo, times(1)).save(any(Student.class));
            });
        }
    }
}
