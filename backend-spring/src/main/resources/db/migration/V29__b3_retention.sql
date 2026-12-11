-- B3 part 2: retention purge reports + per-tenant retention override.
-- tenants.retention_days NULL means "use the global privacy.retention-days default".

ALTER TABLE tenants
    ADD COLUMN IF NOT EXISTS retention_days INTEGER;

CREATE TABLE IF NOT EXISTS public.purge_reports (
    id               BIGSERIAL PRIMARY KEY,
    tenant_id        BIGINT      NOT NULL REFERENCES public.tenants(id),
    ran_at           TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    dry_run          BOOLEAN     NOT NULL DEFAULT FALSE,
    sessions_scanned INTEGER     NOT NULL DEFAULT 0,
    photos_deleted   INTEGER     NOT NULL DEFAULT 0,
    rows_cleared     INTEGER     NOT NULL DEFAULT 0,
    storage_deleted  INTEGER     NOT NULL DEFAULT 0,
    errors           INTEGER     NOT NULL DEFAULT 0,
    details          JSONB
);

CREATE INDEX IF NOT EXISTS idx_purge_reports_tenant_ran ON public.purge_reports (tenant_id, ran_at DESC);
