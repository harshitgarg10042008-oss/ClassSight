# ClassSight Frontend

> Updated: December 2026 — reflects v0.8.1-beta.1: Platform Owner Console & Security Settings, en/hi i18n gate, interactive pricing calculator & Try-it hero demo, 3D v2 non-overlapping backdrop, and charcoal/emerald WCAG contrast tokens.

## Quick start

```bash
cd frontend-next
npm install
npm run dev              # http://localhost:3000
npm run build            # production build (runs test:i18n parity gate + next build)
npm run typecheck        # TypeScript check only (npx tsc --noEmit)
npm run test:i18n        # Verify en/hi dictionary key parity
npm run test:plans       # Verify the canonical backend plans.yml + config/pricing.ts contract
npm run test:owner-config # Verify owner config sync
npm run test:contrast    # Verify light and dark theme WCAG contrast pairs
```

Toggle optional decorative 3D canvas via `NEXT_PUBLIC_ENABLE_3D` (lazy-loaded on `/`, `/login`, `/signup` only).

---

## Design tokens — how to change colours

Tokens live in **`frontend-next/styles/tokens.css`** (light mode under `:root`, dark mode under `:root.dark`).

| Variable | Light value | Dark value | Purpose |
|---|---|---|---|
| `--paper` | `#F5F7FA` | `#121417` | Page background |
| `--surface` | `#ffffff` | `#1C1F24` | Card surface |
| `--text` | `#171A1F` | `#F2F5F8` | Primary body text |
| `--link` | `#047857` | `#34D399` | Links and interactive emerald accent |
| `--lagoon-600` | `#047857` | `#047857` | Primary button background |
| `--coral-500` | `#d97706` | `#d97706` | Review/warning accent |
| `--tier-auto` | — | `#12b76a` | AUTO status fill |
| `--tier-review` | — | `#f5a524` | REVIEW status fill |
| `--tier-unknown` | — | `#8b93a7` | UNKNOWN status fill |
| `--tier-absent` | — | `#F87171` | ABSENT status fill |

**To change a colour:** edit the CSS variable under `:root` for light and `:root.dark` for dark, then run `npm run test:contrast`.
**Never** use coloured emojis in the UI or put low-contrast text on emerald backgrounds.

---

## Interior Shell Architecture (`AppShell`)

The entire interior application is wrapped in a single unified shell: **`components/shell/AppShell.tsx`**.

### 1. Grouped Navigation Sidebar
- **Workspace**: Dashboard (`/app`), Today (`/app/today`), Take Attendance (`/app?tab=capture`), Review Queue (`/app/review`), Sessions (`/app/sessions`).
- **Classes**: Classes (`/app/classes`), Enrollment (`/app/enrollment`), Students (`/app/students`), Timetable (`/app/timetable`), Cameras (`/app/cameras`).
- **Insights**: Analytics (`/app/analytics`), Reports (`/app/reports`), Risk Radar (`/app/risk`).
- **Requests**: Leave (`/app/leave`), Disputes (`/app/disputes`).
- **Administration** (only for `INSTITUTION_ADMIN` / `HOD`): Admin home (`/app/admin`), Invites (`/app/admin/invites`), Join requests (`/app/admin/join-requests`), Auth events (`/app/admin/auth-events`), Users (`/app/admin/users`). Institution admins also see Plan and usage (`/app/admin/plan`) and Audit log (`/app/admin/audit-log`).
- **Account**: Notifications (`/app/notifications`), Settings (`/app/settings`), Two-factor security (`/app/settings/two-factor`), Help (`/app/help`).
- Collapsible sidebar, active route detection, mobile drawer, and plan lock icons via `LockedFeature`.

### 2. Top Bar Utilities
- **Breadcrumbs**: Dynamic hierarchical path navigation (`AppBreadcrumbs`).
- **Global Search / Command Palette**: Press `Ctrl+K` or click search to open `CommandPalette` with instant route search and actions.
- **Theme Toggle**: Sun/moon button persists preference in `localStorage` under `classsight-theme` and updates `data-theme` attribute on `<html>`.
- **Language Switch**: English / Hindi toggle with partial translation indicators.
- **Notification Bell**: Unread count badge with dropdown preview and mark-as-read controls.
- **Quick Action**: "Take attendance" action button.
- **Profile Menu**: User avatar pill with role badge, dropdown menu (Profile, Settings, Appearance, Keyboard shortcuts, Help, "Log out of all devices" → `POST /auth/logout-all`, Sign out).
- **Developer Hint**: Live environment badge visible only when `NODE_ENV=development`.

### 3. SVG Icon System
All emoji icons and emoji empty states have been replaced with dedicated, scalable, theme-aware inline SVG icons in **`components/ui/Icons.tsx`**.

### 4. TabNav Accessibility & Overflow Fix
The tab navigation (`TabNav.tsx`) uses `role="tablist"`, `role="tab"`, `aria-selected`, and supports full keyboard arrow navigation (`ArrowRight`, `ArrowLeft`, `Home`, `End`). Horizontal scrollbar chrome is hidden and stray vertical scrollbars have been eliminated with `overflow-y: hidden; overflow-x: auto;`.

---

## Authentication flows (B1d — wired to the B1c backend)

All public auth pages call the real `/auth/**` endpoints through `lib/api.ts` (`ApiClient`). Success and failure wording stays generic on purpose — the backend is enumeration-safe and the UI must not leak whether an account exists.

| Page | Endpoint(s) | Notes |
|---|---|---|
| `/signup` | `POST /auth/signup` | Wizard visuals kept; only `institutionName`, `adminName`, `email`, `password` are sent. Generic "check your email" success. Tenant plan defaults to Essential; plan selection remains preview-only. |
| `/verify-email?token=` | `POST /auth/verify-email` | Token-link flow (no OTP). Invalid/expired/used tokens show one generic failure plus a resend form → `POST /auth/resend-verification`. |
| `/resend-verification` | `POST /auth/resend-verification` | Always-accepted generic 202 wording. |
| `/forgot-password` | `POST /auth/forgot-password` | Always-accepted generic 202 wording. |
| `/reset-password?token=` | `POST /auth/reset-password` | Generic invalid-token failure; single-use token. |
| `/accept-invite?token=` | `GET /auth/invite-info` then `POST /auth/accept-invite` | Shows tenant name, role and masked email before the name/username/password form. |
| `/join-institution` | `GET /auth/institutions/lookup?slug=` then `POST /auth/join-request` | Slug lookup shows the institution name; request is TEACHER or STUDENT only. Generic "request received". |
| `/two-factor` | `POST /auth/2fa/verify` | Completes the short-lived sign-in challenge using a TOTP or one-time recovery code. |

**Dev hint:** set `NEXT_PUBLIC_DEV_HINTS=true` (build arg in the frontend Dockerfile and `docker-compose.yml`, default `false`) to show "Dev mode: open Mailpit at http://localhost:8025" on every page that triggers outbound email (signup, verify-email, resend-verification, forgot-password, reset-password, accept-invite, join-institution).

**Honest notices:** the "UI Preview — backend not connected" banners were removed only from the wired pages above. Pages that are still previews keep their banners.

### Admin screens (`/app/admin/*`, roles `INSTITUTION_ADMIN` + `HOD`)

- `/app/admin/invites` — create invite (email + role; HOD sees only TEACHER/STUDENT, matching `InviteService`), list with status/expiry, resend and revoke pending invites.
- `/app/admin/join-requests` — list with status filter, approve (emails an invite) and reject with optional note.
- `/app/admin/auth-events` — `GET /admin/auth-events` (100 most recent tenant events).
- `/app/admin/users` — unlock-by-user-ID only; **there is no list-users endpoint yet**, so the page states that honestly instead of faking a directory.
- `/app/admin/students` — **wired to the real B3 endpoints** (`GET /admin/students` plus the data-rights actions): consent status per student (Active / Withdrawn / Not recorded), withdraw-consent with a confirm dialog, record-guardian-consent for under-18 students (DOB < 18, record-only), export ZIP download (`GET /admin/students/{id}/export` — profile + attendance + consent JSON, no biometric material), and permanent delete gated by typing the student's roll number. Errors surface the API's normalised message; cross-tenant IDs return 404.
- `/app/admin/plan` — live subscription status, included features, limits and tenant-filtered usage bars from `/admin/plan`; no payment is collected.
- `/app/admin/audit-log` — paginated, tenant-scoped API audit events with action, entity and date filters. The feature is unavailable when the tenant's plan excludes FT13.
- `/app/settings?tab=notifications` — saves threshold and channel preferences through the admin API. SMS/WhatsApp options are clearly identified as unsent stubs.
- `/app/settings/two-factor` — real authenticator setup, one-time recovery codes, disable flow, and institution-admin requirement control. A TOTP-enforced administrator cannot disable their own factor.
- 403/404 responses from the API surface through the normalised error text; cross-tenant IDs return 404 by design.

### Student privacy actions (B3)

`lib/api.ts` gained `adminListStudents`, `adminWithdrawStudentConsent`, `adminRecordGuardianConsent`, `adminExportStudent` (blob download via `rawFetch`) and `adminDeleteStudent`. `StudentResponse` now exposes the B3 consent lifecycle fields (`consentGivenAt`, `consentVersion`, `consentWithdrawnAt`, `guardianConsentRecorded(At)`, `hasActiveConsent`) so the UI never has to infer withdrawal state. The sample-data `/app/students/[id]` page is unchanged — it is a demo surface, not the admin data-rights surface.

### Plans, notifications and account security (B2)

The public pricing page and owner/workspace entitlement matrices load plan data from `GET /public/plans`. The plan source is `backend-spring/src/main/resources/plans.yml`; frontend plan/feature assignment copies have been removed. The current-tenant plan page consumes `/admin/plan`, and account settings use `/admin/notification-preferences` and `/auth/2fa/**`.

The two-step login route stores only the short-lived challenge in `sessionStorage` and removes it after successful verification. Recovery codes are shown once and are never written to browser storage. The plan/billing UI remains placeholder-only because prices are null and payment is not implemented.

### Student/parent portal and integrations (B4)

- `/portal` is now the authenticated portal surface. Student accounts can view their linked profile, attendance, summary, timetable, disputes and leaves; parents can view attendance summaries and low-attendance alerts only for linked children. An unlinked student account can submit a claim for institution-admin approval.
- `/app/admin/integrations` is the tenant admin console for claim review, guardian invites/links, outbound webhook endpoints and delivery logs, and external API key scopes/revocation. Webhook signing secrets and API keys are shown once only.
- API methods in `lib/api.ts` call `/portal/**`, `/admin/portal-claims`, `/admin/guardian-links`, `/admin/webhooks`, and `/admin/api-keys`; cross-tenant authorization remains a server-side responsibility.

---

## Routes and Verification

All routes are declared in **`frontend-next/config/routes.ts`**.  
The application manifest contains **140 routes** after B2 (including public showcase, marketing, legal, onboarding, auth, and the `/app/*`, `/admin/*`, `/owner/*`, `/portal/*` interior routes).

### Verification Summary (v0.4.0)
- **Manifest Sweep**: 137/137 routes swept (HTTP 200 OK, zero console errors, zero page runtime errors, exactly one `h1`, unique document titles, main landmark present, no horizontal overflow at 360px and 768px viewports). Evidence: `.work/logs/qa_results.json`.
- **Color Contrast**: 86/86 views checked in both light and dark themes (0 failures across all text nodes and buttons). Evidence: `.work/logs/qa_results.json`.
- **Keyboard Navigation**: Automated tests verified `Ctrl+K` palette trigger and `Escape` dismiss, theme toggle keypress, profile menu toggle, and tab arrow-key switching.
- **Test Suites**:
  - `face-service-fastapi` pytest: 17/17 PASS
  - `backend-spring` Maven test suite: 24/24 PASS
  - `tests/api` API smoke suite: 3/3 PASS
  - `tests/e2e` browser smoke: 1/1 PASS

---

## Honesty and Honesty Disclosures

The following verbatim phrases are enforced across all interior and public views:
1. **Face embeddings:** "Face embeddings are encrypted at rest (AES-256-GCM, key held outside the database). Captured photos are stored in object storage without application-level encryption."
2. **Auto-commit rule:** "Single-capture attendance cannot be committed without the faculty review call; multi-shot finalise can finalise a clean accumulator by explicit faculty action."
3. **Consent workflows:** "Designed to support consent workflows; legal text needs lawyer review."
4. **Accuracy figures:** "Simulated on LFW, NOT classroom accuracy."
5. **Minors:** "Guardian consent is required for minors."
6. **UI-PREVIEW forms:** Submit confirmation banner states: "Demo mode, nothing was sent."
