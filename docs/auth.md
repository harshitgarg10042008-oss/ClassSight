# ClassSight Authentication & Session Security (B1b)

## 1. Token Model & Cookie Flags

ClassSight uses short-lived JWT access tokens paired with opaque rotating refresh tokens stored in `HttpOnly` cookies (browser clients) or `Authorization: Bearer` headers (API clients/scripts). Legacy `jwt` cookies are no longer accepted.

| Artifact | Format & Claims | Storage | Cookie Name & Flags | Default TTL |
|---|---|---|---|---|
| Access Token | HS256 JWT (`sub`, `tenant_id` omitted for `PLATFORM_OWNER`, `role`, `jti` UUID, `iat`, `exp`) | Memory / Browser cookie | `cs_access`; `HttpOnly`, `Path=/`, `SameSite=Lax`, `Secure` when `prod` profile or `COOKIE_SECURE=true` | `15m` (`AUTH_ACCESS_TOKEN_TTL`) |
| Refresh Token | 256-bit `SecureRandom` Base64URL opaque token | PostgreSQL `refresh_tokens.token_hash` (SHA-256 hex only; raw token never stored) | `cs_refresh`; `HttpOnly`, `Path=/auth`, `SameSite=Strict`, `Secure` when `prod` profile or `COOKIE_SECURE=true` | `14d` (`AUTH_REFRESH_TOKEN_TTL`) |

## 2. Refresh Token Rotation & Reuse Detection

- `POST /auth/refresh` reads the `cs_refresh` cookie, hashes it with SHA-256, and looks up `refresh_tokens`.
- **Valid unused token**:
  - Re-checks that the user is enabled, not locked (`locked_until`), and (for non-`PLATFORM_OWNER` users) that the user's tenant is `ACTIVE` (`SUSPENDED` tenant returns `401`).
  - Atomically marks `used_at = now` (`UPDATE ... WHERE id = :id AND used_at IS NULL AND revoked_at IS NULL`).
  - Issues a new `refresh_tokens` row in the same `family_id` with `parent_id = old.id`, rotates `cs_access` + `cs_refresh`, and logs a `REFRESH` event in `auth_events`.
- **Reuse of an already-used token**:
  - **Concurrent-tab race window** (`< 10s`, configurable via `AUTH_REFRESH_RACE_WINDOW`): if a successor token (`parent_id = token.id`) was issued less than 10 seconds ago, `POST /auth/refresh` returns **`409 Conflict`** (`{"code": "REFRESH_RACE"}`) without revoking the family.
  - **Outside race window** (`>= 10s`): treated as token theft/replay. The entire `family_id` is revoked (`revoked_at = now`, `revoked_reason = 'REUSE_DETECTED'`), a `REFRESH_REUSE` event is recorded in `auth_events`, both auth cookies are cleared, and `401` is returned.
- **Expired, revoked, or unknown tokens**: clear auth cookies and return `401`.
- **Logout**:
  - `POST /auth/logout` (and `GET /auth/logout` for legacy Thymeleaf pages) revokes the current refresh token family (`LOGOUT`) and clears `cs_access`, `cs_refresh`, and any legacy `jwt` cookie.
  - `POST /auth/logout-all` (authenticated) revokes all active refresh token families for the current user (`LOGOUT_ALL`) and clears auth cookies.

## 3. Account Lockout, Passwords & Security Events

- **Lockout**: `users` tracks `failed_login_count`, `last_failed_login_at`, and `locked_until`. Reaching `5` failed login attempts within `15m` locks the account for `15m` (all configurable). Successful login resets the counters.
- **Enumeration resistance**: Unknown usernames, wrong passwords, disabled users, suspended tenants, and locked accounts all execute a BCrypt match (dummy hash when needed) and return the identical generic `401` message `"Invalid username or password"`.
- **Admin unlock**: `POST /admin/users/{id}/unlock` (`INSTITUTION_ADMIN` only) resets lockout counters for a user in the same tenant (`UNLOCKED` event recorded). Cross-tenant user IDs return `404` via `TenantGuard`.
- **Password hashing**: Verified via BCrypt (`cost >= 10`) / Argon2 / Spring delegating verification. On successful login, any hash that is not BCrypt (`cost >= 10`) or Argon2 is transparently rehashed to BCrypt (`cost >= 10`).
- **Audit ledger (`auth_events`)**: Records `LOGIN_OK`, `LOGIN_FAIL`, `LOCKED`, `UNLOCKED`, `REFRESH`, `REFRESH_REUSE`, `LOGOUT`, and `LOGOUT_ALL` with `tenant_id` (nullable), `user_id` (nullable), `username_attempted`, `ip`, `user_agent`, and `created_at`. Never stores raw passwords or tokens. `GET /admin/auth-events` (`INSTITUTION_ADMIN` only) enforces tenant-scoped reads (`TenantContext.requireTenantId()`).

## 4. Rate Limiting (Bucket4j In-Memory)

- `/auth/login`: bounded per client IP (`60 / 1m`) and per normalized username (`10 / 1m`).
- `/auth/refresh`: bounded per client IP (`60 / 1m`).
- Exceeding any bucket returns `429 Too Many Requests` with a `Retry-After` header (seconds).
- **Client IP resolution**: defaults to `request.getRemoteAddr()`. `X-Forwarded-For` is trusted **only** when `TRUSTED_PROXIES` is configured and `remoteAddr` matches an entry/CIDR.

## 5. CSRF Posture

Because `cs_access` (`SameSite=Lax`, `Path=/`) and `cs_refresh` (`SameSite=Strict`, `Path=/auth`) are cookies, `CsrfPostureFilter` blocks cross-site "simple" requests (`application/x-www-form-urlencoded`, `multipart/form-data`, `text/plain`, or missing `Content-Type`) on all state-changing methods (`POST`, `PUT`, `PATCH`, `DELETE`) with `403 CSRF_REJECTED` unless the caller supplies at least one of:
1. `Authorization: Bearer <token>` header (immune to browser auto-send),
2. `Content-Type: application/json` (forces CORS preflight; HTML forms cannot send JSON),
3. Custom `X-Requested-With` header (forces CORS preflight; sent by `frontend-next` and legacy Thymeleaf fetch calls), or
4. Double-submit `X-XSRF-TOKEN` header matching the `XSRF-TOKEN` cookie.

## 6. Frontend Silent Refresh

- `frontend-next` (`lib/api.ts`) sends `credentials: 'include'` and `X-Requested-With: XMLHttpRequest` without storing JWTs in `localStorage`.
- On any `401` response, concurrent callers await one module-level single-flight `POST /auth/refresh` promise.
- On `409 REFRESH_RACE`, the client waits `150ms` and retries `POST /auth/refresh` (up to 2 retries).
- After a successful refresh, the original request is retried once. On refresh failure, auth metadata is cleared and the browser redirects to `/login?next=<path>`.
- Legacy Thymeleaf pages redirect to `/login` on `401` or expired cookie access.

## 7. Environment Variables

| Env Var | Property | Default (dev/docker) | Prod Requirement |
|---|---|---|---|
| `JWT_SECRET` | `jwt.secret` | `your_jwt_secret_here_change_in_production` | Non-default, >= 32 bytes |
| `AUTH_ACCESS_TOKEN_TTL` | `auth.access-token-ttl` | `15m` | Duration |
| `AUTH_REFRESH_TOKEN_TTL` | `auth.refresh-token-ttl` | `14d` | Duration |
| `AUTH_REFRESH_RACE_WINDOW` | `auth.refresh-race-window` | `10s` | Duration |
| `COOKIE_SECURE` | `auth.cookie.secure` | `false` | `true` (validator enforces) |
| `AUTH_LOCKOUT_MAX_ATTEMPTS` | `auth.lockout.max-attempts` | `5` | Positive int |
| `AUTH_LOCKOUT_WINDOW` | `auth.lockout.window` | `15m` | Duration |
| `AUTH_LOCKOUT_DURATION` | `auth.lockout.duration` | `15m` | Duration |
| `AUTH_RATE_LIMIT_LOGIN_IP_CAPACITY` | `auth.rate-limit.login-ip-capacity` | `60` | Positive long |
| `AUTH_RATE_LIMIT_LOGIN_IP_WINDOW` | `auth.rate-limit.login-ip-window` | `1m` | Duration |
| `AUTH_RATE_LIMIT_LOGIN_USER_CAPACITY` | `auth.rate-limit.login-user-capacity` | `10` | Positive long |
| `AUTH_RATE_LIMIT_LOGIN_USER_WINDOW` | `auth.rate-limit.login-user-window` | `1m` | Duration |
| `AUTH_RATE_LIMIT_REFRESH_IP_CAPACITY` | `auth.rate-limit.refresh-ip-capacity` | `60` | Positive long |
| `AUTH_RATE_LIMIT_REFRESH_IP_WINDOW` | `auth.rate-limit.refresh-ip-window` | `1m` | Duration |
| `TRUSTED_PROXIES` | `auth.trusted-proxies` | `""` | Comma-separated IPs/CIDRs |
| `AUTH_PASSWORD_BCRYPT_COST` | `auth.password.bcrypt-cost` | `10` | `>= 10` |
| `CORS_ALLOWED_ORIGINS` | `app.cors.allowed-origins` | `http://localhost:*,http://127.0.0.1:*` | Non-empty, no `*` |

## 8. Threat Notes

- **Refresh token theft**: mitigated by `HttpOnly` + `SameSite=Strict` + `Path=/auth`, SHA-256 hashing at rest, and family-wide revocation on reuse outside the 10s race window.
- **Account brute-force & enumeration**: mitigated by per-IP and per-username Bucket4j rate limits, 5-attempt lockout, and constant-time dummy BCrypt matching with identical `401` responses.
- **Misconfigured production deployment**: mitigated by `ProdConfigValidator`, which refuses to boot under `--spring.profiles.active=prod` if default secrets/passwords, `COOKIE_SECURE=false`, or wildcard CORS (`*`) are present, and `@Profile("!prod")` on `DataSeeder`.

---

# B2 — TOTP Two-Factor Authentication

## Login flow

When a user has enabled TOTP, `POST /auth/login` still verifies the password and email/tenant state but returns `{ "status": "2FA_REQUIRED", "challengeToken": "..." }` instead of access/refresh tokens. The challenge token is random, stored only as a SHA-256 hash, expires after five minutes, permits at most five failed codes and is consumed on success. It is not a bearer access token. `POST /auth/2fa/verify {challengeToken, code}` accepts a six-digit TOTP or one unused recovery code and then sets the normal `cs_access` and `cs_refresh` cookies.

The login page stores a challenge only in session-scoped browser storage and redirects to `/two-factor`; the challenge is removed after success. No access token or challenge is written to persistent local storage.

## Enrollment and account management

| Endpoint | Behavior |
|---|---|
| `GET /auth/2fa/status` | Authenticated account status and whether tenant policy requires 2FA for this institution admin. |
| `POST /auth/2fa/enroll` | Creates a pending 160-bit secret and returns Base32 secret + `otpauth://` URI once. |
| `POST /auth/2fa/confirm {code}` | Verifies enrollment, enables TOTP and returns ten one-time recovery codes. |
| `POST /auth/2fa/disable {password, code}` | Requires current password and fresh TOTP or an unused recovery code. A tenant-policy-required admin cannot disable 2FA. |
| `GET/PUT /admin/security/2fa-requirement` | Institution admin policy; enabling is rejected until all current institution admins have enrolled. |

TOTP uses RFC 6238, HMAC-SHA1, six digits, a 30-second step and a ±1-step clock window. A verified time-step cannot be replayed. Secrets use the existing B3 `EnvelopeCipher` keyring; only ciphertext, nonce and key ID are persisted. Recovery codes are SHA-256 hashed, single-use, and displayed only at confirmation. Challenges are single-use hashes with a five-minute TTL.

The TOTP rate limiter allows five attempts per IP/challenge in ten minutes (configurable with `auth.rate-limit.totp-capacity` and `auth.rate-limit.totp-window`). The encrypted TOTP record also locks after five failed codes for 15 minutes. Challenges that expire cannot be used even if their hash remains in the table.

The frontend includes an authenticator setup screen, one-time recovery-code display, recovery-code login, and the two-step login route. Browser e2e verifies setup, login challenge, recovery codes and workspace access.

---

# B1c — Signup, Email Verification, Password Reset, Invites, Join Requests

## Self-Service Flows (all public, permitAll, rate-limited, enumeration-safe)

| Endpoint | Behavior | TTL / Limits |
|---|---|---|
| `POST /auth/signup` | Creates ACTIVE tenant (slug = slugified name + random suffix, retried on unique violation) + first `INSTITUTION_ADMIN` (`email_verified=false`). **Always `201 {"status":"accepted"}`** for success and duplicates; duplicate email/username queues an `account-exists` email to the *existing* address and creates nothing. Password policy violations return `400`. | Signup tokens: verification 24h. Rate limit: 5/h per IP + 3/h per email. |
| `POST /auth/verify-email` | Single-use token; sets `email_verified=true`; `EMAIL_VERIFIED` event. Invalid/expired/used → same `400 {"code":"INVALID_TOKEN"}`. | Token 24h. |
| `POST /auth/resend-verification` | Always `202`; sends only if user exists and is unverified; invalidates older tokens; `VERIFICATION_RESENT` event. | 10/h IP + 3/h email. |
| `POST /auth/forgot-password` | Always identical `202`; if user exists: 60-min reset token + email + `PASSWORD_RESET_REQUESTED`. | 5/h IP + 3/h email. |
| `POST /auth/reset-password` | Policy check → new BCrypt (`PasswordUpgradeService.encodeStrong`), token consumed, **all refresh families revoked**, lockout cleared, `PASSWORD_RESET_DONE` + password-changed email. | Token 60min, single-use. |
| `POST /auth/accept-invite` | Creates user in invite's tenant with invited role, `email_verified=true`; invite → `ACCEPTED`; `INVITE_ACCEPTED` + welcome email. `400 INVALID_TOKEN` generic. | Invite token 7 days, single-use. |
| `GET /auth/invite-info?token=` | Returns `{tenantName, role, emailMasked}` or generic `400`. | — |
| `GET /auth/institutions/lookup?slug=` | `{name, slug}` for ACTIVE tenant else `404`. | — |
| `POST /auth/join-request` | PENDING row (TEACHER/STUDENT only); duplicate PENDING same tenant+email collapses silently (still `202`); emails tenant `INSTITUTION_ADMIN`/`HOD` users; `JOIN_REQUESTED` event. | 10/h IP + 5/h email. |

Unverified users get the **same generic 401** as wrong passwords at login (real BCrypt match runs first, so timing parity holds); a `LOGIN_FAIL` event is recorded.

## Admin Endpoints

- `POST/GET /admin/invites`, `DELETE /admin/invites/{id}` (→ `REVOKED` + `INVITE_REVOKED`), `POST /admin/invites/{id}/resend` (rotates token, extends expiry to now+7d, re-PENDINGs `EXPIRED`). `INSTITUTION_ADMIN` may invite any of `INSTITUTION_ADMIN/HOD/TEACHER/STUDENT`; `HOD` only `TEACHER/STUDENT` (403 otherwise). `PLATFORM_OWNER` can never be invited.
- `GET /admin/join-requests?status=`, `POST /admin/join-requests/{id}/approve` (creates + emails invite via `join-approved` template, `JOIN_REQUEST_APPROVED`), `POST /admin/join-requests/{id}/reject {note?}` (`JOIN_REQUEST_REJECTED` + rejection email).
- Cross-tenant IDs return **404** (TenantAware repository + TenantGuard).

## Token & Password Rules

- All tokens: 256-bit `SecureRandom` → Base64URL; only **SHA-256 hex** stored (`token_hash`/`CHAR(64) UNIQUE`); constant-time compare (`MessageDigest.isEqual`); one active token per user+purpose (reissue invalidates older ones); atomic `markUsedIfUnused` claim prevents replay races.
- Password policy: ≥10 chars, small common-password denylist, never equal to email/local-part/username (case-insensitive, NFKC-normalized).

## Email Outbox & Mailpit

- All mail flows through `email_outbox` (PENDING/SENT/FAILED, attempts, `next_attempt_at` exponential backoff, batch sender every `MAIL_SENDER_INTERVAL_MS`). SMTP failure never fails the request; rows mark `FAILED` after `MAIL_MAX_ATTEMPTS` (default 5).
- `payload` JSONB holds **no secrets**; the raw token is stored AES-256-GCM-encrypted in `secret_ciphertext` (key `MAIL_TOKEN_ENCRYPTION_KEY`, dev default refused under `prod`) and decrypted only in memory at send time. Bodies/tokens are never logged.
- Dev mail lands in **Mailpit** (`docker compose up -d mailpit`, UI `http://localhost:8025`, SMTP `mailpit:1025` internal). Live tests read `http://localhost:8025/api/v1/messages`.

## New `auth.rate-limit.*` Keys

`signup-ip/email`, `reset-ip/email` (forgot-password), `resend-ip/email`, `join-ip/email` — each `*-capacity`/`*-window` pair; defaults: signup 5/h IP + 3/h email, reset 5/h IP + 3/h email, resend 10/h IP + 3/h email, join 10/h IP + 5/h email (windows `1h`).

## New `auth_events` Types

`SIGNUP`, `EMAIL_VERIFIED`, `VERIFICATION_RESENT`, `PASSWORD_RESET_REQUESTED`, `PASSWORD_RESET_DONE`, `INVITE_CREATED`, `INVITE_REVOKED`, `INVITE_ACCEPTED`, `JOIN_REQUESTED`, `JOIN_REQUEST_APPROVED`, `JOIN_REQUEST_REJECTED` (V23 extends the CHECK constraint; the original 8 remain).
