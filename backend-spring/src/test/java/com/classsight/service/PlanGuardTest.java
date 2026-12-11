package com.classsight.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.classsight.entity.Subscription;
import com.classsight.repository.AttendanceSessionRepository;
import com.classsight.repository.AuditLogRepository;
import com.classsight.repository.CameraRepository;
import com.classsight.repository.ClassSectionRepository;
import com.classsight.repository.PlanChangeEventRepository;
import com.classsight.repository.RoomRepository;
import com.classsight.repository.StudentRepository;
import com.classsight.repository.SubscriptionRepository;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PlanGuardTest {
    private PlanService plans;

    @BeforeEach
    void setUp() {
        PlanCatalog catalog = mock(PlanCatalog.class);
        PlanCatalog.PlanDefinition testPlan = new PlanCatalog.PlanDefinition(
                "essential", "Test", "Test-only limits", List.of("FT01"),
                Map.of("students", 2, "monthlyCaptures", 3), Map.of());
        when(catalog.require("essential")).thenReturn(testPlan);
        when(catalog.hasFeature("essential", "FT01")).thenReturn(true);
        when(catalog.hasFeature("essential", "FT20")).thenReturn(false);
        Subscription subscription = new Subscription();
        subscription.setTenantId(811L);
        subscription.setPlanKey("essential");
        SubscriptionRepository subscriptions = mock(SubscriptionRepository.class);
        when(subscriptions.findByTenantId(811L)).thenReturn(Optional.of(subscription));
        plans = new PlanService(catalog, subscriptions, mock(PlanChangeEventRepository.class),
                mock(TenantRepository.class), mock(StudentRepository.class), mock(UserRepository.class),
                mock(RoomRepository.class), mock(CameraRepository.class), mock(ClassSectionRepository.class),
                mock(AttendanceSessionRepository.class),
                new AuditLogService(mock(AuditLogRepository.class), mock(UserRepository.class)));
        TenantContext.set(811L, "INSTITUTION_ADMIN");
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void overriddenLimitsAndFeaturesFailClosed() {
        plans.requireLimit("students", 1, 1);
        PlanViolationException limit = assertThrows(
                PlanViolationException.class, () -> plans.requireLimit("students", 2, 1));
        assertEquals("PLAN_LIMIT", limit.getCode());
        assertEquals("students", limit.getKey());
        assertEquals(2, limit.getLimit());

        PlanViolationException feature = assertThrows(
                PlanViolationException.class, () -> plans.requireFeature("FT20"));
        assertEquals("PLAN_FEATURE", feature.getCode());
        assertEquals("FT20", feature.getKey());
    }
}
