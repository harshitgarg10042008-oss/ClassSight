# PROGRESS_MASTER

| stage | status | current phase | HEAD | tag | evidence |
|---|---|---|---|---|---|
| B1c | DONE | - | d232949 | v0.5.0-alpha.3 pushed, CI 48736304562 5/5 | .work/logs/b1c/ |
| B1d | DONE | - | bf309a8 | v0.5.0-alpha.4 pushed, CI 48741265963 5/5 | .work/logs/b1d/ |
| B3 | DONE | 5b0aeb0 | v0.5.0-alpha.5 pushed, CI 48778604677 5/5 | .work/logs/b3/ |
| B2 | DONE | - | fb6b4f3 | v0.5.0-alpha.6 pushed, CI 48795384804 5/5 | .work/logs/b2/ |
| B4 | DONE | - | a2a0acb | v0.5.0-alpha.7 pushed; CI 48810626045 5/5 | `.work/b4/DESIGN.md`; docs/portal.md; docs/integrations.md |
| B5 | DONE | - | 24d47b7 | v0.5.0-beta.1 pushed; main CI 48939713290 5/5; release CI 48940134961 5/5 | `.work/logs/b5/`; `.work/b5/DESIGN.md` |

- before-b1c tag pushed at 7b0f7c8; dump pre-b1c-20261211-1205.sql; DESIGN at .work/b1c/DESIGN.md
- B1c commits: 6636b8a mail+V23, aff850f auth flows V24-V25, 2cdc36f tests+docs, dcdcf0c V26 varchar fix, d232949 api tests
- B1c status: Maven 67 PASS, flyway dev V1-V26 clean, flyway empty V1-V26 clean, tests/api run1 26/26 PASS, run2 in progress
- B1c DONE: all suites pass x2, CI green, tagged v0.5.0-alpha.3, FINAL_MASTER updated
- DECISION: email_outbox.raw tokens stored AES-256-GCM encrypted in secret_ciphertext column (payload JSON stays secret-free); key app.mail.token-encryption-key (dev default, prod refused)
- DECISION: password-policy violations -> 400 (reveals nothing about account existence); approve sends join-approved email carrying invite token; resend-verification limits IP10/h+email3/h, join-request IP10/h+email5/h
- NOTE: live api suites need backend restart between runs to reset in-memory Bucket4j rate-limit buckets
- B1d commits: 9fa9507 auth pages, 5c95e83 admin screens, bf309a8 e2e; typecheck+build PASS, e2e 9/9 PASS
- B1d DONE: api 26 PASS, manual flow PASS, CI green, tagged v0.5.0-alpha.4, FINAL_MASTER updated
- B3 design at .work/b3/DESIGN.md; DECISION: null plaintext via verified backfill, DROP deferred
- B3 commits: dc890af enc core V27, ee8a2c4 consent/retention/rights/backups V28-V30, 4fa4614+6434727 @Autowired fixes, f289d13 honesty-string swap
- B3 status: backend UP, V27-V30 applied, backfill done, privacy UI/e2e, live RTC tests x2, face 17, Maven 91, API 32x2, e2e 13x2, frontend typecheck/build PASS
- B3 FIX: cleanup tests repaired and commit 5b0aeb0
- dump: db-dumps/pre-b3-20261211-1337.sql; backup restore proven (.work/logs/b3/backup_restore_proof.txt)
- B2 design: `.work/b2/DESIGN.md`; pre-stage dump: `C:\Users\vishe\OneDrive\Desktop\Goal\db-dumps\pre-b2-20261211-1736.sql`; V31/V32 added only (V32 corrects TOTP hash column types and append-only actor-FK handling).
- B2 local gates: Maven 96 PASS; `tests/api` 33 PASS x2; `tests/e2e` 14 PASS x2; frontend typecheck, plans contract, owner config, production build PASS; live DB at V32 and backend/frontend healthy.
- B2 gate fixes: owner Bearer CSRF exemption remains conditional (cookie writes retain CSRF); owner plan context spans transaction commit; audit filters use Criteria to avoid nullable PostgreSQL bind ambiguity; RTC mail cleanup removes selected RTC messages only.
- B2 DONE: `fb6b4f3` pushed to `main`; public CI run 48795384804 passed 5/5 (frontend, dependency-scan, face-service, backend, containers); annotated tag `v0.5.0-alpha.6` pushed to `fb6b4f3`.
- B4 DONE: `a2a0acb` pushed to `main`; V33 applied over V32; backend Maven 99 PASS; `tests/api` 34 PASS; `tests/e2e` 15 PASS (includes portal/admin UI); dedicated B4 live portal/integrations API test passed twice; frontend typecheck/build, plan contract, and owner-config checks PASS. CI run 48810626045 passed 5/5 (frontend, dependency-scan, face-service, backend, containers); annotated tag `v0.5.0-alpha.7` pushed to `a2a0acb`.
- B5 DONE: local gates PASS (Docker ProdConfigAndCsrfTest 7/7; isolated Caddy stack smoke and dev restoration; face 17, face-eval 24, Maven 100, API 34, E2E 15; frontend typecheck/build demo on and off; empty PostgreSQL Flyway 33/33; Trivy 0 unresolved CRITICAL/HIGH). E2E was rerun after restarting the dev backend to clear in-memory rate-limit buckets. Commit `24d47b7` pushed to `main`; public CI run `48939713290` passed 5/5; annotated tag `v0.5.0-beta.1` points to that commit; tagged release workflow `48940134961` passed 5/5.

## DECISIONS
- Safest defaults: least privilege, active tenant isolation, generic auth responses, no mail failure propagation.
