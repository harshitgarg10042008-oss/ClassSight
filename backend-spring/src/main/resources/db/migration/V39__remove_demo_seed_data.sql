-- V39: Remove all demo-seeded data so a fresh database contains no demo
-- accounts, demo institution, demo students or demo timetable rows.
-- Migrations V8/V9/V19 historically inserted demo rows; this migration
-- deletes everything belonging to the 'demo' tenant plus the known demo
-- accounts, in child-to-parent order to satisfy foreign keys.
-- Real-looking rows outside the demo tenant are kept.

DO $$
DECLARE
    v_demo BIGINT;
BEGIN
    SELECT id INTO v_demo FROM public.tenants WHERE slug = 'demo' LIMIT 1;
    IF v_demo IS NULL THEN
        RETURN;
    END IF;

    -- Self-referencing FKs first
    UPDATE public.class_sessions SET linked_session_id = NULL WHERE tenant_id = v_demo;
    UPDATE public.refresh_tokens SET parent_id = NULL WHERE tenant_id = v_demo;

    -- Leaf / dependent tables
    DELETE FROM public.webhook_deliveries        WHERE tenant_id = v_demo;
    DELETE FROM public.api_key_access_log        WHERE tenant_id = v_demo;
    DELETE FROM public.on_duty_session_choices   WHERE tenant_id = v_demo;
    DELETE FROM public.on_duty_selections        WHERE tenant_id = v_demo;
    DELETE FROM public.on_duty_teacher_quotas    WHERE tenant_id = v_demo;
    DELETE FROM public.on_duty_events            WHERE tenant_id = v_demo;
    DELETE FROM public.capture_photo_warnings     WHERE tenant_id = v_demo;
    DELETE FROM public.attendance_override_audit  WHERE tenant_id = v_demo;
    DELETE FROM public.attendance_disputes        WHERE tenant_id = v_demo;
    DELETE FROM public.late_capture_audit         WHERE tenant_id = v_demo;
    DELETE FROM public.attendance_records         WHERE tenant_id = v_demo;
    DELETE FROM public.erp_sync_audits            WHERE tenant_id = v_demo;
    DELETE FROM public.erp_sync_records           WHERE tenant_id = v_demo;
    DELETE FROM public.attendance_sessions        WHERE tenant_id = v_demo;
    DELETE FROM public.class_sessions             WHERE tenant_id = v_demo;
    DELETE FROM public.student_face_embeddings    WHERE tenant_id = v_demo;
    DELETE FROM public.student_leaves             WHERE tenant_id = v_demo;
    DELETE FROM public.guardian_links             WHERE tenant_id = v_demo;
    DELETE FROM public.portal_claim_requests      WHERE tenant_id = v_demo;
    DELETE FROM public.notification_dispatches    WHERE tenant_id = v_demo;
    DELETE FROM public.class_roster_entries       WHERE tenant_id = v_demo;
    DELETE FROM public.student_enrollments        WHERE tenant_id = v_demo;
    DELETE FROM public.student_import_batches     WHERE tenant_id = v_demo;
    DELETE FROM public.invites                    WHERE tenant_id = v_demo;
    DELETE FROM public.join_requests              WHERE tenant_id = v_demo;
    DELETE FROM public.teacher_leaves             WHERE tenant_id = v_demo;
    DELETE FROM public.timetable_slots            WHERE tenant_id = v_demo;
    DELETE FROM public.holidays                   WHERE tenant_id = v_demo;
    DELETE FROM public.faculty_subject_assignments WHERE tenant_id = v_demo;
    DELETE FROM public.academic_terms             WHERE tenant_id = v_demo;
    DELETE FROM public.cameras                    WHERE tenant_id = v_demo;
    DELETE FROM public.email_verification_tokens  WHERE tenant_id = v_demo;
    DELETE FROM public.password_reset_tokens      WHERE tenant_id = v_demo;
    DELETE FROM public.refresh_tokens             WHERE tenant_id = v_demo;
    DELETE FROM public.two_factor_challenges      WHERE tenant_id = v_demo;
    DELETE FROM public.user_totp                  WHERE tenant_id = v_demo;
    DELETE FROM public.auth_events                WHERE tenant_id = v_demo;
    -- audit_log is append-only; its tenant_id FK is ON DELETE CASCADE, so the
    -- final tenants DELETE below removes demo audit rows at trigger depth > 1.
    DELETE FROM public.plan_change_events         WHERE tenant_id = v_demo;
    DELETE FROM public.notification_preferences   WHERE tenant_id = v_demo;
    DELETE FROM public.email_outbox               WHERE tenant_id = v_demo;
    DELETE FROM public.api_keys                   WHERE tenant_id = v_demo;
    DELETE FROM public.webhook_endpoints          WHERE tenant_id = v_demo;
    DELETE FROM public.institution_settings       WHERE tenant_id = v_demo;
    DELETE FROM public.invoices                   WHERE tenant_id = v_demo;
    IF EXISTS (SELECT 1 FROM information_schema.tables
               WHERE table_schema = 'public' AND table_name = 'payments') THEN
        DELETE FROM public.payments               WHERE tenant_id = v_demo;
    END IF;
    DELETE FROM public.subscriptions              WHERE tenant_id = v_demo;
    DELETE FROM public.purge_reports              WHERE tenant_id = v_demo;

    -- TOTP recovery codes have no tenant_id; remove via demo users
    DELETE FROM public.totp_recovery_codes
    WHERE user_id IN (SELECT id FROM public.users WHERE tenant_id = v_demo);

    -- Core tenant data
    DELETE FROM public.students          WHERE tenant_id = v_demo;
    DELETE FROM public.class_sections    WHERE tenant_id = v_demo;
    DELETE FROM public.rooms             WHERE tenant_id = v_demo;
    DELETE FROM public.subjects          WHERE tenant_id = v_demo;

    -- Demo accounts that may exist without the demo tenant (legacy seeds).
    -- Scoped to the demo tenant or tenant-less rows so real accounts in real
    -- tenants are never touched.
    DELETE FROM public.users
    WHERE tenant_id = v_demo
       OR (tenant_id IS NULL AND (
            username IN ('admin', 'teacher', 'teacher2', 'teacher3', 'hod', 'DEMO001')
            OR email ILIKE '%@classsight.edu'
            OR email ILIKE '%@classsight.com'));

    DELETE FROM public.tenants WHERE id = v_demo;
END $$;
