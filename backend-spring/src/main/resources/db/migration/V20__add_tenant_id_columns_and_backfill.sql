-- B1a: Add nullable tenant_id to users and all 21 tenant-owned tables, then backfill to Demo Institution.

ALTER TABLE public.users ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.rooms ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.cameras ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.subjects ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.class_sections ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.faculty_subject_assignments ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.students ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.student_face_embeddings ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.student_enrollments ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.attendance_sessions ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.attendance_records ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.erp_sync_records ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.erp_sync_audits ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.academic_terms ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.holidays ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.timetable_slots ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.class_sessions ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.teacher_leaves ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.late_capture_audit ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.attendance_disputes ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.attendance_override_audit ADD COLUMN IF NOT EXISTS tenant_id BIGINT;
ALTER TABLE public.student_leaves ADD COLUMN IF NOT EXISTS tenant_id BIGINT;

DO $$
DECLARE
    demo_tenant_id BIGINT;
BEGIN
    SELECT id INTO demo_tenant_id FROM public.tenants WHERE slug = 'demo';
    IF demo_tenant_id IS NULL THEN
        RAISE EXCEPTION 'Seed tenant "demo" not found';
    END IF;

    UPDATE public.users SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL AND role <> 'PLATFORM_OWNER';
    UPDATE public.rooms SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.cameras SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.subjects SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.class_sections SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.faculty_subject_assignments SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.students SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.student_face_embeddings SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.student_enrollments SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.attendance_sessions SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.attendance_records SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.erp_sync_records SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.erp_sync_audits SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.academic_terms SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.holidays SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.timetable_slots SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.class_sessions SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.teacher_leaves SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.late_capture_audit SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.attendance_disputes SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.attendance_override_audit SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
    UPDATE public.student_leaves SET tenant_id = demo_tenant_id WHERE tenant_id IS NULL;
END $$;
