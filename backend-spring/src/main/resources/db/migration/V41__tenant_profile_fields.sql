-- Owner console: institution profile fields used by platform-owner filters.
-- All columns nullable so existing tenants are unaffected.
ALTER TABLE tenants
    ADD COLUMN IF NOT EXISTS institution_type varchar(32),
    ADD COLUMN IF NOT EXISTS city varchar(120),
    ADD COLUMN IF NOT EXISTS state varchar(120);

CREATE INDEX IF NOT EXISTS idx_tenants_institution_type ON tenants (institution_type);
