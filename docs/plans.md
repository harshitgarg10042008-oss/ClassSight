# Plans, usage, billing model and entitlements (B2)

## Canonical catalog

`backend-spring/src/main/resources/plans.yml` is the only plan/limit/feature assignment source. `GET /public/plans` exposes that catalog to public pricing pages, workspace entitlements and tenant admins. The frontend does not contain a second plan matrix.

The catalog defines Essential, Pro and Advanced with cumulative FT01–FT29 entitlements. Per-plan `monthly`/`yearly` prices remain `null`; the locked Rs bundle/flexible/discount math lives in `billing.bundles`, `billing.terms` and `billing.discounts` in the same file and is exposed by `GET /public/plans` and `POST /public/plans/calculate`. A `null` limit means unlimited:

| Limit | Essential | Pro | Advanced |
|---|---:|---:|---:|
| Students | 500 | 3,000 | Unlimited |
| Teachers | 25 | 100 | Unlimited |
| Rooms | 10 | 50 | Unlimited |
| Cameras | 5 | 25 | Unlimited |
| Monthly attendance captures | 1,000 | 10,000 | Unlimited |
| Capture-photo retention (days) | 30 | 90 | Unlimited |

These are configurable defaults, not prices or a promise of service capacity. New tenants start on Essential; the seeded Demo Institution uses Advanced. V31 adds `tenants.plan_key` with the Essential default and does not rewrite existing tenant values. Subscription initialization records `TRIAL` status and a start timestamp without collecting payment; no trial end date or automatic billing is configured.

## Enforcement and plan management

- `GET /admin/plan` returns the tenant plan, available features, limits, usage counters and subscription status. The plan screen shows usage bars and explains when a plan limit is reached.
- `PlanGuard` checks student, teacher, room and camera creation; monthly attendance captures; multi-shot capture; notification preferences; plan-gated audit-log access and audit export; timetable, analytics/reports, disputes, leave, on-duty, parent portal, API keys/webhooks, enforced-2FA policy and bulk correction. A denial is HTTP 403 with `{ "code": "PLAN_LIMIT" | "PLAN_FEATURE", "key": "...", "limit": ... }`. Resource lookups run before feature checks on id-based endpoints so foreign-tenant ids still return 404.
- Usage reads run under the active `TenantContext`; all comparisons are server-side. Unit tests use small mocked quotas and do not depend on the catalogue's real capacity values.
- `PLATFORM_OWNER` plan changes use only `/owner/tenants/{tenantId}/plan`. The endpoint accepts a plan and subscription status, records `plan_change_events` and an audit row, and returns `paymentTaken: false`. Tenant administrators cannot call this cross-tenant surface.
- No payment gateway, card data, invoice collection or automatic renewal is implemented. `NoopProvider` is the default; `SandboxProvider` is a test-only model.

## Notifications

Tenant administrators manage preferences at `GET/PUT /admin/notification-preferences` (also available from Workspace → Settings → Notifications). The attendance threshold defaults to 75%. A tenant-scoped daily job can enqueue email low-attendance alerts and teacher summaries.

All delivery uses the B1c outbox. EMAIL rows use the existing sender and templates. SMS and WhatsApp rows are explicitly marked `STUB_NOT_SENT`; no provider is contacted and the UI labels both channels as unsent. Dispatch claims are idempotent and tenant/date scoped so overlapping jobs do not duplicate notifications.

## Audit log

`GET /admin/audit-log` supports action/entity/date filters and bounded paging; `GET /admin/audit-log/export` (FT27, Advanced) streams up to 10,000 matching rows as CSV or JSON with spreadsheet-formula protection. Admin mutations, data exports, plan changes and 2FA enrollment/disable events are recorded with tenant, actor/resource IDs, timestamp, request IP and a minimal summary. Request bodies, tokens, names, email addresses and other user-provided data are not included. Reads are tenant-scoped and available on plans that include FT13.

The database blocks direct audit-log updates and deletes. Tenant deletion is the only supported retention boundary; rows are removed only by the database's tenant cascade, while direct row deletion still fails.

## Two-factor authentication

See [docs/auth.md](auth.md) for RFC 6238 details and endpoints, and [docs/security.md](security.md) for secret handling and lockout limits. Users enroll from Workspace → Settings → Two-factor security. The 20-byte Base32 secret is encrypted with the existing B3 envelope key; ten recovery codes are shown once and stored as hashes. Login challenges are short-lived and single-use, not access tokens. Institution admins may require 2FA for all current admins only after every admin is enrolled; an enforced admin cannot disable their own 2FA.

## Local verification

```powershell
Set-Location frontend-next
npm run typecheck
npm run test:plans
npm run test:owner-config
npm run build

Set-Location ..
docker compose build backend-spring
docker compose up -d backend-spring
pytest tests/api/test_b2_workflows.py tests/e2e/test_b2_workflows.py
```

The full API and browser RTC suites should be run twice, with backend restart between runs for in-memory rate-limit buckets. RTC test tenants, users, challenges, recovery codes, notifications, audit rows and Mailpit messages are cleaned up by their fixtures.
