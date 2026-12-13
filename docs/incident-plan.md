# Incident Response Plan

Audience: whoever is on call for ClassSight (currently the platform owner).

## Severity levels

| Level | Example | Response |
|---|---|---|
| SEV1 | Confirmed data breach, auth bypass, face data exposure | Act immediately, notify affected colleges same day |
| SEV2 | Suspected breach, credential stuffing, service abuse | Investigate within hours |
| SEV3 | Single-account compromise, failed attack attempts spike | Investigate within a day |
| SEV4 | Misconfiguration, minor vuln with no exploit path | Fix in normal cycle |

## Detection sources

- `auth_events` table (logins, failures, lockouts, 2FA events) — queryable
  per tenant via admin audit views.
- `audit_log` (append-only, trigger-protected) for privileged actions.
- Backend logs: `docker compose logs backend-spring`.
- Email alerts via the existing `email_outbox` worker (Mailpit in dev,
  SMTP in prod).
- Face-service and RabbitMQ dead-letter queues for pipeline anomalies.

## Playbooks

### Suspected account takeover

1. `UPDATE users SET locked_until = now() + interval '1 day'` for the
   account (or use the admin unlock/lock tooling in reverse).
2. Revoke all refresh tokens: the `/auth/logout-all` flow, or
   `UPDATE refresh_tokens SET revoked_at = now(), revoked_reason='INCIDENT'`
   for that `user_id`.
3. Check `auth_events` for the account's recent IPs/agents.
4. Force password reset; require TOTP re-enrollment if 2FA was involved.

### Suspected breach of biometric data

1. Treat as SEV1. Stop capture uploads if ongoing
   (`docker compose stop backend-spring` is too broad — prefer disabling
   the affected tenant via plan/status change).
2. Identify scope: which `tenant_id`, which `students` rows, which MinIO
   prefix (`captures/`).
3. Preserve evidence: do NOT delete logs, audit rows, or MinIO objects.
4. Notify affected institution admins with facts only — what data, what
   window, what was done.
5. Rotate `ENCRYPTION_MASTER_KEYS` only via the documented key-rotation
   procedure (old key retained for decryption until backfill completes).

### Leaked secret (.env, key, token)

1. Rotate immediately: `JWT_SECRET` (invalidates all sessions — planned),
   DB passwords, `MINIO_*`, `RAZORPAY_*`, `FACE_SERVICE_API_KEY`,
   `ENCRYPTION_MASTER_KEYS` (with re-encryption procedure).
2. Check `audit_log`/`auth_events` for use of the leaked credential.
3. If a Razorpay key leaked: regenerate in Razorpay dashboard, update
   `.env`, restart backend.

### Service compromise / suspicious traffic

1. Capture logs first: `docker compose logs --since 24h > incident-logs.txt`
   for each service; snapshot `docker stats`.
2. Isolate: `docker compose stop <service>` for the affected service only.
3. Check SecurityConfig role matrix — verify no anonymous access to
   `/api/**`, `/admin/**`, `/owner/**` (spot-check with curl).

## Communication

- Internal: platform owner + whoever deployed the instance.
- External: institution admins of affected tenants, in writing, within 24h
  for SEV1/SEV2.
- Never include student PII, photos, embeddings, or secrets in tickets,
  chat, or commits. Reference IDs only.

## Recovery & review

- Restore from the encrypted backup (see `docs/security.md` → backups)
  into a scratch environment first; verify row counts before cutover.
- Within 5 business days: timeline, root cause, fixes, and a follow-up
  entry in `docs/security.md` accepted-risks or known-limitations.
