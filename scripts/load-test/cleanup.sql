-- Removes all RTC_ load-test data. Tenant delete cascades to tenant-scoped
-- tables; attendance_sessions/audit_log cascade via tenant_id.
BEGIN;
DELETE FROM tenants WHERE slug = 'rtc-load';
COMMIT;
