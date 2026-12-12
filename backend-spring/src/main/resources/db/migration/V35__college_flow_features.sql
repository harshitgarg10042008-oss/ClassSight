-- College flow features: class teacher assignment, extended student profile
-- fields for bulk import, two-step leave approval, attendance conflict flags
-- and bulk-import undo bookkeeping.

ALTER TABLE public.class_sections
  ADD COLUMN IF NOT EXISTS class_teacher_id BIGINT
    REFERENCES public.users(id) ON DELETE SET NULL;

ALTER TABLE public.students
  ADD COLUMN IF NOT EXISTS branch VARCHAR(64),
  ADD COLUMN IF NOT EXISTS year_of_study VARCHAR(16),
  ADD COLUMN IF NOT EXISTS student_phone VARCHAR(32),
  ADD COLUMN IF NOT EXISTS parent_name VARCHAR(160),
  ADD COLUMN IF NOT EXISTS parent_phone VARCHAR(32);

ALTER TABLE public.student_leaves
  ADD COLUMN IF NOT EXISTS approval_stage VARCHAR(24) NOT NULL DEFAULT 'CLASS_TEACHER';

ALTER TABLE public.attendance_records
  ADD COLUMN IF NOT EXISTS conflict_flag VARCHAR(50);

ALTER TABLE public.attendance_sessions
  ADD COLUMN IF NOT EXISTS file_sha256 VARCHAR(64);
CREATE INDEX IF NOT EXISTS idx_attendance_sessions_file_sha
  ON public.attendance_sessions(tenant_id, file_sha256);

CREATE TABLE IF NOT EXISTS public.on_duty_teacher_quotas (
  event_id BIGINT NOT NULL REFERENCES public.on_duty_events(id) ON DELETE CASCADE,
  teacher_id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  quota INTEGER NOT NULL DEFAULT 0 CHECK (quota >= 0),
  PRIMARY KEY (event_id, teacher_id),
  CONSTRAINT odtq_teacher_fk FOREIGN KEY (teacher_id, tenant_id)
    REFERENCES public.users(id, tenant_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS public.student_import_batches (
  id BIGSERIAL PRIMARY KEY,
  tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  actor_username VARCHAR(120) NOT NULL,
  filename VARCHAR(255),
  status VARCHAR(16) NOT NULL DEFAULT 'COMMITTED'
    CHECK (status IN ('COMMITTED','UNDONE')),
  created_student_ids TEXT NOT NULL DEFAULT '',
  created_roster_entry_ids TEXT NOT NULL DEFAULT '',
  row_count INTEGER NOT NULL DEFAULT 0,
  created_at TIMESTAMP NOT NULL DEFAULT now(),
  undone_at TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_import_batches_tenant
  ON public.student_import_batches(tenant_id, created_at);
