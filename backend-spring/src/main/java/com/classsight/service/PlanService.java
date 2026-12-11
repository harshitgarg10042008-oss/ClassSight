package com.classsight.service;

import com.classsight.entity.PlanChangeEvent;
import com.classsight.entity.Subscription;
import com.classsight.entity.Tenant;
import com.classsight.repository.CameraRepository;
import com.classsight.repository.ClassSectionRepository;
import com.classsight.repository.PlanChangeEventRepository;
import com.classsight.repository.RoomRepository;
import com.classsight.repository.StudentRepository;
import com.classsight.repository.SubscriptionRepository;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import com.classsight.security.TenantContext;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PlanService {
    private static final Set<String> TEACHER_ROLES = Set.of("TEACHER", "HOD");

    private final PlanCatalog catalog;
    private final SubscriptionRepository subscriptions;
    private final PlanChangeEventRepository changeEvents;
    private final TenantRepository tenants;
    private final StudentRepository students;
    private final UserRepository users;
    private final RoomRepository rooms;
    private final CameraRepository cameras;
    private final ClassSectionRepository classSections;
    private final com.classsight.repository.AttendanceSessionRepository attendanceSessions;
    private final AuditLogService auditLog;

    public PlanService(PlanCatalog catalog, SubscriptionRepository subscriptions,
                       PlanChangeEventRepository changeEvents, TenantRepository tenants,
                       StudentRepository students, UserRepository users, RoomRepository rooms,
                       CameraRepository cameras, ClassSectionRepository classSections,
                       com.classsight.repository.AttendanceSessionRepository attendanceSessions,
                       AuditLogService auditLog) {
        this.catalog = catalog;
        this.subscriptions = subscriptions;
        this.changeEvents = changeEvents;
        this.tenants = tenants;
        this.students = students;
        this.users = users;
        this.rooms = rooms;
        this.cameras = cameras;
        this.classSections = classSections;
        this.attendanceSessions = attendanceSessions;
        this.auditLog = auditLog;
    }

    @Transactional
    public Subscription initializeTenant(Long tenantId, String planKey) {
        return TenantContext.callWithTenant(tenantId, () -> subscriptions.findByTenantId(tenantId)
                .orElseGet(() -> {
                    Subscription subscription = new Subscription();
                    subscription.setTenantId(tenantId);
                    subscription.setPlanKey(catalog.require(planKey).key());
                    subscription.setStatus("TRIAL");
                    subscription.setPeriodStart(LocalDateTime.now());
                    return subscriptions.save(subscription);
                }));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> currentPlan() {
        Long tenantId = TenantContext.requireTenantId();
        Tenant tenant = tenants.findById(tenantId).orElseThrow();
        Subscription subscription = subscriptions.findByTenantId(tenantId).orElse(null);
        String planKey = subscription == null ? tenant.getPlanKey() : subscription.getPlanKey();
        PlanCatalog.PlanDefinition plan = catalog.require(planKey);
        Map<String, Object> usage = usage(tenantId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("plan", Map.of(
                "key", plan.key(),
                "name", plan.name(),
                "description", plan.description(),
                "features", plan.features(),
                "limits", plan.limits(),
                "prices", plan.prices()));
        result.put("featureCatalog", catalog.featureCatalog());
        result.put("status", subscription == null ? "TRIAL" : subscription.getStatus());
        result.put("periodStart", subscription == null ? null : subscription.getPeriodStart());
        result.put("periodEnd", subscription == null ? null : subscription.getPeriodEnd());
        result.put("usage", usage);
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> usage(Long tenantId) {
        return TenantContext.callWithTenant(tenantId, () -> {
            YearMonth month = YearMonth.now();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("students", students.count());
            result.put("teachers", users.countByTenantIdAndRoleIn(tenantId,
                    TEACHER_ROLES.stream().map(com.classsight.entity.User.Role::valueOf).toList()));
            result.put("rooms", rooms.count());
            result.put("cameras", cameras.count());
            result.put("monthlyCaptures", attendanceSessions.countBySessionTypeAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                    com.classsight.entity.AttendanceSession.SessionType.ATTENDANCE,
                    month.atDay(1).atStartOfDay(), month.plusMonths(1).atDay(1).atStartOfDay()));
            Tenant tenant = tenants.findById(tenantId).orElse(null);
            Integer retentionLimit = catalog.require(effectivePlanKey(tenantId)).limits().get("retentionDays");
            Integer retentionDays = tenant == null ? null : tenant.getRetentionDays();
            if (retentionDays == null) retentionDays = retentionLimit == null ? 30 : retentionLimit;
            if (retentionLimit != null) retentionDays = Math.min(retentionDays, retentionLimit);
            result.put("retentionDays", retentionDays);
            return result;
        });
    }

    public Integer retentionDaysLimit(Long tenantId) {
        return TenantContext.callWithTenant(tenantId, () ->
                catalog.require(effectivePlanKey(tenantId)).limits().get("retentionDays"));
    }

    public void requireFeature(String feature) {
        Long tenantId = TenantContext.requireTenantId();
        String planKey = effectivePlanKey(tenantId);
        if (!catalog.hasFeature(planKey, feature)) {
            throw new PlanViolationException("PLAN_FEATURE", feature, null);
        }
    }

    public void requireLimit(String key, long used, long addition) {
        Long tenantId = TenantContext.requireTenantId();
        Integer limit = catalog.require(effectivePlanKey(tenantId)).limits().get(key);
        if (limit != null && used + addition > limit) {
            throw new PlanViolationException("PLAN_LIMIT", key, limit);
        }
    }

    public void enforce(String limitKey, long currentUsage, String feature) {
        if (feature != null) requireFeature(feature);
        requireLimit(limitKey, currentUsage, 1);
    }

    public void enforceResource(String limitKey, String feature) {
        Long tenantId = TenantContext.requireTenantId();
        if (feature != null) requireFeature(feature);
        Object current = usage(tenantId).get(limitKey);
        requireLimit(limitKey, current instanceof Number number ? number.longValue() : 0L, 1L);
    }

    public void enforceCapture() {
        requireFeature("FT01");
        Long tenantId = TenantContext.requireTenantId();
        Object current = usage(tenantId).get("monthlyCaptures");
        requireLimit("monthlyCaptures", current instanceof Number number ? number.longValue() : 0L, 1L);
    }

    @Transactional
    public void changePlan(Long tenantId, String planKey, String status, Long actorUserId, String reason, String ip) {
        catalog.require(planKey);
        if (!Set.of("TRIAL", "ACTIVE", "PAST_DUE", "CANCELED").contains(status)) {
            throw new IllegalArgumentException("Unsupported subscription status");
        }
        Tenant tenant = tenants.findById(tenantId).orElseThrow();
        String previousPlan = tenant.getPlanKey();
        TenantContext.runWithTenant(tenantId, () -> {
            Subscription subscription = subscriptions.findByTenantId(tenantId).orElseGet(() -> {
                Subscription created = new Subscription();
                created.setTenantId(tenantId);
                return created;
            });
            String previousStatus = subscription.getStatus();
            subscription.setPlanKey(planKey);
            subscription.setStatus(status);
            tenant.setPlanKey(planKey);
            tenants.save(tenant);
            subscriptions.save(subscription);
            PlanChangeEvent event = new PlanChangeEvent();
            event.setTenantId(tenantId);
            event.setActorUserId(actorUserId);
            event.setPreviousPlanKey(previousPlan);
            event.setNewPlanKey(planKey);
            event.setPreviousStatus(previousStatus);
            event.setNewStatus(status);
            event.setReason(reason == null ? null : reason.substring(0, Math.min(256, reason.length())));
            changeEvents.save(event);
            auditLog.record(tenantId, actorUserId, "PLAN_CHANGED", "tenant", tenantId,
                    Map.of("planKey", planKey, "status", status), ip);
        });
    }

    private String effectivePlanKey(Long tenantId) {
        return TenantContext.callWithTenant(tenantId, () -> subscriptions.findByTenantId(tenantId)
                .map(Subscription::getPlanKey)
                .orElseGet(() -> tenants.findById(tenantId).orElseThrow().getPlanKey()));
    }
}
