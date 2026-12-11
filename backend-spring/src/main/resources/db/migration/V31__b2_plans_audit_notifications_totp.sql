-- B2: plan metadata, billing model-only records, notification preferences,
-- append-only audit log, and encrypted TOTP credentials.
-- Existing tenant data is not rewritten; the column default gives every
-- existing tenant the Essential plan until DataSeeder promotes the demo tenant.

ALTER TABLE public.tenants
    ADD COLUMN IF NOT EXISTS plan_key VARCHAR(32) NOT NULL DEFAULT 'essential',
    ADD COLUMN IF NOT EXISTS require_2fa_for_admin BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE public.students ADD COLUMN IF NOT EXISTS email VARCHAR(320);

CREATE TABLE IF NOT EXISTS public.subscriptions (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL UNIQUE REFERENCES public.tenants(id) ON DELETE CASCADE,
    plan_key VARCHAR(32) NOT NULL DEFAULT 'essential',
    status VARCHAR(16) NOT NULL DEFAULT 'TRIAL'
        CONSTRAINT subscriptions_status_check CHECK (status IN ('TRIAL', 'ACTIVE', 'PAST_DUE', 'CANCELED')),
    period_start TIMESTAMP WITHOUT TIME ZONE,
    period_end TIMESTAMP WITHOUT TIME ZONE,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now(),
    updated_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.plan_change_events (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
    actor_user_id BIGINT REFERENCES public.users(id) ON DELETE SET NULL,
    previous_plan_key VARCHAR(32),
    new_plan_key VARCHAR(32) NOT NULL,
    previous_status VARCHAR(16),
    new_status VARCHAR(16) NOT NULL,
    reason VARCHAR(256),
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_plan_change_events_tenant_created
    ON public.plan_change_events (tenant_id, created_at DESC);

CREATE TABLE IF NOT EXISTS public.notification_preferences (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL UNIQUE REFERENCES public.tenants(id) ON DELETE CASCADE,
    low_attendance_threshold NUMERIC(5,2) NOT NULL DEFAULT 75.00
        CONSTRAINT notification_threshold_range CHECK (low_attendance_threshold BETWEEN 0 AND 100),
    email_enabled BOOLEAN NOT NULL DEFAULT true,
    sms_enabled BOOLEAN NOT NULL DEFAULT false,
    whatsapp_enabled BOOLEAN NOT NULL DEFAULT false,
    daily_teacher_summary_enabled BOOLEAN NOT NULL DEFAULT true,
    updated_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS public.notification_dispatches (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
    student_id BIGINT REFERENCES public.students(id) ON DELETE SET NULL,
    recipient_user_id BIGINT REFERENCES public.users(id) ON DELETE SET NULL,
    notification_type VARCHAR(32) NOT NULL,
    delivery_date DATE NOT NULL,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT notification_dispatch_unique UNIQUE (tenant_id, student_id, notification_type, delivery_date)
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_notification_dispatch_user_unique
    ON public.notification_dispatches (tenant_id, recipient_user_id, notification_type, delivery_date)
    WHERE recipient_user_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS public.audit_log (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES public.tenants(id) ON DELETE CASCADE,
    actor_user_id BIGINT REFERENCES public.users(id) ON DELETE SET NULL,
    action VARCHAR(128) NOT NULL,
    entity_type VARCHAR(64) NOT NULL,
    entity_id BIGINT,
    summary JSONB NOT NULL DEFAULT '{}'::jsonb,
    ip VARCHAR(64),
    ts TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_audit_log_tenant_ts ON public.audit_log (tenant_id, ts DESC);
CREATE INDEX IF NOT EXISTS idx_audit_log_tenant_action_ts ON public.audit_log (tenant_id, action, ts DESC);

CREATE OR REPLACE FUNCTION public.prevent_audit_log_mutation()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' AND pg_trigger_depth() > 1 THEN
        RETURN OLD;
    END IF;
    RAISE EXCEPTION 'audit_log is append-only';
END;
$$;
DROP TRIGGER IF EXISTS audit_log_append_only ON public.audit_log;
CREATE TRIGGER audit_log_append_only
    BEFORE UPDATE OR DELETE ON public.audit_log
    FOR EACH ROW EXECUTE FUNCTION public.prevent_audit_log_mutation();

CREATE TABLE IF NOT EXISTS public.user_totp (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL UNIQUE REFERENCES public.users(id) ON DELETE CASCADE,
    tenant_id BIGINT REFERENCES public.tenants(id) ON DELETE CASCADE,
    secret_ciphertext BYTEA NOT NULL,
    secret_nonce BYTEA NOT NULL,
    secret_key_id VARCHAR(64) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT false,
    last_verified_step BIGINT,
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    locked_until TIMESTAMP WITHOUT TIME ZONE,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now(),
    updated_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_user_totp_tenant ON public.user_totp (tenant_id);

CREATE TABLE IF NOT EXISTS public.totp_recovery_codes (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    token_hash CHAR(64) NOT NULL UNIQUE,
    used_at TIMESTAMP WITHOUT TIME ZONE,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_totp_recovery_codes_user ON public.totp_recovery_codes (user_id);

CREATE TABLE IF NOT EXISTS public.two_factor_challenges (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES public.users(id) ON DELETE CASCADE,
    tenant_id BIGINT REFERENCES public.tenants(id) ON DELETE CASCADE,
    token_hash CHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    used_at TIMESTAMP WITHOUT TIME ZONE,
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_two_factor_challenges_user ON public.two_factor_challenges (user_id);

ALTER TABLE public.email_outbox DROP CONSTRAINT IF EXISTS email_outbox_status_check;
ALTER TABLE public.email_outbox
    ADD CONSTRAINT email_outbox_status_check
        CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'STUB_NOT_SENT'));
ALTER TABLE public.email_outbox
    ADD CONSTRAINT email_outbox_channel_check
        CHECK (channel IN ('EMAIL', 'SMS', 'WHATSAPP'));
