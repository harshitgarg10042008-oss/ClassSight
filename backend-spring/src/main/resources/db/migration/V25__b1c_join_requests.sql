-- B1c: public join requests (TEACHER/STUDENT only) decided by tenant admins.

CREATE TABLE IF NOT EXISTS public.join_requests (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    email VARCHAR(320) NOT NULL,
    requested_role VARCHAR(20) NOT NULL
        CONSTRAINT join_requests_role_check CHECK (requested_role IN ('TEACHER', 'STUDENT')),
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CONSTRAINT join_requests_status_check CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    decided_by BIGINT REFERENCES public.users(id) ON DELETE SET NULL,
    decided_at TIMESTAMP(6) WITHOUT TIME ZONE,
    note VARCHAR(1024),
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_join_requests_tenant_status ON public.join_requests (tenant_id, status);
CREATE INDEX IF NOT EXISTS idx_join_requests_tenant_email ON public.join_requests (tenant_id, email);
