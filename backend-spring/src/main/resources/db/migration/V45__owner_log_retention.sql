-- FIX 6 Phase 4: Clear logs, permanent purge audit rows, and optional log retention.

CREATE OR REPLACE FUNCTION public.prevent_audit_log_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' AND OLD.action = 'OWNER_LOGS_PURGED' AND pg_trigger_depth() <= 1 THEN
        RAISE EXCEPTION 'OWNER_LOGS_PURGED audit rows are permanent and cannot be deleted';
    END IF;
    IF TG_OP = 'DELETE' AND (pg_trigger_depth() > 1 OR current_setting('classsight.allow_audit_purge', true) = 'on') THEN
        RETURN OLD;
    END IF;
    IF TG_OP = 'UPDATE'
       AND pg_trigger_depth() > 1
       AND (to_jsonb(NEW) - 'actor_user_id') IS NOT DISTINCT FROM (to_jsonb(OLD) - 'actor_user_id')
       AND NEW.actor_user_id IS NULL THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'audit_log is append-only';
END;
$$;

CREATE TABLE IF NOT EXISTS public.owner_log_retention (
    log_type       varchar(32) PRIMARY KEY,
    retention_days integer CHECK (retention_days IS NULL OR retention_days >= 1),
    updated_at     timestamptz NOT NULL DEFAULT now(),
    updated_by     bigint
);

INSERT INTO public.owner_log_retention (log_type, retention_days) VALUES
    ('AUDIT_LOG', NULL),
    ('LOGIN_HISTORY', NULL),
    ('USAGE_ERRORS', NULL),
    ('EMAIL_OUTBOX', NULL),
    ('WEBHOOK_LOGS', NULL)
ON CONFLICT (log_type) DO NOTHING;
