-- B1b: Evolve refresh_tokens for rotation/family reuse detection, add user lockout columns, and create auth_events.

-- 1. Evolve refresh_tokens (V10 baseline has id, user_id, token_hash, expires_at, revoked_at, created_at)
ALTER TABLE public.refresh_tokens
    ADD COLUMN IF NOT EXISTS tenant_id BIGINT REFERENCES public.tenants(id) ON DELETE CASCADE,
    ADD COLUMN IF NOT EXISTS family_id UUID NOT NULL DEFAULT gen_random_uuid(),
    ADD COLUMN IF NOT EXISTS parent_id BIGINT REFERENCES public.refresh_tokens(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS issued_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT now(),
    ADD COLUMN IF NOT EXISTS used_at TIMESTAMP(6) WITHOUT TIME ZONE,
    ADD COLUMN IF NOT EXISTS revoked_reason VARCHAR(64),
    ADD COLUMN IF NOT EXISTS user_agent VARCHAR(512),
    ADD COLUMN IF NOT EXISTS ip VARCHAR(64);

CREATE INDEX IF NOT EXISTS idx_refresh_tokens_family_id ON public.refresh_tokens (family_id);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_tenant_id ON public.refresh_tokens (tenant_id);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_parent_id ON public.refresh_tokens (parent_id);

-- 2. Account lockout columns on users
ALTER TABLE public.users
    ADD COLUMN IF NOT EXISTS failed_login_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS last_failed_login_at TIMESTAMP(6) WITHOUT TIME ZONE,
    ADD COLUMN IF NOT EXISTS locked_until TIMESTAMP(6) WITHOUT TIME ZONE;

-- 3. Security events ledger (tenant_id nullable for PLATFORM_OWNER or unknown-user failures; reads are tenant-scoped)
CREATE TABLE IF NOT EXISTS public.auth_events (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT REFERENCES public.tenants(id) ON DELETE CASCADE,
    user_id BIGINT REFERENCES public.users(id) ON DELETE CASCADE,
    username_attempted VARCHAR(255),
    type VARCHAR(32) NOT NULL CONSTRAINT auth_events_type_check CHECK (
        type IN ('LOGIN_OK', 'LOGIN_FAIL', 'LOCKED', 'UNLOCKED', 'REFRESH', 'REFRESH_REUSE', 'LOGOUT', 'LOGOUT_ALL')
    ),
    ip VARCHAR(64),
    user_agent VARCHAR(512),
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_auth_events_tenant_created ON public.auth_events (tenant_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_auth_events_user_created ON public.auth_events (user_id, created_at DESC);
