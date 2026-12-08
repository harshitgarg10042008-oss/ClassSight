package com.classsight.security;

import com.classsight.entity.AttendanceRecord;
import com.classsight.entity.AttendanceSession;
import com.classsight.entity.Room;
import com.classsight.entity.TenantEntityListener;
import com.classsight.entity.User;
import com.classsight.exception.ResourceNotFoundException;
import com.classsight.repository.AttendanceSessionRepository;
import com.classsight.repository.support.TenantAwareJpaRepositoryImpl;
import com.classsight.service.AttendanceReviewService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.support.JpaEntityInformation;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TenantScopingUnitTest {

    @AfterEach
    void cleanUp() {
        TenantContext.clear();
    }

    @Test
    void tenantContextIsolatesAndRestoresNesting() {
        assertFalse(TenantContext.isActive());
        assertNull(TenantContext.getEffectiveTenantId());

        TenantContext.set(1L, "TEACHER");
        assertTrue(TenantContext.isActive());
        assertEquals(1L, TenantContext.getCurrentTenantId());
        assertEquals(1L, TenantContext.getEffectiveTenantId());

        TenantContext.runWithTenant(2L, () -> assertEquals(2L, TenantContext.getCurrentTenantId()));
        assertEquals(1L, TenantContext.getCurrentTenantId());

        TenantContext.set(null, "PLATFORM_OWNER");
        assertTrue(TenantContext.isActive());
        assertNull(TenantContext.getCurrentTenantId());
        assertEquals(TenantContext.NO_TENANT_SENTINEL, TenantContext.getEffectiveTenantId());
    }

    @Test
    void tenantGuardThrowsNotFoundForCrossTenantAndPlatformOwner() {
        TenantContext.set(1L, "TEACHER");
        assertTrue(TenantGuard.matchesCurrentTenant(1L));
        assertFalse(TenantGuard.matchesCurrentTenant(2L));
        assertThrows(ResourceNotFoundException.class, () -> TenantGuard.requireSameTenant(2L, "Room"));

        TenantContext.set(null, "PLATFORM_OWNER");
        assertFalse(TenantGuard.matchesCurrentTenant(1L));
        assertThrows(ResourceNotFoundException.class, () -> TenantGuard.requireSameTenant(1L, "Room"));
    }

    @Test
    void entityListenerAssignsTenantOnPersistAndRejectsCrossTenantWrite() {
        TenantEntityListener listener = new TenantEntityListener();
        Room room = new Room();
        room.setName("Room A");

        assertThrows(IllegalStateException.class, () -> listener.assignTenantOnInsert(room));

        TenantContext.set(null, "PLATFORM_OWNER");
        assertThrows(ResourceNotFoundException.class, () -> listener.assignTenantOnInsert(room));

        TenantContext.set(7L, "INSTITUTION_ADMIN");
        listener.assignTenantOnInsert(room);
        assertEquals(7L, room.getTenantId());

        TenantContext.set(8L, "INSTITUTION_ADMIN");
        assertThrows(ResourceNotFoundException.class, () -> listener.verifyTenantOnUpdate(room));
    }

    @Test
    void jwtUtilEmbedsTenantAndRoleClaims() {
        JwtUtil jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "secret", "test-jwt-secret-key-that-is-at-least-32-bytes-long");

        User teacher = new User();
        teacher.setUsername("t_demo");
        teacher.setRole(User.Role.TEACHER);
        teacher.setTenantId(1L);

        String token = jwtUtil.generateToken(teacher);
        assertEquals("t_demo", jwtUtil.getUsernameFromToken(token));
        assertEquals(1L, jwtUtil.getTenantIdFromToken(token));
        assertEquals("TEACHER", jwtUtil.getRoleFromToken(token));

        User owner = new User();
        owner.setUsername("platform_owner");
        owner.setRole(User.Role.PLATFORM_OWNER);
        owner.setTenantId(null);

        String ownerToken = jwtUtil.generateToken(owner);
        assertNull(jwtUtil.getTenantIdFromToken(ownerToken));
        assertEquals("PLATFORM_OWNER", jwtUtil.getRoleFromToken(ownerToken));
    }

    @Test
    @SuppressWarnings("unchecked")
    void tenantAwareRepositoryHidesForeignTenantByIdAndDetaches() {
        JpaEntityInformation<Room, Long> info = mock(JpaEntityInformation.class);
        when(info.getJavaType()).thenReturn(Room.class);
        EntityManager em = mock(EntityManager.class);
        jakarta.persistence.EntityManagerFactory emf = mock(jakarta.persistence.EntityManagerFactory.class);
        org.hibernate.Session session = mock(org.hibernate.Session.class);
        org.hibernate.Filter filter = mock(org.hibernate.Filter.class);
        when(em.getEntityManagerFactory()).thenReturn(emf);
        when(em.unwrap(org.hibernate.Session.class)).thenReturn(session);
        when(session.enableFilter("tenantFilter")).thenReturn(filter);

        Room foreignRoom = new Room();
        foreignRoom.setId(99L);
        foreignRoom.setTenantId(2L);
        foreignRoom.setName("Foreign Room");
        when(em.find(Room.class, 99L)).thenReturn(foreignRoom);

        TenantAwareJpaRepositoryImpl<Room, Long> repo = new TenantAwareJpaRepositoryImpl<>(info, em);

        TenantContext.set(1L, "TEACHER");
        assertTrue(repo.findById(99L).isEmpty());
        assertFalse(repo.existsById(99L));
        verify(em, atLeastOnce()).detach(foreignRoom);

        TenantContext.set(2L, "TEACHER");
        assertTrue(repo.findById(99L).isPresent());
    }

    @Test
    void reviewServiceThrowsNotFoundForCrossTenantSession() {
        AttendanceSessionRepository sessionRepo = mock(AttendanceSessionRepository.class);
        AttendanceReviewService service = new AttendanceReviewService(sessionRepo);

        User tenantBAdmin = new User();
        tenantBAdmin.setId(20L);
        tenantBAdmin.setUsername("admin_b");
        tenantBAdmin.setRole(User.Role.INSTITUTION_ADMIN);
        tenantBAdmin.setTenantId(2L);

        User tenantATeacher = new User();
        tenantATeacher.setId(10L);
        tenantATeacher.setUsername("teacher_a");
        tenantATeacher.setRole(User.Role.TEACHER);
        tenantATeacher.setTenantId(1L);

        AttendanceSession sessionA = new AttendanceSession();
        sessionA.setId(44L);
        sessionA.setTenantId(1L);
        sessionA.setFaculty(tenantATeacher);
        sessionA.setStatus(AttendanceSession.SessionStatus.REVIEW_REQUIRED);
        sessionA.getAttendanceRecords().add(new AttendanceRecord());

        when(sessionRepo.findById(44L)).thenReturn(Optional.of(sessionA));

        TenantContext.set(2L, "INSTITUTION_ADMIN");
        assertThrows(ResourceNotFoundException.class, () -> service.getReview(44L, tenantBAdmin));
        assertThrows(ResourceNotFoundException.class, () -> service.assertCanReview(44L, tenantBAdmin));
        assertThrows(ResourceNotFoundException.class, () -> service.submitReview(44L, tenantBAdmin, List.of()));
    }
}
