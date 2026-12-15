ALTER TABLE public.audit_log ALTER COLUMN tenant_id DROP NOT NULL;

ALTER TABLE public.user_totp
    ADD COLUMN IF NOT EXISTS pending_secret_ciphertext BYTEA,
    ADD COLUMN IF NOT EXISTS pending_secret_nonce BYTEA,
    ADD COLUMN IF NOT EXISTS pending_secret_key_id VARCHAR(64);
