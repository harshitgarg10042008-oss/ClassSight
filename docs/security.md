# ClassSight Security Notes

Authentication uses short-lived JWT access tokens in the `cs_access` `HttpOnly` cookie (`SameSite=Lax`, `Path=/`) and opaque 256-bit rotating refresh tokens (SHA-256 hashed in `refresh_tokens`) in `cs_refresh` (`HttpOnly`, `SameSite=Strict`, `Path=/auth`), with reuse detection, account lockout, Bucket4j rate limiting, and `ProdConfigValidator` fail-fast checks under the `prod` profile. See [docs/auth.md](auth.md) for the full authentication specification.

State-changing requests (`POST`, `PUT`, `PATCH`, `DELETE`) without an `Authorization: Bearer` header are protected by `CsrfPostureFilter`, which rejects cross-site "simple" requests (`application/x-www-form-urlencoded`, `multipart/form-data`, `text/plain`, or empty `Content-Type`) with `403` unless `Content-Type: application/json`, a custom `X-Requested-With` header, or a valid double-submit `X-XSRF-TOKEN` header matching the `XSRF-TOKEN` cookie is present. The `/csrf` endpoint returns the current token for browser clients. Enrollment and capture require `INSTITUTION_ADMIN`, `HOD`, or `TEACHER` roles, review and analytics remain role restricted, `POST /admin/users/{id}/unlock` and `GET /admin/auth-events` require `INSTITUTION_ADMIN`, and administrative CRUD/retention endpoints require `INSTITUTION_ADMIN` or `HOD`. `PLATFORM_OWNER` has no implicit cross-tenant bypass.

## Multi-Tenant Isolation (B1a)

- Authentication embeds `tenant_id` and `role` into the signed JWT (`JwtUtil`), and `JwtAuthenticationFilter` populates a request-scoped `TenantContext` (always cleared in `finally`).
- All 21 strictly tenant-owned JPA entities extend `TenantScopedEntity` and are protected by Hibernate's `tenantFilter` (`tenant_id = :tenantId`) plus `TenantAwareJpaRepositoryImpl` for `findById`/`existsById`/`deleteById` lookups.
- Cross-tenant ID lookups return HTTP `404` (never `403` and never data) across REST endpoints, PDF/XLSX exports, ERP sync, and Thymeleaf `/review/{sessionId}`.
- MinIO/local photo objects are only resolved via tenant-scoped DB rows. RabbitMQ messages carry `tenantId` and scheduled jobs iterate active tenants under `TenantContext.runWithTenant(...)`. See [docs/tenancy.md](tenancy.md).

Camera stream URLs are restricted to `rtsp://` and are rejected when the hostname is localhost, loopback, link-local, private/site-local, multicast, cloud metadata, or otherwise cannot be resolved. Camera credentials are encrypted with AES-GCM using the configured `classsight.camera.credential-key`. Automated key-versioned rotation is not implemented yet: changing the key without re-encrypting existing values would make them unreadable. Before production, an operator must export the original plaintext credentials from the authoritative camera inventory, pause camera writes, re-encrypt each credential with the new key through a controlled migration utility, verify camera access, then remove the old key. This manual process is a documented limitation, not a claim of automated rotation.

Unexpected Spring API errors return a generic message without stack traces, database details, or filesystem paths. The face service similarly suppresses exception text for unexpected 500 responses while retaining aggregate operational logging.

## Pending Security Work

- **Biometric storage:** Face embeddings are not yet encrypted at rest.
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
