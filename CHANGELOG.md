# Changelog

All notable changes to the ClassSight project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [v0.10.0-beta.1] - 2026-12-17

### Added
- **UI polish pass**: shared metadata helper with page-specific title, description, Open Graph and Twitter tags plus 1200x630 preview image on public pages; cool charcoal/emerald token cleanup; slashed zeros in code/IDs; eased gradients; tinted layered shadows; svh full-screen shells; text highlights with bleed; hanging quote marks; visible keyboard focus; no sideways scroll; minimum label/body text sizes; single-line buttons; coloured emoji removed from UI.
- **Motion components** (`MotionPrimitives.tsx`): toggle squash, hold-to-confirm delete/purge (re-auth and typed name preserved), magnetic primary CTA on desktop, tap pile glide for multi-shot captures, skeleton handoff, real/indeterminate button progress, origin-aware menus, search expand, liquid tilt on the one public hero card, dark-mode wipe, number odometer, text decode on the public heading, drag lift on owner KPI cards, toast stack, mobile swipe actions with visible buttons retained, checkmark draw, and delete collapse after server confirmation. Reduced motion respected; velocity tilt, avatar fan-out and carousel depth not built (no suitable existing place).

### Security
- **Removed `.env` from the git index** (history unchanged by policy) and rotated local `JWT_SECRET` and `FACE_SERVICE_API_KEY`; added regression tests against tracked secret files/patterns.
- **Role hardening**: `/api/billing/**` restricted to institution admin/HOD; `/api/students/import/**`, `/api/rooms`, `/api/cameras`, `/api/class-sections`, `/api/capture-warnings/**`, `/api/institution/**`, `/api/classes/**`, `/api/on-duty/**`, `/api/attendance-records/**` restricted to admin/HOD/teacher.
- **Upload hardening**: bulk photo ZIP extraction bounded by entry count, per-file and total expanded size with image decode validation; student import restricted to CSV/XLSX within 15 MB; generic error message on bulk import failure.
- **Backups**: `scripts/backup-db.sh` and the `backup-postgres` compose profile now fail closed without `BACKUP_PASSPHRASE` and write AES-256-CBC (`-pbkdf2 -iter 200000`) encrypted dumps. Dev compose publishes all host ports on `127.0.0.1` only (Postgres on loopback `5433` to avoid a host service conflict).
- **Performance**: decorative 3D scene uses cheaper material, lower software-renderer resolution and a ~30 fps render cap so measured frame rate stays >= 24 fps.

## [v0.9.0-beta.1] - 2026-12-15

### Added
- **Owner Delete Powers & 7-Day Trash (`/owner/trash`, `/owner/users`, `/api/owner/trash/**`)**: Platform owner can soft-delete institutions, users, students (photos, embeddings, consent records), institution attendance sessions/records, pending pilots, and test-mode Razorpay payments. Every delete enforces password/TOTP re-authentication, exact row-count preview, exact typed confirmation (or `DELETE N ITEMS` for bulk select on Institutions and Users), 7-day soft-delete lock with Undo and scheduled/manual hard purge (`OwnerTrashPurgeJob`), institution roster+attendance ZIP export prior to purge, MinIO photo object cleanup, rate limiting, and non-PII audit entries. `PLATFORM_OWNER` accounts are protected and cannot be deleted.
- **Editable Costs & Profit (`/owner/profit`, `/api/owner/profit/**`)**: Replaced the hard-coded ₹15,000/month assumption with an audited `owner_costs` ledger supporting Monthly, Yearly (`÷ 12`), and One-time (configurable spread months, default 12) expenses, start/end dates, notes, empty state (`"Add your costs. Nothing is assumed."`), optional `"Example, edit me"` seed action, editable Razorpay fee and GST assumptions (`2%` and `18%`), real active student cost-per-student, cheapest & most-used band break-even student counts, date-range filters, SVG trend chart, and CSV export.
- **Log Management & Clear Logs (`/owner/audit`, `/api/owner/logs/**`)**: Unified log tabs (`AUDIT_LOG`, `LOGIN_HISTORY`, `USAGE_ERRORS`, `EMAIL_OUTBOX`, `WEBHOOK_LOGS`) with date, actor, action, and institution filters, CSV export, safeguarded Clear Logs modal (`30d` / `90d` / `180d` / custom / `all` + `CLEAR ALL`, preview row count, pre-purge CSV download, password/TOTP re-auth), permanent `OWNER_LOGS_PURGED` audit rows protected by database trigger, optional per-type retention policy (default Keep forever) with `OwnerLogRetentionJob`, and Docker log rotation guidance in `docs/server.md`.
- **More Interactivity**: Hero Try-it demo gained `Scan` sweep (`S`), `Undo` (`Z`), `Reset`, `ProgressRing`, guided 3-step tour, and keyboard hint bar; auth context panel gained live P/A/L totals, staggered benefits, and focus-reactive 3D glow; owner console gained KPI count-up, drag & keyboard card reorder, auto-refresh toggle, column chooser & saved filter views on Institutions, and expanded `Ctrl+K` actions (`Add cost`, `Clear logs`), all respecting `prefers-reduced-motion: reduce`.

### Changed
- **Swapped Auth Split Layout (`AuthShell.tsx`)**: Context panel moved to the left (`inline-start`) and form to the right (`inline-end`) on desktop (`>= 1024px`) across `/login`, `/signup`, `/forgot-password`, `/reset-password`, using logical CSS properties and full-width form on mobile/tablet (`< 1024px`).

## [v0.8.1-beta.1] - 2026-12-15

### Added
- **Owner Settings & Security (`/owner/settings`, `/api/owner/settings/**`)**: Six-section owner account console (Profile with masked/non-raw `Platform owner` role, Password change with strength meter + revoking other sessions, Two-factor authenticator status / re-enrollment / recovery-code regeneration requiring password + TOTP re-auth, Active sessions list & revocation, Login history with masked IPs and failed attempt count, Preferences for language & theme). Added bottom-left owner chip account menu, rate limiting, and nullable-tenant audit logging (`V42__owner_security_and_audit.sql`).
- **Owner empty states & pilot docs**: Added `OwnerEmptyState` across Overview, Institutions, Pilots, and Faculty & Students when no real institutions exist, with copyable sign-up link and `/docs/pilot` guide.
- **Test leak isolation**: Added `tests/rtc_cleanup.py` (`RTC_` prefix teardown cleanup) and permanent `tests/e2e/test_no_leak.py` regression suite.
- **Pricing & interactivity**: Added central `frontend-next/config/pricing.ts` paired with `/pricing` interactive student-count slider + plan/duration selector verified against `plans.yml`; Try-it interactive hero demo (`A`/`X`/`Enter`/click); clickable P/A/L sample sheet on `/login` & `/signup`; card hover tilt/glare, spotlight, magnetic CTA hover, scroll-reveal/progress, keyboard `Tabs`, animated nav underline, sortable/sticky owner tables, clickable KPI cards, `?` shortcuts dialog, `Ctrl+K` palette links, and toast notifications.

### Fixed
- **Release tag CI workflow**: Updated `.github/workflows/release.yml` Node.js version from `20` to `22` so `npm run test:i18n` (`--experimental-strip-types`) and `build-images` succeed on version tag pushes.
- **Owner console icons & chrome**: Replaced coloured sidebar/page emoji in `/owner` with monochrome SVG icons from `Icons.tsx` and removed the duplicate `Platform Console` eyebrow label.
- **Required field `*` alignment & auth layout**: Extracted shared `FieldLabel` component so `*` sits inline immediately after label text across all forms (`/login`, `/signup`, `/forgot-password`, `/owner/settings`, `/app/settings`) across viewports, themes, and languages; improved footer/auth link contrast (>= 4.5:1); removed residual demo credential hints; fitted `/login` to desktop viewports without vertical scroll and made `/signup` right context panel sticky (`100dvh`).
- **3D v2 non-overlapping background stage**: Updated `AttendanceScene.tsx` palette to charcoal/white/emerald, layered `.cs-hero-scene3d` and `.cs-auth-scene3d` behind readable UI with `pointer-events: none` (verified via `document.elementFromPoint` and budget checks `< 250 KB` gzip / `< 300 ms` 4x CPU delta).

### Data Cleanup
- Backed up live Postgres DB outside the repository and purged leaked test institutions and dependent rows while preserving real institution and owner records.

## [v0.8.0-beta.1] - 2026-12-15

### Added
- **Platform Owner Console** (`/owner`): separate console with its own layout, sidebar and pages — Overview, Institutions (filters + detail), Plans & payments, Faculty & students counts, Pilots, Profit, Usage & health, Audit log, Support. Owner-only `/api/owner/**` endpoints with role checks, pagination, and no student photos, face data, embeddings or names in responses. Teachers/admins opening `/owner/*` get a friendly "Not allowed" page; owners opening `/app/*` are redirected to `/owner`.
- **Hindi i18n coverage**: ~615-key en/hi dictionary with a build-time parity gate (`scripts/check-i18n.mjs`, fails the build on missing/empty keys). Wired into AppShell, command palette, auth pages, owner console, public chrome, errors, toasts and empty states. English fallback for missing keys; "Partial" badge now reflects real coverage.
- **Split auth layout**: shared left-form/right-context-panel design for login and sign-up with headline, benefits, fake P/A/L sample sheet and pilot line; context panel hidden below 1024px.
- **Optional 3D scene** (`three@0.180.0`, pinned): decorative floating glass attendance sheet with P/A/L marks, emerald scan lines and particles on home, login and sign-up only. Lazy-loaded after idle, static SVG fallback (no WebGL / reduced-motion / save-data / low-memory / error), pauses when hidden or off-screen, full disposal, pixel ratio ≤ 2. Toggle: `NEXT_PUBLIC_ENABLE_3D`.

### Fixed
- **Logo contrast**: `tone="auto"` wordmark no longer renders white-on-white in the light theme; icon tile uses theme-safe ink colors.
- **Signup stepper**: 5-step bar stays inside the card from 320px up; compact labels, no stray overflow.
- **Home page claims**: removed unmeasured marketing claims; audience tabs show equal columns, balanced headings, strong tab contrast, and sample cards built only from true-by-design facts.
- **Workspace errors**: friendly error state with navigation instead of bare "Forbidden" text.

### Tests
- New permanent Playwright suites: `test_auth_split_layout.py` (6 widths × 2 themes × 2 langs), `test_scene3d.py` (fallbacks, pause/resume, chunk budget, TTI), plus existing public-layout and signup/2FA flows.

## [v0.4.0] - 2026-11-10

### Added
- **Unified Interior AppShell**: Single shared interior shell architecture with grouped collapsible sidebar (Workspace, Classes, Insights, Requests, Account), dynamic breadcrumbs, responsive topbar, and plan-lock indicators via `LockedFeature`.
- **Top Bar System**: Integrated global search and `Ctrl+K` command palette, persisted sun/moon theme toggle, bilingual English/Hindi switch, unread notification counter with dropdown preview, quick attendance trigger button, user profile menu with role badge, and development environment indicator.
- **Dedicated SVG Icon System**: Hand-crafted theme-aware inline SVG icons in `frontend-next/components/ui/Icons.tsx` replacing all previous emoji iconography and empty-state graphics.
- **Full Interior Views**: 17 complete `/app/*` routes covering:
  - Today's agenda (`/app/today`) with live timetable slot execution and manual roll-call fallback.
  - Class management & detail (`/app/classes`, `/app/classes/[id]`) with roster, enrolment shortcuts, and attendance trends.
  - Student directory & profile (`/app/students`, `/app/students/[id]`) with timeline and biometric consent status.
  - Session history & inspector (`/app/sessions`, `/app/sessions/[id]`) with AUTO/REVIEW/UNKNOWN distributions, absentee list, and review deep links.
  - Review queue (`/app/review`) with single-key faculty approvals.
  - Analytics & Reports (`/app/analytics`, `/app/reports`) with real inline SVG charts (present/absent donut, weekly trend line, student attendance bars, hourly heatmap).
  - Risk radar (`/app/risk`), Leave requests (`/app/leave`), Disputes (`/app/disputes`), Timetable (`/app/timetable`), Camera health (`/app/cameras`), Notifications (`/app/notifications`), Settings (`/app/settings`), and Help center (`/app/help`).

### Fixed
- **Tab Bar Overflow Bug**: Fixed the stray vertical scrollbar on the Overview / Subject Detail tab bar; implemented horizontal-only scrolling on compact mobile viewports (<480px) with hidden scrollbar chrome, full ARIA `role="tablist"` / `role="tab"` semantics, and keyboard arrow navigation.
- **Mobile Viewport Overflow**: Resolved horizontal overflow at 360px and 768px viewports by introducing responsive topbar collapse, clipping background ambient glows, and enforcing `overflow-x: clip`.
- **Color Contrast & Accessibility**: Resolved token contrast deficits to achieve 0 WCAG 2.1 AA/AAA failures across 86 light and dark interior views.
- **Heading Hierarchy**: Eliminated duplicate `<h1>` tags across dashboard and workspace pages to ensure single `h1` per route.

### Changed
- **Safe Repository Cleanup**: Archived unreferenced one-off scratch files and historical development logs; preserved all active test suites, evaluation tools, and operational documentation. Full repository backup bundle and archive secured outside repository tree prior to cleanup.

---

## [v0.3.0] - 2026-10-12
- Completed UI v2 overhaul and multi-shot capture integration.

## [v0.2.0] - 2026-08-13
- Spring Boot backend and FastAPI face service integration.

## [v0.1.0] - 2026-06-01
- Initial prototype release.

