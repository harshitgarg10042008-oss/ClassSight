-- B1a: Enforce NOT NULL, foreign keys, indexes, users tenant check, and tenant-scoped unique constraints.

-- 1. NOT NULL on strictly tenant-owned tables (users remains nullable only for PLATFORM_OWNER)
ALTER TABLE public.rooms ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.cameras ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.subjects ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.class_sections ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.faculty_subject_assignments ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.students ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.student_face_embeddings ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.student_enrollments ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.attendance_sessions ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.attendance_records ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.erp_sync_records ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.erp_sync_audits ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.academic_terms ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.holidays ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.timetable_slots ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.class_sessions ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.teacher_leaves ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.late_capture_audit ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.attendance_disputes ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.attendance_override_audit ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE public.student_leaves ALTER COLUMN tenant_id SET NOT NULL;

-- 2. users check constraint: tenant_id required for all roles except PLATFORM_OWNER
ALTER TABLE public.users DROP CONSTRAINT IF EXISTS users_tenant_required_check;
ALTER TABLE public.users
    ADD CONSTRAINT users_tenant_required_check CHECK (role = 'PLATFORM_OWNER' OR tenant_id IS NOT NULL);

-- 3. Foreign keys to tenants(id)
ALTER TABLE public.users
    ADD CONSTRAINT fk_users_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.rooms
    ADD CONSTRAINT fk_rooms_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.cameras
    ADD CONSTRAINT fk_cameras_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.subjects
    ADD CONSTRAINT fk_subjects_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.class_sections
    ADD CONSTRAINT fk_class_sections_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.faculty_subject_assignments
    ADD CONSTRAINT fk_fsa_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.students
    ADD CONSTRAINT fk_students_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.student_face_embeddings
    ADD CONSTRAINT fk_sfe_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.student_enrollments
    ADD CONSTRAINT fk_student_enrollments_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.attendance_sessions
    ADD CONSTRAINT fk_attendance_sessions_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.attendance_records
    ADD CONSTRAINT fk_attendance_records_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.erp_sync_records
    ADD CONSTRAINT fk_erp_sync_records_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.erp_sync_audits
    ADD CONSTRAINT fk_erp_sync_audits_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.academic_terms
    ADD CONSTRAINT fk_academic_terms_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.holidays
    ADD CONSTRAINT fk_holidays_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.timetable_slots
    ADD CONSTRAINT fk_timetable_slots_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.class_sessions
    ADD CONSTRAINT fk_class_sessions_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.teacher_leaves
    ADD CONSTRAINT fk_teacher_leaves_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.late_capture_audit
    ADD CONSTRAINT fk_late_capture_audit_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.attendance_disputes
    ADD CONSTRAINT fk_attendance_disputes_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.attendance_override_audit
    ADD CONSTRAINT fk_attendance_override_audit_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);
ALTER TABLE public.student_leaves
    ADD CONSTRAINT fk_student_leaves_tenant FOREIGN KEY (tenant_id) REFERENCES public.tenants(id);

-- 4. Tenant indexes
CREATE INDEX IF NOT EXISTS idx_users_tenant_id ON public.users (tenant_id);
CREATE INDEX IF NOT EXISTS idx_rooms_tenant_id ON public.rooms (tenant_id);
CREATE INDEX IF NOT EXISTS idx_cameras_tenant_id ON public.cameras (tenant_id);
CREATE INDEX IF NOT EXISTS idx_subjects_tenant_id ON public.subjects (tenant_id);
CREATE INDEX IF NOT EXISTS idx_class_sections_tenant_id ON public.class_sections (tenant_id);
CREATE INDEX IF NOT EXISTS idx_fsa_tenant_id ON public.faculty_subject_assignments (tenant_id);
CREATE INDEX IF NOT EXISTS idx_students_tenant_id ON public.students (tenant_id);
CREATE INDEX IF NOT EXISTS idx_sfe_tenant_id ON public.student_face_embeddings (tenant_id);
CREATE INDEX IF NOT EXISTS idx_student_enrollments_tenant_id ON public.student_enrollments (tenant_id);
CREATE INDEX IF NOT EXISTS idx_attendance_sessions_tenant_id ON public.attendance_sessions (tenant_id);
CREATE INDEX IF NOT EXISTS idx_attendance_records_tenant_id ON public.attendance_records (tenant_id);
CREATE INDEX IF NOT EXISTS idx_erp_sync_records_tenant_id ON public.erp_sync_records (tenant_id);
CREATE INDEX IF NOT EXISTS idx_erp_sync_audits_tenant_id ON public.erp_sync_audits (tenant_id);
CREATE INDEX IF NOT EXISTS idx_academic_terms_tenant_id ON public.academic_terms (tenant_id);
CREATE INDEX IF NOT EXISTS idx_holidays_tenant_id ON public.holidays (tenant_id);
CREATE INDEX IF NOT EXISTS idx_timetable_slots_tenant_id ON public.timetable_slots (tenant_id);
CREATE INDEX IF NOT EXISTS idx_class_sessions_tenant_id ON public.class_sessions (tenant_id);
CREATE INDEX IF NOT EXISTS idx_teacher_leaves_tenant_id ON public.teacher_leaves (tenant_id);
CREATE INDEX IF NOT EXISTS idx_late_capture_audit_tenant_id ON public.late_capture_audit (tenant_id);
CREATE INDEX IF NOT EXISTS idx_attendance_disputes_tenant_id ON public.attendance_disputes (tenant_id);
CREATE INDEX IF NOT EXISTS idx_attendance_override_audit_tenant_id ON public.attendance_override_audit (tenant_id);
CREATE INDEX IF NOT EXISTS idx_student_leaves_tenant_id ON public.student_leaves (tenant_id);

-- 5. Composite per-tenant unique constraints / indexes
ALTER TABLE public.rooms DROP CONSTRAINT IF EXISTS uk_1kuqhbfxed2e8t571uo82n545;
ALTER TABLE public.rooms ADD CONSTRAINT uk_rooms_tenant_name UNIQUE (tenant_id, name);

ALTER TABLE public.subjects DROP CONSTRAINT IF EXISTS uk_rg7x1lyii7kdyycw98d45vep5;
ALTER TABLE public.subjects ADD CONSTRAINT uk_subjects_tenant_code UNIQUE (tenant_id, code);

ALTER TABLE public.class_sections DROP CONSTRAINT IF EXISTS uk_36llb4qsuww02pb37t7ad1ani;
ALTER TABLE public.class_sections ADD CONSTRAINT uk_class_sections_tenant_name UNIQUE (tenant_id, name);

ALTER TABLE public.students DROP CONSTRAINT IF EXISTS uk_kmd86jf46110c60b412tjt2bg;
ALTER TABLE public.students ADD CONSTRAINT uk_students_tenant_roll UNIQUE (tenant_id, roll_number);

ALTER TABLE public.student_enrollments DROP CONSTRAINT IF EXISTS student_enrollments_student_id_class_section_id_subject_id_key;
ALTER TABLE public.student_enrollments ADD CONSTRAINT uk_student_enrollments_tenant_tuple UNIQUE (tenant_id, student_id, class_section_id, subject_id);

ALTER TABLE public.erp_sync_records DROP CONSTRAINT IF EXISTS uk_erp_sync_session;
ALTER TABLE public.erp_sync_records DROP CONSTRAINT IF EXISTS uk_sck0ibkd4prsmtbvnjyg4ebay;
ALTER TABLE public.erp_sync_records ADD CONSTRAINT uk_erp_sync_records_tenant_session UNIQUE (tenant_id, session_id);

DROP INDEX IF EXISTS public.academic_terms_active_unique;
CREATE UNIQUE INDEX academic_terms_tenant_active_unique ON public.academic_terms (tenant_id) WHERE (active = true);

DROP INDEX IF EXISTS public.holidays_term_date_unique;
CREATE UNIQUE INDEX holidays_tenant_term_date_unique ON public.holidays (tenant_id, COALESCE(term_id, (0)::bigint), date);
