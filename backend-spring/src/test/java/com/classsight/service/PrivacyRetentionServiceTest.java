package com.classsight.service;

import com.classsight.entity.AttendanceSession;
import com.classsight.entity.PurgeReport;
import com.classsight.entity.Tenant;
import com.classsight.repository.AttendanceSessionRepository;
import com.classsight.repository.PurgeReportRepository;
import com.classsight.repository.TenantRepository;
import com.classsight.security.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PrivacyRetentionServiceTest {

    private AttendanceSessionRepository sessionRepository;
    private TenantRepository tenantRepository;
    private PurgeReportRepository purgeReportRepository;
    private StorageService storageService;
    private PrivacyRetentionService service;

    /** Fixed clock: 2026-01-31T00:00:00Z */
    private static final Instant NOW = Instant.parse("2026-01-31T00:00:00Z");

    @BeforeEach
    void setUp() {
        sessionRepository = mock(AttendanceSessionRepository.class);
        tenantRepository = mock(TenantRepository.class);
        purgeReportRepository = mock(PurgeReportRepository.class);
        storageService = mock(StorageService.class);
        service = new PrivacyRetentionService(sessionRepository, 30, storageService,
                Clock.fixed(NOW, ZoneOffset.UTC), new ObjectMapper());
        service.setTenantRepository(tenantRepository);
        service.setPurgeReportRepository(purgeReportRepository);
        TenantContext.clear();
        when(sessionRepository.findByCreatedAtBeforeAndCapturedPhotoPathIsNotNull(any()))
                .thenReturn(new ArrayList<>());
        when(sessionRepository.findByCreatedAtBeforeAndCapturedPhotoPathsIsNotNull(any()))
                .thenReturn(new ArrayList<>());
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    private AttendanceSession expiredSession(long id, String single, String plural) {
        AttendanceSession s = new AttendanceSession();
        s.setId(id);
        s.setCapturedPhotoPath(single);
        s.setCapturedPhotoPaths(plural);
        s.setCreatedAt(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC).minusDays(60));
        return s;
    }

    @Test
    void dryRunCountsButDeletesNothing() throws Exception {
        AttendanceSession s1 = expiredSession(1L, "captures/a.jpg", "captures/b.jpg\ncaptures/c.jpg");
        AttendanceSession s2 = expiredSession(2L, null, "captures/d.jpg");
        when(sessionRepository.findByCreatedAtBeforeAndCapturedPhotoPathIsNotNull(any()))
                .thenReturn(new ArrayList<>(List.of(s1)));
        when(sessionRepository.findByCreatedAtBeforeAndCapturedPhotoPathsIsNotNull(any()))
                .thenReturn(new ArrayList<>(List.of(s1, s2)));
        when(storageService.exists(anyString())).thenReturn(true);
        TenantContext.set(5L, "INSTITUTION_ADMIN");

        List<PurgeReport> reports = service.runRetention(true);

        assertEquals(1, reports.size());
        PurgeReport r = reports.get(0);
        assertTrue(r.isDryRun());
        assertEquals(5L, r.getTenantId());
        assertEquals(2, r.getSessionsScanned());
        assertEquals(4, r.getPhotosDeleted());       // a,b,c + d
        assertEquals(4, r.getStorageDeleted());      // all exist -> counted
        assertEquals(0, r.getRowsCleared());         // dry run clears nothing
        verify(storageService, never()).delete(anyString());
        verify(sessionRepository, never()).save(any());
        assertEquals("captures/a.jpg", s1.getCapturedPhotoPath());
        verify(purgeReportRepository).save(r);
    }

    @Test
    void realRunDeletesStorageAndClearsReferencesIdempotently() throws Exception {
        AttendanceSession s1 = expiredSession(1L, "captures/a.jpg", "captures/b.jpg\ncaptures/c.jpg");
        AttendanceSession s2 = expiredSession(2L, null, "captures/d.jpg");
        when(sessionRepository.findByCreatedAtBeforeAndCapturedPhotoPathIsNotNull(any()))
                .thenReturn(new ArrayList<>(List.of(s1)));
        when(sessionRepository.findByCreatedAtBeforeAndCapturedPhotoPathsIsNotNull(any()))
                .thenReturn(new ArrayList<>(List.of(s1, s2)));
        when(storageService.exists(anyString())).thenReturn(true);
        TenantContext.set(5L, "INSTITUTION_ADMIN");

        PurgeReport r = service.runRetention(false).get(0);

        assertFalse(r.isDryRun());
        assertEquals(4, r.getPhotosDeleted());
        assertEquals(4, r.getStorageDeleted());
        assertEquals(2, r.getRowsCleared());
        verify(storageService, times(4)).delete(anyString());
        assertNull(s1.getCapturedPhotoPath());
        assertNull(s1.getCapturedPhotoPaths());
        assertNull(s2.getCapturedPhotoPaths());
        verify(sessionRepository, times(2)).save(any());

        // Second run: repositories now return nothing -> fully idempotent.
        when(sessionRepository.findByCreatedAtBeforeAndCapturedPhotoPathIsNotNull(any()))
                .thenReturn(new ArrayList<>());
        when(sessionRepository.findByCreatedAtBeforeAndCapturedPhotoPathsIsNotNull(any()))
                .thenReturn(new ArrayList<>());
        PurgeReport r2 = service.runRetention(false).get(0);
        assertEquals(0, r2.getSessionsScanned());
        assertEquals(0, r2.getPhotosDeleted());
        assertEquals(0, r2.getStorageDeleted());
        assertEquals(0, r2.getRowsCleared());
    }

    @Test
    void tenantRetentionDaysOverrideBeatsGlobalDefault() {
        Tenant tenant = new Tenant();
        tenant.setId(5L);
        tenant.setRetentionDays(7);
        when(tenantRepository.findByStatus(Tenant.TenantStatus.ACTIVE)).thenReturn(List.of(tenant));

        // Capture the cutoff passed to the session query: with a 7-day override
        // and NOW=2026-01-31 the cutoff must be 2026-01-24, not 2026-01-01 (30d).
        ArgumentCaptor<LocalDateTime> captor = ArgumentCaptor.forClass(LocalDateTime.class);
        service.runRetention(false);
        verify(sessionRepository)
                .findByCreatedAtBeforeAndCapturedPhotoPathIsNotNull(captor.capture());
        assertEquals(LocalDateTime.of(2026, 1, 24, 0, 0), captor.getValue());
    }

    @Test
    void runWithoutContextIteratesAllActiveTenants() {
        Tenant t1 = new Tenant();
        t1.setId(1L);
        Tenant t2 = new Tenant();
        t2.setId(2L);
        t2.setRetentionDays(10);
        when(tenantRepository.findByStatus(Tenant.TenantStatus.ACTIVE)).thenReturn(List.of(t1, t2));

        List<PurgeReport> reports = service.runRetention(true);

        assertEquals(2, reports.size());
        assertEquals(1L, reports.get(0).getTenantId());
        assertEquals(2L, reports.get(1).getTenantId());
        verify(purgeReportRepository, times(2)).save(any(PurgeReport.class));
    }

    @Test
    void storageFailureCountsErrorAndStillClearsRemainingPaths() throws Exception {
        AttendanceSession s = expiredSession(3L, "captures/gone.jpg", "captures/ok.jpg");
        when(sessionRepository.findByCreatedAtBeforeAndCapturedPhotoPathIsNotNull(any()))
                .thenReturn(new ArrayList<>(List.of(s)));
        when(sessionRepository.findByCreatedAtBeforeAndCapturedPhotoPathsIsNotNull(any()))
                .thenReturn(new ArrayList<>());
        when(storageService.exists("captures/gone.jpg")).thenThrow(new java.io.IOException("boom"));
        when(storageService.exists("captures/ok.jpg")).thenReturn(true);
        TenantContext.set(5L, "INSTITUTION_ADMIN");

        PurgeReport r = service.runRetention(false).get(0);

        assertEquals(1, r.getErrors());
        assertEquals(1, r.getStorageDeleted());
        assertEquals(1, r.getRowsCleared());
        assertNull(s.getCapturedPhotoPath());
        assertNull(s.getCapturedPhotoPaths());
    }
}
