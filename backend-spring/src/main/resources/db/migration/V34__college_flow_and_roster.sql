ALTER TABLE public.attendance_records DROP CONSTRAINT IF EXISTS attendance_records_status_check;
ALTER TABLE public.attendance_records ADD CONSTRAINT attendance_records_status_check
  CHECK (status::text = ANY (ARRAY['PRESENT','ABSENT','REVIEW','LATE','ON_DUTY','APPROVED_LEAVE']::text[]));

CREATE TABLE public.institution_settings (
  tenant_id BIGINT PRIMARY KEY REFERENCES public.tenants(id) ON DELETE CASCADE,
  lectures_per_day INTEGER NOT NULL DEFAULT 8 CHECK (lectures_per_day BETWEEN 1 AND 24),
  attendance_warning_percent NUMERIC(5,2) NOT NULL DEFAULT 65.00
    CHECK (attendance_warning_percent BETWEEN 0 AND 100),
  on_duty_as_present BOOLEAN NOT NULL DEFAULT TRUE,
  updated_at TIMESTAMP NOT NULL DEFAULT now()
);

CREATE TABLE public.class_roster_entries (
  id BIGSERIAL PRIMARY KEY,
  tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  class_section_id BIGINT NOT NULL,
  student_id BIGINT NOT NULL,
  entry_type VARCHAR(16) NOT NULL DEFAULT 'REGULAR'
    CHECK (entry_type IN ('REGULAR','VISITING','LAB_BATCH')),
  lab_batch VARCHAR(64),
  active BOOLEAN NOT NULL DEFAULT TRUE,
  created_at TIMESTAMP NOT NULL DEFAULT now(),
  CONSTRAINT class_roster_student_tenant_fk FOREIGN KEY (student_id, tenant_id)
    REFERENCES public.students(id, tenant_id) ON DELETE CASCADE,
  CONSTRAINT class_roster_section_fk FOREIGN KEY (class_section_id)
    REFERENCES public.class_sections(id) ON DELETE CASCADE,
  UNIQUE (tenant_id, class_section_id, student_id)
);
CREATE INDEX idx_class_roster_section ON public.class_roster_entries(tenant_id, class_section_id, active);

CREATE TABLE public.on_duty_events (
  id BIGSERIAL PRIMARY KEY,
  tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  title VARCHAR(160) NOT NULL CHECK (length(trim(title)) > 0),
  event_date DATE NOT NULL,
  whole_day BOOLEAN NOT NULL DEFAULT FALSE,
  created_by BIGINT,
  created_at TIMESTAMP NOT NULL DEFAULT now(),
  removed_at TIMESTAMP,
  CONSTRAINT on_duty_event_creator_fk FOREIGN KEY (created_by)
    REFERENCES public.users(id) ON DELETE SET NULL
);
CREATE INDEX idx_on_duty_events_tenant_date ON public.on_duty_events(tenant_id, event_date, removed_at);

CREATE TABLE public.on_duty_session_choices (
  event_id BIGINT NOT NULL REFERENCES public.on_duty_events(id) ON DELETE CASCADE,
  class_session_id BIGINT NOT NULL,
  tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  PRIMARY KEY (event_id, class_session_id),
  CONSTRAINT on_duty_session_fk FOREIGN KEY (class_session_id)
    REFERENCES public.class_sessions(id) ON DELETE CASCADE
);

CREATE TABLE public.on_duty_selections (
  id BIGSERIAL PRIMARY KEY,
  tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  event_id BIGINT NOT NULL,
  student_id BIGINT NOT NULL,
  teacher_id BIGINT NOT NULL,
  quota_limit INTEGER NOT NULL DEFAULT 0,
  removed_at TIMESTAMP,
  removed_by BIGINT,
  created_at TIMESTAMP NOT NULL DEFAULT now(),
  CONSTRAINT on_duty_selection_event_fk FOREIGN KEY (event_id)
    REFERENCES public.on_duty_events(id) ON DELETE CASCADE,
  CONSTRAINT on_duty_selection_student_tenant_fk FOREIGN KEY (student_id, tenant_id)
    REFERENCES public.students(id, tenant_id) ON DELETE CASCADE,
  CONSTRAINT on_duty_selection_teacher_tenant_fk FOREIGN KEY (teacher_id, tenant_id)
    REFERENCES public.users(id, tenant_id) ON DELETE CASCADE,
  CONSTRAINT uq_on_duty_student_event UNIQUE (tenant_id, event_id, student_id)
);
CREATE INDEX idx_on_duty_selection_teacher ON public.on_duty_selections(tenant_id, event_id, teacher_id, removed_at);

CREATE TABLE public.capture_photo_warnings (
  id BIGSERIAL PRIMARY KEY,
  tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
  attendance_session_id BIGINT,
  file_sha256 VARCHAR(64) NOT NULL,
  capture_time TIMESTAMP,
  lecture_time TIMESTAMP,
  warning_reason VARCHAR(100) NOT NULL,
  acknowledged BOOLEAN NOT NULL DEFAULT FALSE,
  created_by BIGINT,
  created_at TIMESTAMP NOT NULL DEFAULT now(),
  CONSTRAINT capture_warning_session_fk FOREIGN KEY (attendance_session_id)
    REFERENCES public.attendance_sessions(id) ON DELETE SET NULL,
  CONSTRAINT capture_warning_user_fk FOREIGN KEY (created_by)
    REFERENCES public.users(id) ON DELETE SET NULL
);
CREATE INDEX idx_capture_photo_warning_tenant ON public.capture_photo_warnings(tenant_id, acknowledged, created_at);
