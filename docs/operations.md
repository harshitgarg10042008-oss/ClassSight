# Operations

Use `python scripts/dev.py status` to inspect services and `python scripts/dev.py reset` to create a PostgreSQL backup and archive development/test roster data by deactivating it. The reset is intended to be idempotent.

PostgreSQL backups are written under the ignored `runtime-check/backups/` directory. MinIO stores private photos and RabbitMQ carries asynchronous recognition work in the local compose stack.

## Backup & Rollback for Multi-Tenancy Migrations (V19–V21)

Before applying `V19`–`V21` (or any schema migration), take a clean logical dump outside the repository:

```powershell
docker compose exec -T postgres pg_dump -U classsight -d classsight --clean --if-exists | Out-File -Encoding utf8 ..\db-dumps\pre-b1a-YYYYMMDD-HHMM.sql
```

### Rollback Procedure

`V19`–`V21` add `tenants`, migrate `users.role` (`ADMIN` -> `INSTITUTION_ADMIN`), add `tenant_id` columns + FKs + composite unique constraints across 22 tables. If a rollback to `before-b1a` is required:

1. Stop `backend-spring` so no connections hold locks or write during restore:
   ```powershell
   docker compose stop backend-spring
   ```
2. Restore the pre-migration SQL dump into PostgreSQL (never use `docker compose down -v` or delete volumes):
   ```powershell
   Get-Content ..\db-dumps\pre-b1a-YYYYMMDD-HHMM.sql -Raw | docker compose exec -T postgres psql -U classsight -d classsight
   ```
3. Verify `flyway_schema_history` matches `V1..V18` (`SELECT installed_rank, version, success FROM flyway_schema_history ORDER BY installed_rank;`).
4. Revert the B1a commits on `main` via `git revert` (never `git reset --hard` or force-push on shared branches), then rebuild and start `backend-spring` and `frontend-next`:
   ```powershell
   docker compose up -d --build backend-spring frontend-next
   ```


## Authentication & Production Fail-Fast Operations (B1b, V22)

- **Schema (`V22__b1b_auth_tokens_lockout_events.sql`)**: Evolves `refresh_tokens` (`tenant_id`, `family_id`, `parent_id`, `issued_at`, `used_at`, `revoked_reason`, `user_agent`, `ip`), adds lockout columns on `users` (`failed_login_count`, `last_failed_login_at`, `locked_until`), and creates `auth_events`.
- **Production fail-fast (`prod` profile)**: `ProdConfigValidator` refuses startup unless `JWT_SECRET` (>= 32 bytes, non-default), `POSTGRES_PASSWORD`, `MINIO_SECRET_KEY`, `RABBITMQ_PASSWORD` are all non-default, `COOKIE_SECURE=true`, and `CORS_ALLOWED_ORIGINS` is configured without `*`. `DataSeeder` is disabled under `@Profile("!prod")`.
- **Reverse-proxy IP forwarding**: Set `TRUSTED_PROXIES` (comma-separated IPs/CIDRs) only when deployed behind a trusted proxy; otherwise `X-Forwarded-For` is ignored for rate limiting and `auth_events`.
- **Account unlock & audit**: `INSTITUTION_ADMIN` can unlock a locked user in the same tenant via `POST /admin/users/{id}/unlock` and inspect tenant-scoped security events via `GET /admin/auth-events`.
- **Rollback to `before-b1b`**: Stop `backend-spring`, restore `..\db-dumps\pre-b1b-YYYYMMDD-HHMM.sql` via `psql` (never `docker compose down -v`), verify `flyway_schema_history` is back at `V1..V21`, revert B1b commits with `git revert`, and run `docker compose up -d --build backend-spring frontend-next`.

## Transactional Email, Mailpit & Outbox Operations (B1c, V23–V25)

- **Mailpit (dev only)**: `docker compose up -d mailpit` starts SMTP on `mailpit:1025` (internal to `classsight-net`) and the web UI on `http://localhost:8025`. Inspect captured mail via `GET /api/v1/messages` and `GET /api/v1/message/{ID}`; delete test messages via the API. `backend-spring` depends on `mailpit` with `service_started` only, so the stack still boots and the outbox accumulates `PENDING` rows if Mailpit is down.
- **Env vars**: `MAIL_HOST` (default `localhost`, compose sets `mailpit`), `MAIL_PORT` (`1025`), `MAIL_USERNAME`/`MAIL_PASSWORD` (optional SMTP auth), `MAIL_FROM` (default `noreply@classsight.local`), `MAIL_ACTION_BASE_URL` (frontend base used in email links, default `http://localhost:3000`), `MAIL_TOKEN_ENCRYPTION_KEY` (AES-256-GCM key for `email_outbox.secret_ciphertext`; dev default is set in `application.yml` and **refused under `prod`**), `MAIL_OUTBOX_RETENTION_DAYS` (30), `MAIL_OUTBOX_BATCH_SIZE` (20), `MAIL_MAX_ATTEMPTS` (5), `MAIL_RETRY_BACKOFF_SECONDS` (30, exponential), `MAIL_SENDER_INTERVAL_MS` (15000), `MAIL_CLEANUP_CRON` (`0 30 3 * * *`), `MAIL_TOKEN_RETENTION_DAYS` (7).
- **Outbox monitoring**: `SELECT status, count(*) FROM email_outbox GROUP BY status;` — a growing `PENDING` backlog or any `FAILED` rows means SMTP is unreachable or rejecting mail. `last_error` holds the failure reason (never bodies/tokens). Failed rows are retried with exponential backoff (`next_attempt_at`) until `attempts >= MAIL_MAX_ATTEMPTS`, then marked `FAILED` permanently; requeue by resetting `status='PENDING', attempts=0` after fixing SMTP.
- **Cleanup job**: `EmailCleanupJob` runs daily — deletes expired/used verification + reset tokens older than `MAIL_TOKEN_RETENTION_DAYS` and `SENT`/`FAILED` outbox rows older than the retention windows.
- **Prod guards**: `ProdConfigValidator` refuses `prod` startup when `MAIL_HOST` is blank/mailpit/localhost/127.0.0.1/::1, when `MAIL_FROM` contains `classsight.local` or `example`, or when `MAIL_TOKEN_ENCRYPTION_KEY` is blank/default.
- **SMTP-down resilience (verified behavior)**: signup/forgot/invite requests still return their normal success codes; the outbox row stays `PENDING` and drains automatically once Mailpit/SMTP returns.
