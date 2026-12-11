# Student and parent portal (B4)

## Student accounts

Student sign-in accounts have the `STUDENT` role and are linked to exactly one `students` row in the same tenant. Institution administrators may invite a student with a specific student-row ID through `POST /admin/invites`. Alternatively, an authenticated, unlinked `STUDENT` account submits `POST /portal/claims` with its institution slug and roll number. The claim remains pending until an administrator reviews it in `GET /admin/portal-claims` and calls `/admin/portal-claims/{id}/approve` or `/reject`. Approval refuses an already-linked student/account. Claiming a roll number alone never grants access.

The portal exposes the existing student features under `/portal/student/**`: profile, finalized attendance, summary, timetable, disputes and leave requests. Existing `/student/**` routes remain available to staff, but a `STUDENT` account is always resolved through its stored account link; a supplied roll number cannot switch it to another student. A student account without an approved link receives no student record.

## Parent accounts

`PARENT` accounts are created via an administrator invite targeted to one tenant-local student (`POST /admin/invites` with `role: "PARENT"`, `studentId`, and optional `relation`). Accepting that invite creates the guardian link. Administrators may manage links through `/admin/guardian-links`; parent users cannot create or remove links.

Parent routes are read-only: `GET /portal/parent/students`, `/portal/parent/students/{studentId}/summary`, and `/portal/parent/students/{studentId}/alerts`. Every query joins `guardian_links` on the authenticated parent user ID and tenant ID. A student not linked to that parent returns `404`, including a valid ID in another tenant. The alert view currently reports a low-attendance alert below 75% when finalized attendance exists; it is not an emergency notification service.

The guardian link has separate `guardian_consent_recorded` and `verified_at` fields. These are records of the institution's action, not legal certification or a claim of compliance. Under-18 consent remains subject to a lawyer's review as documented in [security notes](security.md).

## Administrator UI

Use `/app/admin/integrations` to review student claims, invite parents, link existing parent accounts, and unlink guardians. All admin actions are tenant-scoped and written to the B2 admin audit log.
