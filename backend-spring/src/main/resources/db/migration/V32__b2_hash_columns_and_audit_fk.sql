-- Align fixed-length hash columns with the entity mapping and allow only
-- referential-action nulling of an audit actor while preserving immutability.
ALTER TABLE public.totp_recovery_codes
    ALTER COLUMN token_hash TYPE VARCHAR(64) USING rtrim(token_hash)::VARCHAR(64);
ALTER TABLE public.two_factor_challenges
    ALTER COLUMN token_hash TYPE VARCHAR(64) USING rtrim(token_hash)::VARCHAR(64);

CREATE OR REPLACE FUNCTION public.prevent_audit_log_mutation()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' AND pg_trigger_depth() > 1 THEN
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
