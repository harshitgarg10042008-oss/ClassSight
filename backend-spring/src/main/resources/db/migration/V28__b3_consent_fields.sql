-- B3 part 2: consent lifecycle fields on students + new auth_events types
-- for consent withdrawal, guardian-consent recording, data export and delete.
-- Legacy columns (consent_given, consented_at, consented_by) are kept working;
-- the new columns are authoritative for the consent state machine.

ALTER TABLE students
    ADD COLUMN IF NOT EXISTS consent_given_at            TIMESTAMP(6) WITHOUT TIME ZONE,
    ADD COLUMN IF NOT EXISTS consent_version             VARCHAR(64),
    ADD COLUMN IF NOT EXISTS consent_withdrawn_at        TIMESTAMP(6) WITHOUT TIME ZONE,
    ADD COLUMN IF NOT EXISTS guardian_consent_recorded   BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS guardian_consent_recorded_at TIMESTAMP(6) WITHOUT TIME ZONE;

-- Backfill: existing consents map to consent_given_at; version defaults to 'v1'.
UPDATE students
SET consent_given_at = consented_at
WHERE consent_given_at IS NULL
  AND consent_given = TRUE
  AND consented_at IS NOT NULL;

UPDATE students
SET consent_given_at = created_at
WHERE consent_given_at IS NULL
  AND consent_given = TRUE;

UPDATE students
SET consent_version = 'v1'
WHERE consent_version IS NULL
  AND consent_given = TRUE;

-- Extend the auth_events type CHECK constraint with the B3 data-rights events.
ALTER TABLE public.auth_events DROP CONSTRAINT IF EXISTS auth_events_type_check;

ALTER TABLE public.auth_events
    ADD CONSTRAINT auth_events_type_check CHECK (
        type IN (
            'LOGIN_OK', 'LOGIN_FAIL', 'LOCKED', 'UNLOCKED', 'REFRESH', 'REFRESH_REUSE', 'LOGOUT', 'LOGOUT_ALL',
            'SIGNUP', 'EMAIL_VERIFIED', 'VERIFICATION_RESENT',
            'PASSWORD_RESET_REQUESTED', 'PASSWORD_RESET_DONE',
            'INVITE_CREATED', 'INVITE_REVOKED', 'INVITE_ACCEPTED',
            'JOIN_REQUESTED', 'JOIN_REQUEST_APPROVED', 'JOIN_REQUEST_REJECTED',
            'CONSENT_WITHDRAWN', 'GUARDIAN_CONSENT_RECORDED',
            'STUDENT_EXPORTED', 'STUDENT_DELETED'
        )
    );
