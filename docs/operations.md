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

## Automated Backups (B3, compose profile `backup`)

Two opt-in services (NOT started by a plain `docker compose up`):

```powershell
docker compose --profile backup up -d          # start backup-postgres + backup-minio
docker compose --profile backup logs -f        # watch the loops
docker compose --profile backup down           # stop them
```

- **`backup-postgres`** (`postgres:15-alpine`): loops `pg_dump -Fc` of the `classsight` DB into the bind mount every 24 h (first dump immediately on start), then deletes `classsight-*.dump` files older than `BACKUP_RETENTION_DAYS` (14).
- **`backup-minio`** (`minio/mc`): loops `mc mirror --overwrite` of `MINIO_BUCKET` into a host folder, same 14-day rotation (implemented with `stat`+`rm` because the mc image has no `find`).
- **Destination (outside the repo, never committed):** `${CLASSSIGHT_BACKUP_DIR:-C:/Users/vishe/OneDrive/Desktop/Goal/db-dumps/auto}` — dumps land directly in `auto/`, the MinIO mirror in `auto/minio/`. On Docker Desktop for Windows the absolute `C:/...` path works as-is; change `CLASSSIGHT_BACKUP_DIR` in `.env` to relocate.

### Restore runbook (PostgreSQL)

1. Stop the backend so nothing writes during restore:
   ```powershell
   docker compose stop backend-spring
   ```
2. Pick the newest dump and restore into the compose Postgres (creates/overwrites objects; for a clean slate drop and recreate the DB first if needed):
   ```powershell
   docker cp C:/Users/vishe/OneDrive/Desktop/Goal/db-dumps/auto/classsight-YYYYMMDD-HHMMSS.dump classsight-postgres-1:/tmp/restore.dump
   docker exec classsight-postgres-1 pg_restore -U classsight -d classsight --clean --if-exists --no-owner --no-privileges /tmp/restore.dump
   ```
   Or restore into a throwaway container for verification (proof-of-restore pattern used for B3):
   ```powershell
   docker run -d --name restore-test -e POSTGRES_PASSWORD=x postgres:15-alpine
   docker cp <dump> restore-test:/tmp/restore.dump
   docker exec restore-test psql -U postgres -c "CREATE DATABASE classsight;"
   docker exec restore-test pg_restore -U postgres -d classsight --no-owner --no-privileges /tmp/restore.dump
   docker exec restore-test psql -U postgres -d classsight -c "SELECT count(*) FROM students;"
   docker rm -f restore-test
   ```
3. Verify `flyway_schema_history` is consistent, then `docker compose up -d backend-spring`.

### Restore runbook (MinIO captures)

The mirror is a plain directory tree (`auto/minio/<bucket>/<key>`). To restore objects, either `mc mirror /path/to/auto/minio/<bucket> local/<bucket>` from inside the `backup-minio` container (after `mc alias set`), or copy files back with `docker cp` into a running MinIO volume. Capture DB references (`attendance_sessions.captured_photo_path(s)`) must match object keys.

### Retention purge operations (B3)

- Manual sweep: `POST /admin/privacy/retention/run` (real delete) or `POST /admin/privacy/retention/run?dryRun=true` (counts only, still writes `purge_reports`).
- Per-tenant window: `tenants.retention_days` is capped by the active plan's `retentionDays` limit. A missing override uses the plan limit; an unlimited plan falls back to global `PRIVACY_RETENTION_DAYS` (default 30).
- Audit trail: `SELECT * FROM purge_reports ORDER BY ran_at DESC;` — one row per tenant per run, `dry_run` flag distinguishes previews.

## Plans, notification jobs, audit and two-factor (B2, V31–V32)

- **Before V31:** take a PostgreSQL dump outside the repository. V31 adds plan/subscription, notification, audit and TOTP structures plus the student email field; V32 aligns TOTP hash column types and permits only nested actor-FK nulling within the otherwise append-only audit log. Do not edit prior migrations. The stage dump is recorded in `.work/b2/DESIGN.md`.
- **Plan status and billing:** `/admin/plan` is tenant scoped. Only a `PLATFORM_OWNER` may change plan/status through `/owner/tenants/{tenantId}/plan`; the response explicitly reports `paymentTaken: false`. There is no payment gateway or card data. Canonical plans, feature assignments, prices and limits live in `backend-spring/src/main/resources/plans.yml`; public/UI consumers use `GET /public/plans`.
- **Quota diagnostics:** `GET /admin/plan` reports tenant-filtered student, teacher, room, camera, monthly attendance-capture and retention usage. A `403` with `PLAN_LIMIT` or `PLAN_FEATURE` is an expected server-side entitlement denial. `null` catalog limits mean unlimited.
- **Notification generator:** `classsight.notifications.generator-cron` defaults to `0 15 8 * * *` UTC. It iterates ACTIVE tenants and binds `TenantContext` per tenant. The B1c outbox sender still handles only `PENDING` email; `STUB_NOT_SENT` SMS/WhatsApp rows are never transmitted. Monitor delivery and stub rows with:
  ```sql
  SELECT channel, status, count(*) FROM email_outbox GROUP BY channel, status ORDER BY channel, status;
  SELECT notification_type, count(*) FROM notification_dispatches GROUP BY notification_type;
  ```
- **Audit log:** inspect tenant-scoped events in Workspace → Administration → Audit log, or query by tenant in PostgreSQL. Do not update/delete audit rows manually; the append-only trigger rejects it. A deliberate tenant removal cascades tenant-owned audit rows. Summaries omit request bodies and personal data.
- **TOTP:** `ENCRYPTION_MASTER_KEYS` must include the key ID used by `user_totp`; key rotation retains old IDs for decryption. Keep raw enrollment secrets, one-time recovery codes and challenge tokens out of tickets/logs. Per-IP/challenge throttling defaults to five attempts per ten minutes; the database-backed TOTP record locks after five failed codes for 15 minutes.
- **Rollback:** stop `backend-spring`, restore the pre-B2 dump, verify Flyway returns to V30, then check out/revert the matching code using normal `git revert` (never reset/force-push shared history) and rebuild. Do not try to reverse V31/V32 by editing migrations or manually deleting audit rows.

Detailed plan semantics and verification commands: [docs/plans.md](plans.md).

## Local production-like stack and metrics (B5)

The local overlay and go-live limitations are documented in [docs/deployment.md](deployment.md). `.env.prod.example` is placeholders only; generate a throwaway file outside the repository with `scripts/New-ProdSecrets.ps1`.

```powershell
$prodEnv = .\scripts\New-ProdSecrets.ps1
docker compose -p classsight-prod -f docker-compose.yml -f docker-compose.prod.yml --env-file $prodEnv up -d --build --wait
```

Only loopback Caddy HTTP/HTTPS ports are published; databases, MinIO, RabbitMQ, Mailpit, backend, face service and Prometheus remain un-published. Caddy's `tls internal` certificate is only for local development. Do not expose the generated local keys or treat the `.invalid` SMTP settings as usable delivery configuration. Stop the overlay without removing persistent volumes using `down`; for the automated disposable verification see `scripts/Test-ProdStack.ps1`, which uses a separate project and removes only its own throwaway volumes.

Actuator health, metrics and Prometheus endpoints are internal-network-only. Enable the optional dashboard with `--profile observability`; Grafana is available at `http://localhost:3001` (admin password from the external env file), while Prometheus has no host port. The provisioned dashboard reports standard HTTP rates/errors, 401 login failures, pending email outbox rows and capture-latency percentiles. Do not publish Actuator or Prometheus directly.
