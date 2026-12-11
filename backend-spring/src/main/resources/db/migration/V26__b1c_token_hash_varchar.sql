-- B1c fix: Hibernate ddl-auto=validate expects VARCHAR for String fields;
-- V23/V24 created token_hash as CHAR(64) (bpchar). Convert to VARCHAR(64).
-- Values are exactly 64-char SHA-256 hex, so the type change is lossless.

ALTER TABLE public.email_verification_tokens
    ALTER COLUMN token_hash TYPE VARCHAR(64);

ALTER TABLE public.password_reset_tokens
    ALTER COLUMN token_hash TYPE VARCHAR(64);

ALTER TABLE public.invites
    ALTER COLUMN token_hash TYPE VARCHAR(64);
