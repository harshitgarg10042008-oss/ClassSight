# Threat Model — ClassSight v0.7.0-beta.1

Scope: Spring Boot API, Next.js frontend, FastAPI face service, PostgreSQL,
MinIO, RabbitMQ, Razorpay checkout, Docker Compose deployment.

## Assets

- Student PII (names, roll numbers, consent records)
- Face embeddings (encrypted AES-256-GCM at rest) and capture photos
  (object storage — NOT yet encrypted, known limitation)
- Attendance records and audit trail
- Credentials: passwords (BCrypt), TOTP secrets (encrypted), JWT/refresh
  tokens, Razorpay keys, DB/MinIO/RabbitMQ secrets, encryption master keys
- Billing data: plan subscriptions, payment records, invoices

## Trust boundaries

1. Internet → Next.js frontend (untrusted input, XSS surface)
2. Browser → Spring API (CSRF, authN/Z, injection)
3. Spring API → FastAPI face service (shared-secret header; prod: not
   host-published)
4. Spring API → PostgreSQL / MinIO / RabbitMQ (private compose network)
5. Razorpay → `/api/billing/webhook` (HMAC signature, no session)
6. Tenant A → Tenant B data (row-level tenant filter, 404-not-403)

## Top threats & mitigations

| Threat | Mitigation | Status |
|---|---|---|
| Credential stuffing / brute force | Bucket4j rate limits, account lockout, BCrypt, common-password denylist (`PasswordPolicy`) | Implemented |
| Session theft / fixation | Short-lived JWT in HttpOnly cookie, rotating refresh tokens with reuse detection, logout-all, session list + per-device revoke (`/auth/sessions`) | Implemented |
| Admin/owner account takeover | Mandatory TOTP for PLATFORM_OWNER and INSTITUTION_ADMIN; forced enrollment challenge at login; password+code required to disable | Implemented (this release) |
| CSRF on cookie-auth writes | `CsrfPostureFilter`: JSON content-type / X-Requested-With / double-submit XSRF required | Implemented |
| XSS | React escaping, CSP on frontend (`next.config.js`) and API (`ApiSecurityHeadersFilter`) | Implemented; CSP allows 'unsafe-inline' scripts (Next.js requirement) — noted |
| SQL injection | JPA parameterised queries throughout; no string-built SQL found | Verified by review |
| IDOR / cross-tenant access | `tenantFilter` on all tenant entities, 404 semantics, owner endpoints role-gated | Implemented |
| SSRF | Camera URLs restricted to rtsp:// with private/loopback/metadata IP rejection | Implemented |
| Path traversal | Upload filenames sanitised; storage keys server-generated (`captures/session-<id>-<uuid>.jpg`) | Implemented |
| CSV injection | Exports prefix-check formulas? — verify in `docs/security.md`; flagged for review | PARTIAL |
| Unsafe uploads | Multipart size caps (15MB/20MB), content-type validation, image decode via pipeline | Implemented |
| Face-service abuse | `X-Face-Service-Key` shared secret; prod compose does not publish port 8000 | Implemented (this release) |
| Payment tampering | Server-side amount, signature verification on checkout + webhook, idempotent activation | Implemented |
| Secret leakage | `.env` gitignored; NOTE: `.env` is still in git HISTORY (pre-existing) — rotate all values before public release | OPEN |
| Missing security headers | CSP/frame/nosniff/HSTS/Referrer-Policy/Permissions-Policy on API + frontend | Implemented (this release) |
| Container escape | Non-root users, read-only rootfs, cap_drop, no-new-privileges in prod compose | Implemented (prod) |
| Dependency vulns | Trivy image scans, `.trivyignore` accepted-risk table with review dates, Dependabot enabled | Implemented |

## Findings fixed in this release

1. Face service port 8000 was unauthenticated → added shared-secret auth.
2. No CSP/HSTS/X-Frame-Options on API or frontend → added filters/headers.
3. No session list / per-device logout → added `/auth/sessions`.
4. Admin 2FA was tenant-opt-in → made compulsory for INSTITUTION_ADMIN.
5. No Dependabot config → added.

## Accepted risks (see docs/security.md table)

- Pillow 10.2.0 CVEs — pinned by facenet-pytorch; pipeline frozen.
- Spring Framework 6.2 CVEs — require Boot 4 major upgrade.
- Next.js 14 CVEs — require Next 15/16 major upgrade.
- Captured photos unencrypted in MinIO (embeddings ARE encrypted).
- `.env` present in git history — rotation required before public launch.

## Face model licence (commercial use)

- FaceNet encoder: `facenet-pytorch InceptionResnetV1(pretrained="vggface2")`.
  The **VGGFace2 training dataset is licensed for non-commercial research
  only** (Oxford). Using these weights in a commercial product is a legal
  risk — owner must either licence/retrain on permitted data or replace the
  encoder. facenet-pytorch code itself is MIT.
- YuNet detector (`face_detection_yunet_2023mar.onnx`): OpenCV Zoo, Apache-2.0 — OK.
- MTCNN via facenet-pytorch: code MIT; inherits the same weights caveat.
