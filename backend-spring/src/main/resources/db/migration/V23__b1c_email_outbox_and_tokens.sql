-- B1c: email_outbox transactional outbox, email verification + password reset tokens,
-- users.email_verified, and extended auth_events type list.

-- 1. users.email_verified: all pre-existing users are treated as verified so current logins keep working.
ALTER TABLE public.users
    ADD COLUMN IF NOT EXISTS email_verified BOOLEAN NOT NULL DEFAULT false;

UPDATE public.users SET email_verified = true;

-- 2. Transactional email outbox. payload holds NON-SECRET template variables only;
--    secret_ciphertext holds the AES-256-GCM encryption of the raw single-use token
--    (never stored in payload, never logged) so retries can still render the email body.
CREATE TABLE IF NOT EXISTS public.email_outbox (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT REFERENCES public.tenants(id) ON DELETE CASCADE,
    to_address VARCHAR(320) NOT NULL,
    template VARCHAR(64) NOT NULL,
    payload JSONB NOT NULL,
    secret_ciphertext BYTEA,
    channel VARCHAR(16) NOT NULL DEFAULT 'EMAIL',
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        CONSTRAINT email_outbox_status_check CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    attempts INTEGER NOT NULL DEFAULT 0,
    last_error VARCHAR(1024),
    next_attempt_at TIMESTAMP(6) WITHOUT TIME ZONE,
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT now(),
    sent_at TIMESTAMP(6) WITHOUT TIME ZONE
);

CREATE INDEX IF NOT EXISTS idx_email_outbox_status_next_attempt ON public.email_outbox (status, next_attempt_at);
CREATE INDEX IF NOT EXISTS idx_email_outbox_tenant_id ON public.email_outbox (tenant_id);

-- 3. Email verification tokens (SHA-256 hex only; raw token only ever exists in the email body).
CREATE TABLE IF NOT EXISTS public.email_verification_tokens (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    tenant_id BIGINT REFERENCES public.tenants(id) ON DELETE CASCADE,
    token_hash CHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    used_at TIMESTAMP(6) WITHOUT TIME ZONE,
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_email_verification_tokens_user_id ON public.email_verification_tokens (user_id);
CREATE INDEX IF NOT EXISTS idx_email_verification_tokens_tenant_id ON public.email_verification_tokens (tenant_id);

-- 4. Password reset tokens (same shape, 60-minute TTL enforced in the service layer).
CREATE TABLE IF NOT EXISTS public.password_reset_tokens (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    tenant_id BIGINT REFERENCES public.tenants(id) ON DELETE CASCADE,
    token_hash CHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL,
    used_at TIMESTAMP(6) WITHOUT TIME ZONE,
    created_at TIMESTAMP(6) WITHOUT TIME ZONE NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_password_reset_tokens_user_id ON public.password_reset_tokens (user_id);
CREATE INDEX IF NOT EXISTS idx_password_reset_tokens_tenant_id ON public.password_reset_tokens (tenant_id);

-- 5. Extend auth_events CHECK constraint with the B1c event types (keeps the existing 8).
ALTER TABLE public.auth_events DROP CONSTRAINT IF EXISTS auth_events_type_check;

ALTER TABLE public.auth_events
    ADD CONSTRAINT auth_events_type_check CHECK (
        type IN (
            'LOGIN_OK', 'LOGIN_FAIL', 'LOCKED', 'UNLOCKED', 'REFRESH', 'REFRESH_REUSE', 'LOGOUT', 'LOGOUT_ALL',
            'SIGNUP', 'EMAIL_VERIFIED', 'VERIFICATION_RESENT',
            'PASSWORD_RESET_REQUESTED', 'PASSWORD_RESET_DONE',
            'INVITE_CREATED', 'INVITE_REVOKED', 'INVITE_ACCEPTED',
            'JOIN_REQUESTED', 'JOIN_REQUEST_APPROVED', 'JOIN_REQUEST_REJECTED'
        )
    );
