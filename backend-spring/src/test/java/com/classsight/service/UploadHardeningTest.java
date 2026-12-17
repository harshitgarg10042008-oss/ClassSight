package com.classsight.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UploadHardeningTest {

    @Test
    void readAtMostRejectsZipBombEntryAndAllowsBoundedEntry() throws Exception {
        byte[] ok = ImageUploadValidator.readAtMost(new ByteArrayInputStream(new byte[]{1, 2, 3}), 3);
        assertArrayEquals(new byte[]{1, 2, 3}, ok);
        assertThrows(IllegalArgumentException.class,
                () -> ImageUploadValidator.readAtMost(new ByteArrayInputStream(new byte[4]), 3));
    }

    @Test
    void validateBytesRejectsNonImageAndOversizedPayload() {
        ImageUploadValidator validator = new ImageUploadValidator();
        assertThrows(IllegalArgumentException.class,
                () -> validator.validateBytes("not an image".getBytes(StandardCharsets.UTF_8)));
        assertThrows(IllegalArgumentException.class,
                () -> validator.validateBytes(new byte[(int) ImageUploadValidator.MAX_BYTES + 1]));
    }

    @Test
    void studentImportParseRejectsUnsupportedExtensionAndOversizedFile() {
        StudentImportService service = new StudentImportService(null, null, null, null);
        MockMultipartFile badExt = new MockMultipartFile(
                "file", "students.exe", "application/octet-stream", "a,b".getBytes(StandardCharsets.UTF_8));
        assertThrows(IllegalArgumentException.class, () -> service.parse(badExt));

        MockMultipartFile oversized = new MockMultipartFile(
                "file", "students.csv", "text/csv",
                new byte[(int) StudentImportService.MAX_IMPORT_BYTES + 1]);
        assertThrows(IllegalArgumentException.class, () -> service.parse(oversized));
    }

    @Test
    void studentImportParseAcceptsCsv() throws Exception {
        StudentImportService service = new StudentImportService(null, null, null, null);
        MockMultipartFile csv = new MockMultipartFile(
                "file", "students.csv", "text/csv",
                "rollNo,name\nRTC_1,Test Student\n".getBytes(StandardCharsets.UTF_8));
        List<Map<String, String>> rows = service.parse(csv);
        assertEquals(1, rows.size());
        assertEquals("RTC_1", rows.get(0).get("rollNo"));
    }
}
