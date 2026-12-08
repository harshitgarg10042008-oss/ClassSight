-- B1a: Create tenants table, seed Demo Institution, and migrate ADMIN role -> INSTITUTION_ADMIN.

CREATE TABLE IF NOT EXISTS public.tenants (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    slug VARCHAR(100) NOT NULL UNIQUE,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
        CONSTRAINT tenants_status_check CHECK (status IN ('ACTIVE', 'SUSPENDED')),
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now(),
    updated_at TIMESTAMP WITHOUT TIME ZONE DEFAULT now()
);

INSERT INTO public.tenants (name, slug, status)
VALUES ('Demo Institution', 'demo', 'ACTIVE')
ON CONFLICT (slug) DO NOTHING;

ALTER TABLE public.users DROP CONSTRAINT IF EXISTS users_role_check;

UPDATE public.users
SET role = 'INSTITUTION_ADMIN'
WHERE role = 'ADMIN';

ALTER TABLE public.users
    ADD CONSTRAINT users_role_check CHECK (
        (role)::text = ANY (
            ARRAY[
                'PLATFORM_OWNER'::character varying,
                'INSTITUTION_ADMIN'::character varying,
                'HOD'::character varying,
                'TEACHER'::character varying,
                'STUDENT'::character varying
            ]::text[]
        )
    );
