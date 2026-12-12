# Local deployment readiness (B5)

This runbook describes a production-like deployment on one laptop. It is not a hosted production deployment: no cloud account, public domain, public certificate, external backup, or public tunnel has been configured. Use demo-only data. Do not expose real faces, student records, credentials, or tenant data through a public demo.

## Local production-like stack

Requirements: Docker Desktop with Compose v2.24+ (the overlay uses Compose `!reset`/`!override`), PowerShell, Python with the API test dependencies, and free loopback ports 80, 443 and (when enabled) 3001.

Generate one-use local secrets outside the repository. The file is restricted to the current Windows user and is deliberately not a real deployment secret:

```powershell
$prodEnv = .\scripts\New-ProdSecrets.ps1
```

`.env.prod.example` documents required variables but contains placeholders and must not be used as live credentials. The generator sets a reserved, unreachable SMTP host so the local guard can be exercised without pretending that email delivery works.

Start the normal development stack first, then start the isolated B5 project. Its database, object store and queue use separate named volumes:

```powershell
docker compose up -d
docker compose -p classsight-prod -f docker-compose.yml -f docker-compose.prod.yml --env-file $prodEnv up -d --build --wait
```

Open `https://localhost`. Caddy uses its own `tls internal` CA. Browsers will warn until the local Caddy root certificate is deliberately imported. To export it without placing it in the repository:

```powershell
New-Item -ItemType Directory -Force "$env:LOCALAPPDATA\ClassSight" | Out-Null
docker compose -p classsight-prod -f docker-compose.yml -f docker-compose.prod.yml --env-file $prodEnv cp caddy:/data/caddy/pki/authorities/local/root.crt "$env:LOCALAPPDATA\ClassSight\caddy-root.crt"
certutil -addstore -f Root "$env:LOCALAPPDATA\ClassSight\caddy-root.crt"
```

Trust this CA only on the local machine and remove it when finished. Do not bypass certificate checks for any non-local endpoint. The application's admin/owner demo panels are disabled in this build. Existing SQL migrations provide fixture logins only for local validation; the proxy smoke uses migration-seeded `teacher2` and creates a synthetic room/subject/camera fixture in the isolated database. Do not treat this account as a real deployment credential.

The override publishes only Caddy on loopback ports 80/443; optional Grafana is on loopback port 3001. Postgres, MinIO, RabbitMQ, Mailpit, backend, face service and Prometheus have no host port mappings. The app network is internal; Caddy/Grafana have a loopback-only ingress network, and the backend alone also joins an egress network for outbound mail/webhook requests. Actuator is not reverse-proxied by Caddy.

To enable the optional dashboard:

```powershell
docker compose -p classsight-prod -f docker-compose.yml -f docker-compose.prod.yml --env-file $prodEnv --profile observability up -d prometheus grafana
```

Open `http://localhost:3001` with user `admin` and the generated `GRAFANA_ADMIN_PASSWORD`. Prometheus has no host port. One provisioned dashboard includes request rate, 5xx errors, failed login counts, email outbox backlog and p95 capture latency.

To stop the local production-like stack and restore development:

```powershell
docker compose -p classsight-prod -f docker-compose.yml -f docker-compose.prod.yml --env-file $prodEnv down
docker compose up -d
```

Keep the volumes when using a persistent local instance. `scripts/Test-ProdStack.ps1` instead uses the isolated `classsight-b5` project, tests the full HTTPS flow and observability profile, removes only that project's throwaway volumes, then confirms the normal dev stack is running. It creates a new local secret file unless `-EnvFile` is supplied.

## Free public-demo tunnel option (described, not executed)

A free quick-tunnel service (for example, Cloudflare Quick Tunnels) can provide an ephemeral public URL without buying a domain. A tunnel operator would need to forward to the local Caddy HTTPS listener and set the origin host to `localhost` so the localhost-only Caddy site matches. The internal Caddy CA is not publicly trusted; tunnel origin TLS handling must be reviewed before use. This was **not configured or run**.

Public tunnel exposure is an owner decision, not a deployment default. Before any demo:

- Confirm owner approval and acceptable terms for the chosen tunnel service.
- Use synthetic/demo-only tenants, names, photos and attendance. Never use real faces or student data.
- Verify public registration, enrollment, exports, admin/owner routes, CORS, cookies, rate limits and data cleanup are appropriately disabled or protected.
- Set a public origin URL, test the full flow from an external network, monitor the tunnel, and close it immediately after the demo.

## Hosting checklist

- [ ] Choose a hosting environment and domain; set DNS, firewall and TLS termination.
- [ ] Replace `tls internal`/localhost and `CORS_ALLOWED_ORIGINS` with the exact production origin.
- [ ] Generate production secrets in a managed secret store, not an env file committed to Git.
- [ ] Set strong Postgres, MinIO, RabbitMQ, JWT, mail-token, encryption-master and Grafana credentials; verify owner access and recovery.
- [ ] Configure and verify real SMTP (TLS, authentication, sender domain and delivery); `smtp.invalid` is only a local guard fixture.
- [ ] Configure egress policy for required SMTP/webhook destinations and audit SSRF protection.
- [ ] Review health/metrics network access, admin access, alerting, log retention and redaction.
- [ ] Configure encrypted off-host backups, retention, restore tests and disaster-recovery objectives.
- [ ] Complete legal review of consent/guardian workflows, biometric retention, data residency and privacy notices.
- [ ] Review accepted CVEs in [docs/security.md](security.md), update dependencies and run the complete CI workflow.
- [ ] Complete all NOT VERIFIED go-live gates below before storing real student data.

## Backup and restore runbook

The Compose `backup` profile (from [docs/operations.md](operations.md)) performs a daily Postgres dump and MinIO bucket mirror with 14-day rotation into a folder outside the repository. Set `CLASSSIGHT_BACKUP_DIR` to a protected external path. The default local path is specific to the development laptop; replace it in hosting.

1. Start the `backup` profile with the same production env file and verify fresh database and MinIO backup artifacts.
2. Record artifact timestamps/checksums and copy them to encrypted off-host storage with a separate access policy.
3. For a test restore, stop application writes, start a disposable Postgres container, restore the latest dump, verify Flyway state and compare representative table row counts with the source.
4. Restore the MinIO mirror into a separate bucket/volume, verify object counts and hashes, then check database object references.
5. Record results, duration and any data loss; destroy only the disposable restore resources after verification.

The B3 local restore proof covers a local throwaway database. A hosted/off-host restore, encrypted backup destination and disaster recovery exercise remain NOT VERIFIED.

## Key rotation runbook

For face-embedding/TOTP/webhook envelope encryption (`ENCRYPTION_MASTER_KEYS`):

1. Back up the database and protect the existing keyring out-of-band.
2. Generate a new 32-byte AES key and append a fresh key ID to the comma-separated keyring; keep every old key ID/value available for decrypting existing rows.
3. Deploy with the new key last (the current encryption key). New ciphertext uses it; existing ciphertext remains readable with prior keys.
4. Verify startup, recognition/decryption, TOTP verification and webhook signing/decryption before removing the rollback path.
5. Re-encrypt old rows only through a separately tested migration/maintenance process; never remove a key ID while ciphertext still references it.
6. Document custody, access and recovery. Rotate JWT, database, MinIO, RabbitMQ, mail and Grafana credentials independently and revoke prior values only after a verified rollout.

Do not use the generated B5 throwaway secrets outside local smoke tests. Rotation of legacy camera credential encryption still requires the manual process documented in [docs/security.md](security.md).

## Incident checklist

1. Decide whether to isolate the public listener, disable the tunnel, or stop affected services; preserve the database/volumes for evidence.
2. Capture UTC timestamps, image digests, Compose config without secrets, relevant rotated logs, audit events and affected resource IDs. Never export tokens, passwords, embeddings or raw student images into tickets.
3. Revoke compromised accounts/refresh-token families and rotate affected keys through the secret store. Preserve old encryption keys until data re-encryption is verified.
4. Check cross-tenant access, auth events, audit log, outbox failures, webhook deliveries, backup integrity and object-storage references.
5. Restore into an isolated environment if required; verify tenant isolation and integrity before reconnecting users.
6. Notify the system owner and obtain legal/privacy advice for any student/biometric exposure. Record scope, containment, recovery and follow-up actions.

## Go-live NOT VERIFIED gates

| Item | Status | Required evidence before go-live |
|---|---|---|
| Public domain and publicly trusted TLS | NOT VERIFIED | Real host/DNS, certificate renewal and external HTTPS test |
| Caddy internal TLS trust on host browser | NOT VERIFIED | Local smoke uses an untrusted CA; host CA import was not part of automated test |
| Real SMTP delivery | NOT VERIFIED | Provider TLS/auth, sender verification and end-to-end delivery |
| Public tunnel / hosted deployment | NOT VERIFIED | Owner approval, external ingress review and public-network test |
| Off-host encrypted backups and hosted restore | NOT VERIFIED | Successful restore exercise and artifact protection evidence |
| Legal/privacy review of consent and under-18 flows | NOT VERIFIED | Qualified counsel review and approved notices/process |
| MinIO photo encryption at rest | NOT VERIFIED | Photos remain without application-level encryption; assess host/storage encryption |
| Real-student capture accuracy and operational suitability | NOT VERIFIED | Consentful, representative, authorized evaluation and human oversight |
| External webhook delivery/egress policy | NOT VERIFIED | Production destination allow-list, firewall and retry/incident test |
| Accepted Spring Framework, Next.js and Pillow advisories | NOT VERIFIED for production | Complete the upgrades/review dates listed in [docs/security.md](security.md) |
| Production key custody, rotation and recovery | NOT VERIFIED | Managed secret store, access controls, rotation and recovery drill |
