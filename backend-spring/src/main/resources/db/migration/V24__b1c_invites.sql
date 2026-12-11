-- B1c: institution invites. tenant_id NOT NULL; role limited to invitable roles
-- (PLATFORM_OWNER can never be invited).

CREATE TABLE IF NOT EXISTS public.invites (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
    email VARCHAR(320) NOT NULL,
    role VARCHAR(20) NOT NULL
        CONSTRAINT invites_role_check CHECK (role IN ('INSTITUTION_ADMIN', 'HOD', 'TEACHER', 'STUDENT')),
    token_hash CHAR(64) NOT NULL UNIQUE,
    invited_by BIGINT REFERENCES public.users(id) ON DELETE SET NULL,
    expires_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CONSTRAINT invites_status_check CHECK (status IN ('PENDING', 'ACCEPTED', 'REVOKED', 'EXPIRED')),
    accepted_at TIMESTAMP(6) WITHOUT TIME ZONE,
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_invites_tenant_status ON public.invites (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_invites_email ON public.invites (email);
CREATE INDEX IF NOT EXISTS idx_invites_tenant_email_status ON public.invites (tenant_id, email, status);
