-- FIX 6 Phase 2: owner delete powers — soft delete + trash + hard purge.
-- deleted_at marks rows hidden for the 7-day trash window; trash_items tracks
-- each deletion for preview/undo/purge. Platform-level table (no tenant FK).

ALTER TABLE public.tenants          ADD COLUMN IF NOT EXISTS deleted_at timestamptz;
ALTER TABLE public.users            ADD COLUMN IF NOT EXISTS deleted_at timestamptz;
ALTER TABLE public.students         ADD COLUMN IF NOT EXISTS deleted_at timestamptz;
ALTER TABLE public.attendance_sessions ADD COLUMN IF NOT EXISTS deleted_at timestamptz;
ALTER TABLE public.attendance_records  ADD COLUMN IF NOT EXISTS deleted_at timestamptz;
ALTER TABLE public.payments         ADD COLUMN IF NOT EXISTS deleted_at timestamptz;
ALTER TABLE public.subscriptions    ADD COLUMN IF NOT EXISTS deleted_at timestamptz;

CREATE TABLE IF NOT EXISTS public.trash_items (
    id            bigserial PRIMARY KEY,
    entity_type   varchar(32)  NOT NULL,
    entity_id     bigint       NOT NULL,
    group_key     varchar(64),
    display_name  varchar(255),
    tenant_id     bigint,
    counts        jsonb        NOT NULL DEFAULT '{}'::jsonb,
    deleted_by    bigint,
    deleted_at    timestamptz  NOT NULL DEFAULT now(),
    purge_after   timestamptz  NOT NULL,
    status        varchar(16)  NOT NULL DEFAULT 'TRASHED'
);
CREATE INDEX IF NOT EXISTS idx_trash_items_status_purge ON public.trash_items (status, purge_after);
CREATE INDEX IF NOT EXISTS idx_trash_items_group ON public.trash_items (group_key);
