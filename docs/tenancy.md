# ClassSight Multi-Tenancy Architecture (B1a)

ClassSight isolates every institution ("tenant") at the database, repository, service, API, background-job, and storage-access layers.

## 1. Tenant & Role Model

- **`tenants` table** (added in `V19__tenants_and_roles.sql`):
  - `id` (`BIGSERIAL PRIMARY KEY`), `name`, `slug` (`UNIQUE`), `status` (`ACTIVE` or `SUSPENDED`), `created_at`, `updated_at`.
  - Default seeded tenant: `Demo Institution` (`slug = 'demo'`, `status = 'ACTIVE'`, Advanced plan in B2).
  - New self-service tenants default to the Essential plan; `/public/plans` exposes the canonical feature/limit catalog.
- **Roles (`User.Role`)**:
  - `PLATFORM_OWNER`: platform-level operator role (`users.tenant_id` may be `NULL`). Receives **no implicit cross-tenant bypass** in B1a; any query executed under `PLATFORM_OWNER` uses sentinel `-1L` and matches zero tenant-owned rows.
  - `INSTITUTION_ADMIN` (migrated from `ADMIN`): institution administrator (`tenant_id` required).
  - `HOD`, `TEACHER`, `STUDENT`: department/faculty/student roles (`tenant_id` required).
  - Enforced in PostgreSQL by `users_role_check` and `users_tenant_required_check` (`CHECK (role = 'PLATFORM_OWNER' OR tenant_id IS NOT NULL)`).

## 2. Table Classification (24 Existing Tables + `tenants`)

| Classification | Tables | Notes |
|---|---|---|
| **Global / Root** | `tenants`, `flyway_schema_history` | Tenant registry and Flyway migration ledger; no `tenant_id`. |
| **Deferred (Untouched in B1a)** | `refresh_tokens` | Empty table from `V10`; scoped indirectly via `user_id -> users.tenant_id`, deferred to B1b. |
| **Tenant-Owned (nullable for `PLATFORM_OWNER`)** | `users` | `tenant_id BIGINT NULL REFERENCES tenants(id)` with `users_tenant_required_check`. `username` and `email` remain globally unique so `POST /auth/login` stays unchanged. |
| **Tenant-Owned (`NOT NULL`)** | `rooms`, `cameras`, `subjects`, `class_sections`, `faculty_subject_assignments`, `students`, `student_face_embeddings`, `student_enrollments`, `attendance_sessions`, `attendance_records`, `erp_sync_records`, `erp_sync_audits`, `academic_terms`, `holidays`, `timetable_slots`, `class_sessions`, `teacher_leaves`, `late_capture_audit`, `attendance_disputes`, `attendance_override_audit`, `student_leaves` | `tenant_id BIGINT NOT NULL REFERENCES tenants(id)` + `idx_<table_>_tenant_id`. Per-institution unique constraints (`rooms.name`, `subjects.code`, `class_sections.name`, `students.roll_number`, `student_enrollments`, `erp_sync_records`, `academic_terms` active term, `holidays` term+date) are composite with `tenant_id`. |

## 3. How Tenant Scoping Works

1. **JWT & Request Filter (`JwtUtil`, `JwtAuthenticationFilter`, `TenantContext`)**:
   - `POST /auth/login` embeds `tenant_id` (if non-null) and `role` claims in the JWT.
   - `JwtAuthenticationFilter` reads `tenant_id` and `role` (falling back to the user record if absent), populates the `ThreadLocal` `TenantContext`, and always calls `TenantContext.clear()` in a `finally` block.
   - `GET /auth/me` returns `role` and `tenant: { id, name, slug }` (or `null` for `PLATFORM_OWNER`).
2. **Automatic Insert Assignment & Update Guard (`TenantScopedEntity`, `TenantEntityListener`)**:
   - All tenant-owned JPA entities extend `TenantScopedEntity`.
   - `@PrePersist` populates `tenant_id` from `TenantContext`; `@PreUpdate` rejects any cross-tenant modification.
3. **Repository-Level Isolation (`TenantAwareJpaRepositoryImpl`, `TenantJpaRepositoryFactoryBean`)**:
   - A Spring Data JPA `RepositoryProxyPostProcessor` enables Hibernate's `tenantFilter` (`tenant_id = :tenantId`) before any derived or `@Query` method executes on a `TenantScopedEntity` repository.
   - `TenantAwareJpaRepositoryImpl` overrides `findById`, `existsById`, `findAllById`, `deleteById`, `delete`, and `save` (where `EntityManager.find` bypasses Hibernate `@Filter`), detaching and hiding any row whose `tenant_id` does not match `TenantContext.getEffectiveTenantId()`.
4. **404 Semantics (`ResourceNotFoundException`, `TenantGuard`)**:
   - Looking up or mutating another tenant's row by ID returns **404 Not Found** (never 403, never 400, never data) across REST controllers, exports, analytics, and Thymeleaf `/review/{sessionId}`.
5. **Async Jobs, Recognition, Scheduled Tasks, & Storage**:
   - **Face recognition (`face-service-fastapi`)**: remains frozen; tenant isolation is enforced in the Spring backend by passing only enrolled students of the session's tenant.
   - **RabbitMQ (`AsyncRecognitionService`)**: carries `tenantId` in `capture.request` messages and runs `consumeResult` inside `TenantContext.runWithTenant(...)`.
   - **Scheduled jobs (`CameraHealthMonitor`, `PrivacyRetentionService`, `TimetableService.markMissedSessions`)**: iterate over `ACTIVE` tenants and execute each pass inside `TenantContext.runWithTenant(...)`.
   - **MinIO / Local Capture Storage**: objects are only reachable via tenant-scoped DB rows (`Student.facePhotoPath`, `AttendanceSession.capturedPhotoPath(s)`), so cross-tenant requests fail with 404 before any storage read.

## 4. How to Add a New Tenant-Owned Table Safely

1. **Flyway Migration**:
   - Add `tenant_id BIGINT NOT NULL REFERENCES public.tenants(id)` (or add nullable -> backfill -> `SET NOT NULL` if the table already has rows).
   - Add `CREATE INDEX idx_<table_>_tenant_id ON public.<table_> (tenant_id);`.
   - Scope any uniqueness constraints to `(tenant_id, ...)` instead of global columns.
2. **JPA Entity**:
   - Extend `TenantScopedEntity` (never add raw `tenantId` fields that bypass `@Filter` / `TenantEntityListener`).
   - Avoid unguarded bidirectional `@OneToMany` / lazy-proxy Jackson serialization cycles (`@JsonIgnore` / `@JsonIgnoreProperties`).
3. **Controllers & Services**:
   - Never call `UserRepository.findById` or native SQL without `TenantGuard.matchesCurrentTenant(...)` or an explicit `WHERE tenant_id = :tenantId`.
   - Return `404` (`ResponseEntity.notFound().build()` or `ResourceNotFoundException`) when an ID lookup or foreign reference is absent in the caller's tenant.
4. **Tests**:
   - Add unit/controller scoping tests in `backend-spring/src/test` and cross-tenant isolation assertions in `tests/api/test_cross_tenant_isolation.py` using the `RTC_` prefix with full cleanup.

## B1c Additions — Signup Tenants, Invites & Join Requests

- **Self-service signup creates a tenant**: `POST /auth/signup` inserts a new `tenants` row (`ACTIVE`, collision-safe `slug` = slugified institution name + random suffix, retried on unique violation inside a `REQUIRES_NEW` transaction) and the first `INSTITUTION_ADMIN` user bound to it. The new tenant sees none of Demo Institution's data — every tenant-owned table is filtered by `tenant_id` as in B1a.
- **`email_verification_tokens` / `password_reset_tokens`** carry a nullable `tenant_id` FK copied from the owning user (used for tenant-scoped audit only; lookups are by global unique `token_hash`). They are plain entities — token possession is the capability, so no tenant filter is applied on the public verify/reset paths.
- **`invites` and `join_requests` are `TenantScopedEntity`s** (`tenant_id NOT NULL`): repository filters + `TenantGuard` make foreign-tenant IDs return 404 on every `/admin/**` endpoint. `email_outbox.tenant_id` is nullable metadata only (the outbox entity is deliberately NOT tenant-scoped so the scheduled sender can drain all tenants' mail without a `TenantContext`).
- **Invite acceptance** runs without a `TenantContext` (public endpoint): the invite row is located by `token_hash`, and the created `User` is pinned to `invite.tenant_id` explicitly — the user can then only ever see their own tenant's data.
- **Join requests** are submitted against a public slug lookup (`/auth/institutions/lookup`, ACTIVE tenants only); approval creates a normal tenant-scoped invite, so the accepted user lands inside the requesting tenant.

## B2 Additions — Plans, Audit, Notifications and TOTP

- `subscriptions`, `plan_change_events`, `notification_preferences`, `notification_dispatches` and `audit_log` carry tenant IDs and use the same tenant repository filter. `user_totp` and `two_factor_challenges` also bind to the owning tenant/user; recovery-code rows are reachable only through their globally unique user ID.
- Admin reads for `/admin/plan`, `/admin/notification-preferences` and `/admin/audit-log` use the request's `TenantContext`; scheduled notification work explicitly binds each active tenant before reading students, attendance and recipients.
- `/owner/**` remains the only plan-management cross-tenant surface and requires `PLATFORM_OWNER`. The affected tenant is loaded as a root record, then plan/subscription/event/audit writes and transaction commit are performed under `TenantContext.runWithTenant(tenantId, ...)`.
- Audit updates and direct deletes are rejected by a database trigger. V32 permits only the nested actor-FK nulling required when deleting a user and direct tenant cascade deletes; deleting a tenant is the lifecycle boundary that removes its audit data. No API exposes tenant deletion.
