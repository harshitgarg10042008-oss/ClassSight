# ClassSight Security Notes

Authentication uses short-lived JWT access tokens in the `cs_access` `HttpOnly` cookie (`SameSite=Lax`, `Path=/`) and opaque 256-bit rotating refresh tokens (SHA-256 hashed in `refresh_tokens`) in `cs_refresh` (`HttpOnly`, `SameSite=Strict`, `Path=/auth`), with reuse detection, account lockout, Bucket4j rate limiting, and `ProdConfigValidator` fail-fast checks under the `prod` profile. See [docs/auth.md](auth.md) for the full authentication specification.

## Plans, Audit and TOTP (B2)

- `plans.yml` is the canonical entitlement/limit source and is exposed by `GET /public/plans`; the frontend consumes that API instead of embedding a parallel matrix. `PlanGuard` applies quotas and feature checks on the server. `null` quotas are unlimited and prices are intentionally unconfigured.
- Owner plan/status changes are limited to `/owner/**` and `PLATFORM_OWNER`; the affected tenant is explicitly bound through transaction commit. The owner API exempts only requests carrying an explicit Bearer token from Spring CSRF validation; cookie-authenticated owner writes retain CSRF protection. The billing interface defaults to `NoopProvider`, stores no card data and never calls a gateway.
- TOTP is RFC 6238 (HMAC-SHA1, six digits, 30-second step, ±1 skew and replay rejection). Secrets are encrypted through the B3 envelope keyring. Challenge and recovery values are stored as hashes; ten recovery codes are shown once and consumed atomically. Rate limiting and a persisted lockout protect code verification. Existing administrators must enroll before the tenant can require 2FA; enforced admins cannot disable it or add a new un-enrolled administrator invite.
- `audit_log` stores IDs, normalized route/action, timestamp and request IP; it excludes request bodies, tokens, names and email addresses. Tenant reads are isolated; a PostgreSQL trigger rejects row updates and direct deletes. Tenant removal cascades its audit rows as the explicit tenant-retention boundary.
- SMS and WhatsApp channels are only `STUB_NOT_SENT` records. The existing email sender processes only `PENDING` rows, so no stub provider or message delivery is implied.

State-changing requests (`POST`, `PUT`, `PATCH`, `DELETE`) without an `Authorization: Bearer` header are protected by `CsrfPostureFilter`, which rejects cross-site "simple" requests (`application/x-www-form-urlencoded`, `multipart/form-data`, `text/plain`, or empty `Content-Type`) with `403` unless `Content-Type: application/json`, a custom `X-Requested-With` header, or a valid double-submit `X-XSRF-TOKEN` header matching the `XSRF-TOKEN` cookie is present. The `/csrf` endpoint returns the current token for browser clients. Enrollment and capture require `INSTITUTION_ADMIN`, `HOD`, or `TEACHER` roles, review and analytics remain role restricted, `POST /admin/users/{id}/unlock` and `GET /admin/auth-events` require `INSTITUTION_ADMIN`, and administrative CRUD/retention endpoints require `INSTITUTION_ADMIN` or `HOD`. `PLATFORM_OWNER` has no implicit cross-tenant bypass.

## Multi-Tenant Isolation (B1a)

- Authentication embeds `tenant_id` and `role` into the signed JWT (`JwtUtil`), and `JwtAuthenticationFilter` populates a request-scoped `TenantContext` (always cleared in `finally`).
- All 21 strictly tenant-owned JPA entities extend `TenantScopedEntity` and are protected by Hibernate's `tenantFilter` (`tenant_id = :tenantId`) plus `TenantAwareJpaRepositoryImpl` for `findById`/`existsById`/`deleteById` lookups.
- Cross-tenant ID lookups return HTTP `404` (never `403` and never data) across REST endpoints, PDF/XLSX exports, ERP sync, and Thymeleaf `/review/{sessionId}`.
- MinIO/local photo objects are only resolved via tenant-scoped DB rows. RabbitMQ messages carry `tenantId` and scheduled jobs iterate active tenants under `TenantContext.runWithTenant(...)`. See [docs/tenancy.md](tenancy.md).

Camera stream URLs are restricted to `rtsp://` and are rejected when the hostname is localhost, loopback, link-local, private/site-local, multicast, cloud metadata, or otherwise cannot be resolved. Camera credentials are encrypted with AES-GCM using the configured `classsight.camera.credential-key`. Automated key-versioned rotation is not implemented yet: changing the key without re-encrypting existing values would make them unreadable. Before production, an operator must export the original plaintext credentials from the authoritative camera inventory, pause camera writes, re-encrypt each credential with the new key through a controlled migration utility, verify camera access, then remove the old key. This manual process is a documented limitation, not a claim of automated rotation.

Unexpected Spring API errors return a generic message without stack traces, database details, or filesystem paths. The face service similarly suppresses exception text for unexpected 500 responses while retaining aggregate operational logging.

## Pending Security Work

- **Biometric storage:** Face embeddings ARE encrypted at rest (AES-256-GCM envelope, see "Privacy & Biometric Protection (B3)" below); plaintext columns are NULL for new writes and are nulled by the verified backfill. Captured photos remain unencrypted in object storage — see the honesty statement in that section.
- **Next.js 15/16 major migration needed:** `frontend-next` stays on Next.js `14.2.35` during SEC14 (fixing `CVE-2025-29927`, `CVE-2024-51479`, `GHSA-5j59-xgg2-r9c4`, `GHSA-mwv6-3258-q52c`, plus `postcss 8.5.34` and `source-map-js 1.3.0`); the remaining 12 Next.js CVEs/GHSAs require a breaking major migration to Next.js 15/16.
- **Spring Boot 4.0 / Spring Framework 7 major migration needed:** `backend-spring` runs Spring Boot `3.5.16` (Spring Framework `6.2.19`); the 2 remaining `spring-webmvc` CVEs require Spring Framework `7.0.9+` (Spring Boot 4.x).
- **Face recognition library pin:** `facenet-pytorch 2.6.0` (latest on PyPI) pins `Pillow<10.3.0,>=10.2.0`, and upgrading to `Pillow 13.0.0` broke MTCNN image decoding in the frozen pipeline; resolving Pillow CVEs requires replacing or migrating `facenet-pytorch` with full pipeline recalibration.

## Accepted risks

Every entry below corresponds to a single-advisory entry in `.trivyignore` with review due by `2027-01-31`.

| Package | Version | Advisory | Severity | Fixed Version | Why Not Fixed Now | Planned Stage | Review By |
|---|---|---|---|---|---|---|---|
| `org.springframework:spring-webmvc` | `6.2.19` | `CVE-2026-47884` | CRITICAL | `7.0.9` | Requires Spring Boot 4 / Spring Framework 7 major upgrade | Spring Boot 4 migration | `2027-01-31` |
| `org.springframework:spring-webmvc` | `6.2.19` | `CVE-2026-47890` | CRITICAL | `7.0.9` | Requires Spring Boot 4 / Spring Framework 7 major upgrade | Spring Boot 4 migration | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112393` | CRITICAL | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112398` | CRITICAL | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112403` | CRITICAL | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112900` | CRITICAL | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2024-28219` | HIGH | `10.3.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0` | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112390` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112392` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112397` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112399` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112400` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112402` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112404` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112406` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112892` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112893` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112894` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112895` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112896` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112897` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-112902` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-128067` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-54058` | HIGH | `12.3.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0` | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-54059` | HIGH | `12.3.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0` | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-54060` | HIGH | `12.3.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0` | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-55379` | HIGH | `12.3.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0` | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-55380` | HIGH | `12.3.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0` | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-59197` | HIGH | `12.3.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0` | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-59199` | HIGH | `12.3.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0` | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-59200` | HIGH | `12.3.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0` | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-59204` | HIGH | `12.3.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0` | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-59205` | HIGH | `12.3.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0` | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-96637` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-96640` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-96642` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-96644` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `Pillow` | `10.2.0` | `CVE-2026-96778` | HIGH | `13.0.0` | `facenet-pytorch 2.6.0` pins `Pillow<10.3.0,>=10.2.0`; `13.0.0` broke MTCNN decode | Recognition pipeline v2 | `2027-01-31` |
| `next` | `14.2.35` | `CVE-2026-75604` | CRITICAL | `15.5.24, 16.3.3` | Requires Next.js 15/16 major migration | Frontend Next 15/16 migration | `2027-01-31` |
| `next` | `14.2.35` | `GHSA-2464-fhr4-w9xw` | CRITICAL | `15.5.28, 16.4.1` | Requires Next.js 15/16 major migration | Frontend Next 15/16 migration | `2027-01-31` |
| `next` | `14.2.35` | `GHSA-2xp9-vwfh-vxw4` | CRITICAL | `15.5.24, 16.3.3` | Requires Next.js 15/16 major migration | Frontend Next 15/16 migration | `2027-01-31` |
| `next` | `14.2.35` | `CVE-2026-44573` | HIGH | `15.5.16, 16.2.5` | Requires Next.js 15/16 major migration | Frontend Next 15/16 migration | `2027-01-31` |
| `next` | `14.2.35` | `CVE-2026-44578` | HIGH | `15.5.16, 16.2.5` | Requires Next.js 15/16 major migration | Frontend Next 15/16 migration | `2027-01-31` |
| `next` | `14.2.35` | `CVE-2026-64641` | HIGH | `15.5.21, 16.2.11` | Requires Next.js 15/16 major migration | Frontend Next 15/16 migration | `2027-01-31` |
| `next` | `14.2.35` | `CVE-2026-64645` | HIGH | `15.5.21, 16.2.11` | Requires Next.js 15/16 major migration | Frontend Next 15/16 migration | `2027-01-31` |
| `next` | `14.2.35` | `CVE-2026-64649` | HIGH | `15.5.21, 16.2.11` | Requires Next.js 15/16 major migration | Frontend Next 15/16 migration | `2027-01-31` |
| `next` | `14.2.35` | `CVE-2026-94482` | HIGH | `15.5.28, 16.4.1` | Requires Next.js 15/16 major migration | Frontend Next 15/16 migration | `2027-01-31` |
| `next` | `14.2.35` | `GHSA-8h8q-6873-q5fj` | HIGH | `15.5.16, 16.2.5` | Requires Next.js 15/16 major migration | Frontend Next 15/16 migration | `2027-01-31` |
| `next` | `14.2.35` | `GHSA-h25m-26qc-wcjf` | HIGH | `15.0.8+..16.1.5+` | Requires Next.js 15/16 major migration | Frontend Next 15/16 migration | `2027-01-31` |
| `next` | `14.2.35` | `GHSA-q4gf-8mx6-v5v3` | HIGH | `15.5.15, 16.2.3` | Requires Next.js 15/16 major migration | Frontend Next 15/16 migration | `2027-01-31` |

## Privacy & Biometric Protection (B3)

### Encryption at rest (face embeddings)

- Face embeddings (legacy `students.face_embedding*` columns and every `student_face_embeddings` row, all model versions/dimensions) are stored as AES-256-GCM ciphertext: `embedding_ciphertext` + `embedding_nonce` (12-byte) + `embedding_key_id` + `embedding_sha256` (SHA-256 of the canonical plaintext, used for verification).
- Envelope scheme: each row gets a random 256-bit data key; the data key is wrapped by a master key from `ENCRYPTION_MASTER_KEYS` (`kid1:base64,kid2:base64`). Rotation = append a new key id; old ids remain decrypt-only. Keys live only in env/config — never in the database.
- The dev default key id `dev` is publicly known and is **refused by `ProdConfigValidator` under the `prod` profile**.
- Decryption happens only in memory while building the recognition gallery (`AttendanceRecognitionService`, `AsyncRecognitionService`). A wrong/absent key fails with a clear `CryptoException`.
- Plaintext columns are NULL for all new writes; `EmbeddingEncryptionBackfill` encrypts + verifies (decrypt == original AND sha256 match) + NULLs legacy plaintext per row at startup, in batches.

**Honesty statement:** "Face embeddings are encrypted at rest (AES-256-GCM, key held outside the database). Captured photos are stored in object storage without application-level encryption."

### Consent model

- `students` carries `consent_given`/`consented_at`/`consented_by` (legacy, kept working) plus authoritative `consent_given_at`, `consent_version`, `consent_withdrawn_at` (V28). **Active consent = `consent_given = true` AND `consent_withdrawn_at IS NULL`** (`Student.hasActiveConsent()`).
- The recognition gallery (`hasFaceReference` in `AttendanceRecognitionService`, used by both sync and RabbitMQ/async paths via `recognitionCandidatesFor`) skips any student without active consent — their embeddings are never decrypted or sent to the face service. Such students still get a manual-review attendance record (`INCOMPLETE` face data).
- Enrollment endpoints (`enroll-single`, `enroll/{rollNumber}`, `bulk-enroll`, `recapture`, `enroll-frame`) require explicit `consentGiven=true`; recording consent sets the new lifecycle fields and clears any prior withdrawal (explicit re-consent).
- `POST /admin/students/{id}/consent/withdraw` (INSTITUTION_ADMIN/HOD): stamps `consent_withdrawn_at`, deletes ALL `student_face_embeddings` rows, clears the legacy primary ciphertext columns, deletes the stored face photo object, and writes a `CONSENT_WITHDRAWN` `auth_events` row. Idempotent; cross-tenant → 404.
- Under-18: `guardian_consent_recorded` + `guardian_consent_recorded_at` are **record-only** fields (`POST /admin/students/{id}/guardian-consent`). The application makes NO legal-compliance claim — **a lawyer must review the consent text, versioning and under-18/guardian flow before production use.**
- `StudentResponse` (used by `GET /students` and `GET /admin/students`) exposes the lifecycle fields (`consentGivenAt`, `consentVersion`, `consentWithdrawnAt`, `guardianConsentRecorded(At)`, `hasActiveConsent`) so admin UIs can render consent state; raw embeddings/ciphertext are never serialized.

### Retention

- `PrivacyRetentionService` runs nightly (cron `privacy.retention-cron`, default 03:00) and on demand via `POST /admin/privacy/retention/run?dryRun=`.
- Per tenant under `TenantContext`: sessions older than the retention window have `captured_photo_path` and every `captured_photo_paths` entry cleared in the DB and the corresponding storage objects deleted. Attendance sessions/records are always kept.
- Retention window = the tenant override capped at the plan's `retentionDays` maximum; absent an override the plan value applies (global `privacy.retention-days`, default 30, remains the fallback for an unlimited plan).
- Every run writes one `purge_reports` row per tenant (sessions scanned, photos found, storage objects deleted, rows cleared, errors, JSONB details); `dryRun=true` counts without deleting.

### Student data rights

- `GET /admin/students/{id}/export` → `application/zip` with `profile.json`, `attendance.json`, `consent.json`. Contains NO embeddings, ciphertext, nonces, key ids or storage object keys. Writes `STUDENT_EXPORTED`.
- `DELETE /admin/students/{id}` → full delete: attendance records, disputes, override audits, leaves, enrollments, face-embedding rows, face photo object, then the student row. Writes `STUDENT_DELETED`.
- Both are tenant-scoped (cross-tenant → 404), write the existing typed `auth_events`, and are also recorded by B2's generic `audit_log`.

### Backups

- `docker compose --profile backup up -d` starts `backup-postgres` (nightly `pg_dump -Fc` → host folder outside the repo, 14-day rotation) and `backup-minio` (`mc mirror` of the captures bucket → host folder, 14-day rotation). Default target: `C:/Users/vishe/OneDrive/Desktop/Goal/db-dumps/auto` (override with `CLASSSIGHT_BACKUP_DIR`). Restore runbook: [docs/operations.md](operations.md). Proof: `.work/logs/b3/backup_restore_proof.txt`.

### Known limits

- MinIO bucket contents and the DB dumps are NOT encrypted at rest by the application; protect the host folder and MinIO volume accordingly.

## Student/parent portals and integrations (B4)

- Student portal identities use the `students.user_id` link; `STUDENT` accounts cannot select another student by supplying a roll number. Claim requests are authenticated, same-tenant and administrator-approved before linking. Existing student routes and shapes remain available.
- Parent access is read-only. Each parent response joins `guardian_links` using both the authenticated user ID and active tenant; foreign or unlinked student IDs return 404. Parent account invites carry one target student and create the link only upon acceptance. The guardian-consent fields record institution activity only; a lawyer must review under-18 consent flows.
- Webhook endpoint secrets use the existing B3 AES-256-GCM envelope (`ciphertext`, nonce, key id); raw secrets are returned only on creation/rotation. API keys use SHA-256 hashes and are returned only once. Scope enforcement and tenant filtering happen on the server, not in frontend visibility.
- Webhook egress allows only HTTP(S), forbids credentials/fragments and disables redirects. Prod rejects any DNS result outside public address space, including loopback, private, link-local, multicast, reserved, and unresolved targets. The development profile requires an exact configured hostname allow-list. Targets are revalidated at delivery; an egress firewall is still recommended to reduce DNS-rebinding and routing risk.
- Webhook retries are bounded, use exponential backoff, and persist status/attempt/response code. Signature input is `timestamp + "." + exact_body`; receivers must validate timestamps, compare HMAC values in constant time, and deduplicate by `X-ClassSight-Delivery`.
- External API access logs store key ID, route, HTTP status, tenant and timestamp; they exclude key values and request payloads. Parent alerts are a read-only 75% attendance threshold view, not a notification or emergency service.
- Named ERP/LMS connectors, inbound webhooks, and non-email external notification delivery are NOT BUILT.
- Backups run only while the `backup` profile containers are up; they are not a substitute for off-site/managed backups.
- Withdrawal deletes current biometric material; historical `auth_events`/attendance metadata are retained per the audit/attendance model.
- Consent versioning is a single `v1` string today; real consent-text versioning and guardian workflows need legal review (see above).

## Local production readiness (B5)

- `docker-compose.prod.yml` is a laptop-only overlay. Caddy uses `tls internal` and publishes HTTP/HTTPS only on `127.0.0.1`; Postgres, MinIO, RabbitMQ, Mailpit, Spring, face-service and Prometheus have no host port mappings. The frontend and backend share one origin through explicit Caddy routes; Actuator is never routed by Caddy.
- The internal app network has no direct external route. Caddy and Grafana additionally join a loopback-published ingress network; only Spring joins a separate egress network for SMTP and webhooks. Actuator health/metrics/Prometheus is exposed only on the private Compose network; `SecurityConfig` permits those endpoints, so do not publish or proxy them.
- Prod services have restart policies, JSON log rotation, health checks and memory/CPU caps. The backend and face service run as UID 10001, frontend as its existing unprivileged user, and Caddy/Prometheus/Grafana plus data services use non-root runtime accounts. Short-lived permission initializers prepare MinIO/Caddy volumes; the services themselves are non-root.
- `.env.prod.example` contains placeholders only. `scripts/New-ProdSecrets.ps1` writes per-run random secrets outside the repository with a user-only Windows ACL. `scripts/Test-ProdStack.ps1` uses a separate `classsight-b5` Compose project and separate data volumes; teardown cannot affect the development database/objects. It tests Secure cookies and the Caddy login/capture/review/finalize path using a generated blank frame, then restores/verifies the dev stack.
- Spring Actuator exposes health, info, metrics and Prometheus only. The optional `observability` profile provisions Prometheus and Grafana with a dashboard for request rate, HTTP 5xx rate, 401 login failures, outbox backlog and p95 capture latency. Grafana is bound to loopback; Prometheus has no published port.
- **Local TLS is not public TLS:** Caddy's local CA is not publicly trusted. Its test client disables validation only for `https://localhost`; no public tunnel or hosted deployment was performed.
- **Mail is not verified:** the generated smoke environment uses `smtp.invalid` (non-deliverable) solely to satisfy the existing prod host guard. Real SMTP TLS/auth, sender-domain and delivery remain go-live blockers.

### Final B5 accepted operational risks and blockers

These are not blanket vulnerability suppressions; CVEs remain listed individually in the table above and in `.trivyignore`.

| Risk | Status | Mitigation / go-live gate |
|---|---|---|
| Caddy's `tls internal` certificate is local-only and untrusted by default | Accepted for loopback smoke only | Replace with publicly trusted TLS and a real hostname before hosting; do not treat it as public TLS |
| No SMTP provider has been tested; `smtp.invalid` cannot deliver mail | NOT VERIFIED; go-live blocker | Configure provider TLS/auth, verified sender and prove delivery |
| MinIO capture photos are not application-encrypted at rest | Accepted limitation; risk review required | Enable and verify host/storage encryption or accept residual exposure through a documented owner decision |
| Guardian/under-18 consent, notices and biometric practices lack legal review | NOT VERIFIED; go-live blocker | Qualified legal review before real student data |
| No external tunnel, cloud hosting, off-host encrypted backup or hosted restore was run | NOT VERIFIED; go-live blocker | Complete hosting and restore checklist in [docs/deployment.md](deployment.md) |
| Spring Framework, Next.js and Pillow advisories remain accepted | Temporarily accepted for local B5; production approval pending | Per-advisory decisions/review dates are in `.trivyignore` and the table above; revisit by `2027-01-31` and run the complete regression after upgrades |

The B5 runbook lists every remaining NOT VERIFIED item and exact required evidence in [docs/deployment.md](deployment.md).

## v0.7.0 release hardening

- **Security headers:** `ApiSecurityHeadersFilter` sets CSP (`default-src 'none'`, `frame-ancestors 'none'`), `X-Frame-Options: DENY`, `nosniff`, `Referrer-Policy: no-referrer`, `Permissions-Policy` and HSTS on all JSON API prefixes. Legacy Thymeleaf pages keep framework defaults. The Next.js app sends its own CSP via `next.config.js` (`script-src` allows `checkout.razorpay.com` for hosted checkout only; `frame-src` allows `api.razorpay.com`/`checkout.razorpay.com`; `camera=(self)` for in-app capture).
- **Face-service authentication:** every endpoint except `/health` now requires the `X-Face-Service-Key` shared secret when `FACE_SERVICE_API_KEY` is set. The backend sends it on `/recognize`, `/detect-faces` and `/enroll`. Production compose does not publish port 8000 at all; dev compose keeps it for local testing but the key is required once configured.
- **Session management:** `GET /auth/sessions` lists active refresh-token families (user agent, IP, issued/expiry, current-session flag); `DELETE /auth/sessions/{familyId}` revokes one family owned by the caller. `POST /auth/logout-all` revokes everything.
- **Compulsory 2FA:** `PLATFORM_OWNER` and `INSTITUTION_ADMIN` can no longer log in without TOTP — unenrolled admins get the same enrollment challenge as the owner. `/auth/2fa/disable` is blocked for any role where `isRequired()` is true and already required password + TOTP code.
- **CSV formula injection:** both CSV escapers (`LocalCsvErpProvider.csvValue`, `ErpGridService.escapeCsv`) now prefix `'` on leading `= + - @ TAB CR`. XLSX cells are written as strings (not formulas) and were already safe.
- **Scans (v0.7.0):** gitleaks (full history) found 21 hits — all test fixtures, deleted `FINAL_MASTER.md`, and expired demo JWTs in `runtime-check/`; no live secrets. Trivy: `backend-spring` and `face-service-fastapi` OS-package findings reduced to **0** via `apk upgrade`/`apt-get upgrade` in the Dockerfiles; remaining language-package advisories (Spring WebMVC CVE-2026-47884/47890, Pillow/torch/Next.js transitive CVEs) are individually listed in `.trivyignore` with review date `2027-01-31`. ZAP baseline against the local stack: **0 FAIL**, 6 WARN (info disclosure in URL params, suspicious comments in `favicon.svg`, `X-Powered-By` — fixed via `poweredByHeader: false`, non-storable content, CSP `unsafe-inline` for `script-src`, missing COEP). Semgrep: 66 findings triaged — k8s `securityContext` hardened (non-root app pods, `allowPrivilegeEscalation: false`, dropped caps, RuntimeDefault seccomp; infra pods keep image-managed users), dependabot 7-day cooldown added, bcrypt hashes in Flyway seeds and eval-script urllib are accepted/false-positive; `tainted-file-path` in `StudentController` photo upload reviewed — the upload is validated (`imageUploadValidator`) and streamed to the face service; no user-controlled filesystem path is used (false positive). See `.work/` scan logs.
- **Backups:** `scripts/backup-db.sh` produces `pg_dump -Fc` and refuses to write an unencrypted dump unless `BACKUP_ALLOW_UNENCRYPTED=1` is explicitly set for throwaway data; with `BACKUP_PASSPHRASE` it writes AES-256-CBC (`-pbkdf2 -iter 200000`) `.dump.enc`. `docker compose --profile backup` encrypts its Postgres dump the same way (image `postgres:15`, which ships `openssl`) and skips the dump when `BACKUP_PASSPHRASE` is unset. `scripts/restore-db.sh` restores plain or `.enc` dumps into a target DB. Restore path verified into a scratch database (row counts checked). The MinIO capture-photo mirror is still plaintext (documented limitation above).
- **Docs:** `docs/threat-model.md` (assets, boundaries, threat table, findings) and `docs/incident-plan.md` (severity, detection, playbooks, comms).
- **Dependabot:** `.github/dependabot.yml` covers maven, npm, pip, docker and github-actions weekly.
- **Known open items:** `.env` was removed from the git index and is now untracked/ignored; its earlier commits remain in history (no history rewrite). Local `JWT_SECRET` and `FACE_SERVICE_API_KEY` were rotated after removal; if this repository is ever shared, treat the historical dev values as public and rotate any other copies. VGGFace2 pretrained weights carry a non-commercial research licence — see `docs/threat-model.md` § licence; commercial use needs owner decision. Next.js 14 / Spring Boot 3 / Pillow 10 accepted risks unchanged (`.trivyignore`, review `2027-01-31`).
