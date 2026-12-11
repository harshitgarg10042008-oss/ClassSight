-- B4: linked student and guardian portals, outgoing webhooks, and external API keys.
ALTER TABLE public.users DROP CONSTRAINT IF EXISTS users_role_check;
ALTER TABLE public.users ADD CONSTRAINT users_role_check CHECK (
    role::text = ANY (ARRAY[
        'PLATFORM_OWNER', 'INSTITUTION_ADMIN', 'HOD', 'TEACHER', 'STUDENT', 'PARENT'
    ]::text[])
);

ALTER TABLE public.users ADD CONSTRAINT users_id_tenant_unique UNIQUE (id, tenant_id);
ALTER TABLE public.students ADD COLUMN user_id BIGINT;
ALTER TABLE public.students ADD CONSTRAINT students_user_id_fk
    FOREIGN KEY (user_id) REFERENCES public.users(id) ON DELETE SET NULL;
CREATE UNIQUE INDEX uq_students_tenant_user ON public.students (tenant_id, user_id)
    WHERE user_id IS NOT NULL;
ALTER TABLE public.students ADD CONSTRAINT students_id_tenant_unique UNIQUE (id, tenant_id);

ALTER TABLE public.invites DROP CONSTRAINT IF EXISTS invites_role_check;
ALTER TABLE public.invites ADD CONSTRAINT invites_role_check
    CHECK (role IN ('INSTITUTION_ADMIN', 'HOD', 'TEACHER', 'STUDENT', 'PARENT'));
ALTER TABLE public.invites ADD COLUMN student_id BIGINT REFERENCES public.students(id) ON DELETE SET NULL;
ALTER TABLE public.invites ADD COLUMN relation VARCHAR(40);

CREATE TABLE public.portal_claim_requests (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
    user_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    note VARCHAR(1000),
    requested_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now(),
    decided_at TIMESTAMP WITHOUT TIME ZONE,
    decided_by BIGINT REFERENCES public.users(id) ON DELETE SET NULL,
    CONSTRAINT portal_claim_user_tenant_fk FOREIGN KEY (user_id, tenant_id)
        REFERENCES public.users(id, tenant_id) ON DELETE CASCADE,
    CONSTRAINT portal_claim_student_tenant_fk FOREIGN KEY (student_id, tenant_id)
        REFERENCES public.students(id, tenant_id) ON DELETE CASCADE
);
CREATE UNIQUE INDEX uq_portal_claim_pending ON public.portal_claim_requests (tenant_id, user_id)
    WHERE status = 'PENDING';
CREATE INDEX idx_portal_claim_tenant_status ON public.portal_claim_requests (tenant_id, status, requested_at);

CREATE TABLE public.guardian_links (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
    parent_user_id BIGINT NOT NULL,
    student_id BIGINT NOT NULL,
    relation VARCHAR(40) NOT NULL DEFAULT 'GUARDIAN',
    guardian_consent_recorded BOOLEAN NOT NULL DEFAULT FALSE,
    verified_at TIMESTAMP WITHOUT TIME ZONE,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT guardian_parent_tenant_fk FOREIGN KEY (parent_user_id, tenant_id)
        REFERENCES public.users(id, tenant_id) ON DELETE CASCADE,
    CONSTRAINT guardian_student_tenant_fk FOREIGN KEY (student_id, tenant_id)
        REFERENCES public.students(id, tenant_id) ON DELETE CASCADE,
    CONSTRAINT guardian_links_unique UNIQUE (tenant_id, parent_user_id, student_id)
);
CREATE INDEX idx_guardian_links_parent ON public.guardian_links (tenant_id, parent_user_id);
CREATE INDEX idx_guardian_links_student ON public.guardian_links (tenant_id, student_id);

CREATE TABLE public.webhook_endpoints (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    url VARCHAR(2048) NOT NULL,
    secret_ciphertext BYTEA NOT NULL,
    secret_nonce BYTEA NOT NULL,
    secret_key_id VARCHAR(64) NOT NULL,
    events TEXT[] NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now(),
    updated_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now()
);
CREATE INDEX idx_webhook_endpoints_tenant_active ON public.webhook_endpoints (tenant_id, active);

CREATE TABLE public.webhook_deliveries (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
    endpoint_id BIGINT NOT NULL REFERENCES public.webhook_endpoints(id) ON DELETE CASCADE,
    event_name VARCHAR(80) NOT NULL,
    payload JSONB NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'DELIVERED', 'RETRY', 'FAILED')),
    attempts INTEGER NOT NULL DEFAULT 0,
    response_code INTEGER,
    next_retry_at TIMESTAMP WITHOUT TIME ZONE,
    last_error VARCHAR(500),
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now(),
    delivered_at TIMESTAMP WITHOUT TIME ZONE
);
CREATE INDEX idx_webhook_delivery_retry ON public.webhook_deliveries (status, next_retry_at, created_at);
CREATE INDEX idx_webhook_delivery_tenant ON public.webhook_deliveries (tenant_id, endpoint_id, created_at DESC);

CREATE TABLE public.api_keys (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    prefix VARCHAR(20) NOT NULL,
    key_hash VARCHAR(64) NOT NULL UNIQUE,
    scopes TEXT[] NOT NULL,
    created_by BIGINT REFERENCES public.users(id) ON DELETE SET NULL,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now(),
    last_used_at TIMESTAMP WITHOUT TIME ZONE,
    revoked_at TIMESTAMP WITHOUT TIME ZONE
);
CREATE INDEX idx_api_keys_tenant ON public.api_keys (tenant_id, revoked_at);

CREATE TABLE public.api_key_access_log (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
    api_key_id BIGINT REFERENCES public.api_keys(id) ON DELETE SET NULL,
    route VARCHAR(160) NOT NULL,
    status_code INTEGER NOT NULL,
    requested_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now()
);
CREATE INDEX idx_api_key_access_tenant_time ON public.api_key_access_log (tenant_id, requested_at DESC);
