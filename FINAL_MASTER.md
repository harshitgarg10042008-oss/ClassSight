# FINAL_MASTER.md

## STATUS TABLE
| stage | status | HEAD | tag | CI run # | key test totals |
|---|---|---|---|---|---|
| B1c | DONE | d232949 | v0.5.0-alpha.3 | 48736304562 (5/5 success) | face 17, face-eval 24, Maven 67, api 26x2, e2e 4, FE typecheck+build PASS |
| B1d | DONE | bf309a8 | v0.5.0-alpha.4 | 48741265963 (5/5 success) | api 26, e2e 9, FE typecheck+build PASS |
| B3 | DONE | 5b0aeb0 | v0.5.0-alpha.5 | 48778604677 (5/5 success) | face 17, face-eval 24, Maven 91, api 32x2, e2e 13x2, FE typecheck+build PASS |
| B2 | DONE | fb6b4f3 (pushed) | v0.5.0-alpha.6 | 48795384804 (5/5 success) | Maven 96 PASS, API 33x2 PASS, e2e 14x2 PASS, frontend typecheck+build PASS |
| B4 | DONE | a2a0acb | v0.5.0-alpha.7 | 48810626045 (5/5 success) | Maven 99, API 34, e2e 15, B4 RTC API x2, frontend checks PASS |
| B5 | DONE | 24d47b7 | v0.5.0-beta.1 | main 48939713290 (5/5); release 48940134961 (5/5) | face 17, face-eval 24, Maven 100, API 34, E2E 15, frontend typecheck/build demo on/off, Flyway V33, Trivy PASS |

## STAGE B4 - student/parent portals and ERP/LMS connector

1) Built: tenant-bound student account claims and student portal access, PARENT accounts and guardian links/invites, read-only parent attendance summaries/alerts, outbound webhooks with encrypted secrets/HMAC/retry/delivery logs, hashed scoped API keys with paged external student/attendance APIs, and admin/portal UI.
2) Migration: additive V33 only; adds PARENT role/linkage, claim and guardian-link tables, encrypted webhook endpoint/delivery state, API key and access-log tables. Applied over V32; B2 plans/TOTP and B3 embedding encryption remain unchanged.
3) Security: linked STUDENT identity is authoritative for existing student endpoints; parent data queries require tenant+guardian-link joins; cross-tenant IDs return 404. Webhooks use the B3 envelope cipher, signed exact JSON bodies, bounded retries, disabled redirects, production public-address checks and a development hostname allow-list. External keys store hashes only, enforce per-key scope/rate limits, and write access logs.
4) Tests: Maven 99/99 PASS; `tests/api` 34/34 PASS; `tests/e2e` 15/15 PASS; dedicated live B4 portal/integrations API test passed twice; frontend typecheck, production build, plan contract and owner-config checks PASS. B4 browser test covers the student, parent and admin integrations pages.
5) Live checks: student claim/approval, forged roll-number resistance, parent invite/link and foreign-child isolation, external API tenant scoping/scope-denial/revocation, webhook signature and retry-to-delivery PASS; database at V33 and backend health UP.
6) Not built/verified: named ERP/LMS-vendor connectors are explicitly NOT BUILT; generic paged REST endpoints only (CSV import/export is not exposed). Real external webhook destinations were not tested; local receiver only. No production deployment or real SMTP provider.
7) Rollback: pre-stage database dump `C:\Users\vishe\OneDrive\Desktop\Goal\db-dumps\pre-b4-20261211-1925.sql`; after push use normal git revert (never edit V33 or force-push shared history).
8) Commit/CI/tag: `a2a0acb` pushed to `main`; CI run 48810626045 passed all five jobs (frontend, dependency-scan, face-service, backend, containers); annotated tag `v0.5.0-alpha.7` pushed to the same commit.
9) Evidence: `.work/b4/DESIGN.md`, `docs/portal.md`, `docs/integrations.md`, `docs/security.md`.

## STAGE B5 - local production readiness

1) Built: local production Compose overlay with Caddy internal HTTPS on one origin, private service networking, non-root runtime containers, resource/log/health policies, external throwaway secret generation, Actuator/Prometheus metrics and an optional provisioned Grafana dashboard; tag-only CI builds all three images without pushing them.
2) Caddy routes frontend requests to the SPA and backend paths through one origin, including the public `/public/plans` catalog. Actuator remains unrouted. `scripts/Test-ProdStack.ps1` runs an isolated project and removes only its dedicated volumes; dev services are restored and healthy after smoke.
3) Tests: Docker `ProdConfigAndCsrfTest` 7/7 PASS; face-service 17/17 PASS; face-eval 24/24 PASS; Maven 100/100 PASS; `tests/api` 34/34 PASS; `tests/e2e` 15/15 PASS; frontend typecheck and production builds with demo enabled/disabled PASS. E2E passed after a dev backend restart cleared its in-memory rate-limit buckets.
4) Live checks: throwaway env generated outside the repo; production compose config PASS; Caddy HTTPS login with Secure auth cookies, synthetic capture/review/finalize and public plans routing PASS; Prometheus outbox metric and provisioned Grafana dashboard PASS; development stack restored. Disposable empty PostgreSQL applied all 33 migrations through V33.
5) Security: final Trivy source/dependency scan reports 0 unresolved CRITICAL/HIGH vulnerabilities at the configured policy; previously accepted advisories remain individually listed in `.trivyignore` and `docs/security.md`.
6) NOT VERIFIED / go-live blockers: public trusted TLS/domain, real SMTP delivery, public tunnel or hosted deployment, external encrypted backups/restore, legal review for real student/biometric use, and real student-face accuracy. The SMTP smoke host is deliberately non-deliverable; the production-like stack is laptop-only.
7) B5 fixes: ensured the production script handles Docker's native stderr while restoring dev; added the missing Caddy `/public/*` proxy route and regression assertion for `/public/plans`; pinned the provisioned Grafana datasource UID to the dashboard's expected value and verified it through Grafana's API; preserved the localhost API fallback for empty development env values without reintroducing localhost in production.
8) Commit/CI/tag: implementation commit `24d47b7` pushed to `main`; public CI run `48939713290` passed all five jobs; annotated tag `v0.5.0-beta.1` points to the same commit; tagged release workflow `48940134961` passed all five jobs (backend, face-service, frontend, dependency-scan, build-images).
9) Evidence: `.work/logs/b5/`, `.work/b5/DESIGN.md`, `docs/deployment.md`, and B5 updates in `docs/operations.md` and `docs/security.md`.

## STAGE B3 - privacy and security

1) Built: AES-256-GCM envelope encryption for legacy and multi-reference embeddings; consent lifecycle and withdrawal; tenant retention purge and reports; student export/delete rights; backup compose services; and the wired admin student privacy UI.
2) Migrations: V27 embedding ciphertext/nonce/key/sha256 columns; V28 consent fields and B3 auth-event types; V29 purge reports and tenant retention settings; V30 SHA-256 column width fix; dev DB PASS; empty DB PASS.
3) Endpoints/screens: consent withdraw, guardian-consent record, student export, student delete, retention dry-run/run; `/app/admin/students` with active/withdrawn status, withdraw, export, typed-delete, and guardian actions.
4) Tests before->after: face-service 17->17 PASS; face-eval 24->24 PASS; Maven 67->91 PASS; tests/api 26->32 PASS x2; tests/e2e 9->13 PASS x2; frontend typecheck+build PASS. Existing capture fixtures and encrypted gallery verification preserve recognition behavior.
5) Live checks: consent withdrawal purges embeddings/photos and writes audit event PASS; gallery excludes non-consented students PASS; export ZIP excludes biometric material PASS; delete and cross-tenant 404 PASS; retention dry-run/real run PASS; RTC cleanup PASS; backup restore proof PASS.
6) NOT VERIFIED: real-world biometric accuracy and external SMTP delivery (Mailpit remains the dev provider). NOT BUILT: MinIO server-side envelope encryption is outside application scope.
7) Rollback: dump pre-b3-20261211-1337.sql; git revert 07e323d and 5b0aeb0 in reverse; no force-push.
8) Commits: dc890af, ee8a2c4, 6434727, 4fa4614, f289d13, 07e323d, 5b0aeb0. Tag: before-b3, v0.5.0-alpha.5 (after CI gate).
9) Evidence: `.work/logs/b3/`, `.work/b3/DESIGN.md`, and `db-dumps/pre-b3-20261211-1337.sql`.

## STAGE B2 - plans, billing model, notifications, audit and TOTP

1) Built: canonical backend plan catalogue served by `/public/plans`; tenant plan/usage and server-side quotas/features; model-only subscription and owner plan changes; tenant-scoped notification preferences and scheduled email/stub generation; append-only audit log; encrypted TOTP enrollment, challenge, recovery codes, lockout and optional institution-admin enforcement; wired pricing, plan, audit, notifications and 2FA screens.
2) Migrations: V31 adds plan/subscription, notification, audit and TOTP schema plus student email; V32 aligns TOTP hash column types and safely handles the actor FK during tenant/user deletion. No prior migrations edited. Dev database migrated through V32.
3) Tests: Maven 96/96 PASS; `tests/api` 33/33 PASS twice; `tests/e2e` 14/14 PASS twice; B2 targeted API and browser tests pass after scoped Mailpit cleanup changes. Frontend typecheck, `test:plans`, `test:owner-config` and production build PASS.
4) Live checks: plan catalog/default Essential, owner upgrade and owner-only authorization, paymentTaken=false, tenant plan/usage, preferences and stub labels, tenant audit query, encrypted TOTP, required-admin policy, challenge replay rejection and recovery login. Cookie-based owner writes remain CSRF protected; explicit Bearer owner writes work. RTC test tenants, users, DB rows and only RTC-prefixed Mailpit messages are removed by cleanup.
5) Operational safety: plan-change tenant context remains bound through JPA commit; audit search uses typed criteria rather than nullable native binds; audit trigger remains append-only except nested actor-FK nulling and tenant cascade.
6) Not built/verified: no real payment gateway, card handling, SMS or WhatsApp delivery; no external SMTP provider test (Mailpit only). Prices remain null placeholders.
7) Rollback: dump `C:\Users\vishe\OneDrive\Desktop\Goal\db-dumps\pre-b2-20261211-1736.sql`; after commit use normal `git revert` (never edit V31/V32 or force-push shared history).
8) Commit/push/tag: implementation commit `fb6b4f3` pushed to `main`; CI run 48795384804 passed 5/5; annotated tag `v0.5.0-alpha.6` pushed to the same commit.
9) Evidence: `.work/logs/b2/` and `.work/b2/DESIGN.md`.

## STAGE B1c - institution signup, email verification, forgot/reset, invites, join requests

1) Built: Mailpit compose service (SMTP 1025 internal, UI :8025); spring-boot-starter-mail + transactional email_outbox (PENDING/SENT/FAILED, retry+backoff, scheduled sender, cleanup job, raw tokens only AES-256-GCM-encrypted in secret_ciphertext, never in payload/logs); signup/verify/resend/forgot/reset/accept-invite/invite-info/join-request public endpoints; admin invites CRUD+resend and join-request approve/reject; unverified login = generic 401; new auth_events types; rate limits per IP+email; ProdConfigValidator mail guards.
2) Migrations: V23 email_outbox+token tables+users.email_verified+auth_events types | V24 invites | V25 join_requests | V26 token_hash CHAR->VARCHAR fix | dev DB PASS | empty DB PASS (26/26).
3) Endpoints: POST /auth/signup, /auth/verify-email, /auth/resend-verification, /auth/forgot-password, /auth/reset-password, /auth/accept-invite, GET /auth/invite-info, GET /auth/institutions/lookup, POST /auth/join-request; admin: /admin/invites (POST/GET/DELETE/{id}/resend), /admin/join-requests (GET, /{id}/approve, /{id}/reject). No frontend changes (B1d).
4) Tests before->after: face-service 17->17, face-eval 24->24, Maven 52->67, tests/api 13->26 (x2 runs both PASS), tests/e2e 4->4, FE typecheck+build PASS (demo on/off, /admin+/owner 404 unset). CI run 48736304562 all 5 jobs success.
5) Live checks: signup->verify->login new tenant sees no Demo data PASS; unverified 401 identical PASS; duplicate indistinguishable PASS; forgot known/unknown identical PASS; reset revokes refresh+old pw fails PASS; token reuse/garbage/expired generic PASS; invite->accept->login PASS; HOD cannot invite admin PASS; foreign-tenant ids 404 PASS; join approve/reject PASS; 429+Retry-After PASS; SMTP-down signup 201 + outbox drains PASS.
6) NOT VERIFIED: real SMTP provider delivery (Mailpit only, by design). NOT BUILT: none.
7) Rollback: dump C:/Users/vishe/OneDrive/Desktop/Goal/db-dumps/pre-b1c-20261211-1205.sql; git revert d232949..6636b8a range; no force-push.
8) Commits: 6636b8a, aff850f, 2cdc36f, dcdcf0c, d232949. Tags: before-b1c (7b0f7c8), v0.5.0-alpha.3.
9) Evidence: .work/logs/b1c/ (00_recovery, flyway_empty_v26_*, flyway_migrate/info, 11_* regression logs), .work/b1c/DESIGN.md.

## STAGE B1d - wire the frontend auth pages

1) Built: all B1c auth flows wired in frontend-next (signup wizard->POST /auth/signup, verify-email ?token + resend, resend-verification page, forgot/reset ?token, accept-invite ?token with invite-info, join-institution lookup+request); MailpitHint dev-only; admin live screens /app/admin/{invites,join-requests,auth-events,users}; AppShell "Log out of all devices"; preview banners removed only on wired pages.
2) Migrations: none (frontend-only stage).
3) Screens/endpoints: api.ts +20 typed methods; new routes /resend-verification, /join-institution, /app/admin/*; i18n en+hi keys; NEXT_PUBLIC_DEV_HINTS env.
4) Tests before->after: face 17->17, face-eval 24->24, Maven 67->67, api 26 PASS, e2e 4->9 (new test_b1d_auth_wiring.py 5 tests), FE typecheck+build PASS. CI 48741265963 5/5.
5) Live checks: signup>Mailpit verify>login>/app admin PASS; UI invite->accept->login PASS; forgot>reset>old pw fails PASS; join request>approve>accept PASS; garbage token generic failure PASS.
6) NOT VERIFIED: none new. NOT BUILT: admin users list endpoint absent -> unlock-by-ID screen with honest notice; HOD role-limited invite UI mirrors backend 403s.
7) Rollback: git revert 9fa9507..bf309a8; no DB changes.
8) Commits: 9fa9507, 5c95e83, bf309a8. Tags: before-b1d (d232949), v0.5.0-alpha.4.
9) Evidence: .work/logs/b1d/ (12_fe_typecheck, 12_fe_build, 12_e2e, 13_api, 13_manual_flow), .work/b1d/DESIGN.md.

## DECISIONS MADE WITHOUT THE OWNER
- Safest defaults: least privilege, active tenant isolation, generic authentication responses, no mail failure propagation, and reversible data/backup operations.
- Null plan prices and the Noop/Sandbox billing providers remain intentional; no real payment or card data is supported.
- SMS and WhatsApp are stub notification channels only and never report successful delivery.
- Named ERP/LMS vendor connectors remain NOT BUILT; generic REST and CSV-compatible connector surfaces are not represented as vendor integrations.
- Public tunnels, cloud hosting, public domain/TLS, real SMTP, hosted backups and external key custody remain disabled.
- The private face-embedding keyring, consent, purge and retention code use conservative defaults; real legal wording requires independent review.

## CONFIGURATION KEYS AND DEFAULTS
- Secret keys: `POSTGRES_PASSWORD`, `JWT_SECRET`, `COOKIE_SECURE`, `CORS_ALLOWED_ORIGINS`, `ENCRYPTION_MASTER_KEYS`, `MAIL_TOKEN_ENCRYPTION_KEY`, `MINIO_SECRET_KEY`, `RABBITMQ_PASSWORD`, `GRAFANA_ADMIN_PASSWORD`.
- Production mail: `MAIL_HOST`, `MAIL_PORT`, `MAIL_FROM`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_ACTION_BASE_URL`.
- Privacy: per-tenant capture/photo retention defaults to 30 days; encryption master keys use explicit key IDs and never expose a dev fallback under `prod`.
- Plans: `essential` is the default for new tenants; Demo Institution uses `advanced`; plan limits and feature flags are backend-controlled.
- Capture and face recognition thresholds remain unchanged from the frozen pipeline: MTCNN, 128-d projection seed 42, thresholds and tiers are not modified.

## ACCEPTED RISKS
| CVE/advisory | Reason | Review date |
|---|---|---|
| CVE-2026-47884 / CVE-2026-47890 (`spring-webmvc 6.2.19`) | Spring Boot 4 / Spring Framework 7 major migration is required; tracked for the frozen pipeline/backend upgrade. | 2027-01-31 |
| CVE-2026-112393 (`Pillow 10.2.0`) | `facenet-pytorch 2.6.0` pins Pillow below 10.3; upgrading Pillow to 13 broke MTCNN decoding. | 2027-01-31 |

No other unresolved CRITICAL/HIGH advisories were reported by the final configured Trivy gate.

## KNOWN LIMITATIONS
- Public trusted TLS, public domain/DNS, hosted deployment and external ingress are NOT VERIFIED.
- Real SMTP delivery, SMS/WhatsApp providers and real payment gateways are NOT BUILT.
- Webhooks and external integrations have only local receiver/API-key verification; no external vendor destination was tested.
- Real-biometric accuracy, real-camera/RTSP validation and representative face-size matrices require authorized real-world testing.
- MinIO capture photos do not have application-level encryption; host/object-storage encryption remains unverified.
- Under-18 and guardian consent workflows need qualified legal review before real student data is used.
- Backups are local/laptop-oriented; encrypted off-host storage and a hosted restore drill remain NOT VERIFIED.
- Named ERP/LMS vendor integrations are NOT BUILT.

## OWNER MANUAL ACTIONS
- Choose production domain/TLS and public hosting, if any; no public tunnel or domain was created.
- Choose pricing and payment timing; the current plan catalog has null prices and no payment provider.
- Configure a real authenticated SMTP provider, verified sender and delivery monitoring.
- Provision production database, MinIO, RabbitMQ, JWT, mail, Grafana and encryption secrets in a managed secret store; never reuse generated local throwaway values.
- Complete encryption-key custody/rotation/recovery and hosted backup/restore exercises.
- Obtain qualified legal review for consent, guardian consent, retention and biometric processing notices.
- Create and test real approved faces/cameras before operational use; continue human review and do not use the demo accuracy as a production claim.
- Review and update accepted security advisories before the 2027-01-31 review date.

## RECOMMENDED NEXT STEPS
- Perform a Spring Boot 4 / Spring Framework 7 migration in a separate branch and rerun the complete pipeline/face accuracy suite.
- Migrate the recognition environment and Pillow combination in a controlled recalibration branch.
- Complete an authorized representative face/retina accuracy study and real webcam/RTSP field test.
- Add off-host encrypted backup automation and a recurring restore/drill test.
- Select a real SMTP provider and, only if explicitly funded and approved, implement a real payment provider sandbox/production integration.
