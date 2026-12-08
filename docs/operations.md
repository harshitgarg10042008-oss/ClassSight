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
