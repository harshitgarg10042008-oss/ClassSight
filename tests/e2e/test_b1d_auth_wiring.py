"""
Stage B1d browser e2e: the frontend auth pages wired to the real B1c backend.

Covers, through the real UI (Playwright) plus Mailpit's HTTP API for email tokens:
  1. signup wizard -> Mailpit verification link -> /verify-email -> login -> /app
     landing as the new tenant's INSTITUTION_ADMIN (admin hub reachable).
  2. admin creates a TEACHER invite in /app/admin/invites -> Mailpit invite link ->
     /accept-invite -> login as the teacher.
  3. forgot-password -> Mailpit reset link -> /reset-password -> old password
     rejected at /login.
  4. /join-institution against slug "demo" -> admin approves via API -> Mailpit
     join-approved invite -> /accept-invite -> login.
  5. Garbage tokens on /verify-email, /reset-password and /accept-invite show
     generic failure wording (no enumeration hints).

All created data uses RTC_ prefixes and is removed in the module fixture's
finally block (psql + Mailpit message purge), mirroring tests/api/test_b1c_auth_flows.py.
"""

import os
import re
import subprocess
import time
import uuid

import pytest
import requests
from playwright.sync_api import sync_playwright

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")
BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")
MAILPIT = os.getenv("CLASSSIGHT_MAILPIT_URL", "http://localhost:8025")
REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))

RUN = uuid.uuid4().hex[:6]

ADMIN_EMAIL = f"rtc_{RUN}_e2e_admin@example.test"
ADMIN_NAME = "RTC E2E Admin"
INSTITUTION = "RTC_E2E_Inst"
SIGNUP_PASSWORD = "Rtc!E2eAdmin-2026"
NEW_PASSWORD = "Rtc!E2eReset-2027"
TEACHER_EMAIL = f"rtc_{RUN}_e2e_teacher@example.test"
# NOTE: the backend slugifies requested usernames ([^a-z0-9]+ -> '-'), so these
# must contain only lowercase letters/digits to survive unchanged.
TEACHER_USERNAME = f"rtce2eteacher{RUN}"
TEACHER_PASSWORD = "Rtc!E2eTeach-2026"
JOIN_EMAIL = f"rtc_{RUN}_e2e_join@example.test"
JOIN_USERNAME = f"rtce2ejoin{RUN}"
JOIN_PASSWORD = "Rtc!E2eJoin-2026"

TOKEN_RE = re.compile(r"[?&]token=([A-Za-z0-9_\-]{20,})")
GARBAGE_TOKEN = "A" * 43


def _psql(sql: str) -> str:
    proc = subprocess.run(
        ["docker", "compose", "exec", "-T", "postgres", "psql", "-U", "classsight", "-d", "classsight",
         "-t", "-A", "-v", "ON_ERROR_STOP=1", "-c", sql],
        capture_output=True, text=True, check=True, cwd=REPO_ROOT,
    )
    return proc.stdout.strip()


def _cleanup_rtc():
    _psql("""
    DO $$
    DECLARE
        tid BIGINT;
    BEGIN
        FOR tid IN SELECT id FROM public.tenants WHERE name LIKE 'RTC_%' LOOP
            DELETE FROM public.attendance_disputes WHERE tenant_id = tid;
            DELETE FROM public.attendance_override_audit WHERE tenant_id = tid;
            DELETE FROM public.late_capture_audit WHERE tenant_id = tid;
            DELETE FROM public.erp_sync_audits WHERE tenant_id = tid;
            DELETE FROM public.erp_sync_records WHERE tenant_id = tid;
            DELETE FROM public.attendance_records WHERE tenant_id = tid;
            DELETE FROM public.attendance_sessions WHERE tenant_id = tid;
            DELETE FROM public.class_sessions WHERE tenant_id = tid;
            DELETE FROM public.timetable_slots WHERE tenant_id = tid;
            DELETE FROM public.student_leaves WHERE tenant_id = tid;
            DELETE FROM public.teacher_leaves WHERE tenant_id = tid;
            DELETE FROM public.student_enrollments WHERE tenant_id = tid;
            DELETE FROM public.student_face_embeddings WHERE tenant_id = tid;
            DELETE FROM public.students WHERE tenant_id = tid;
            DELETE FROM public.faculty_subject_assignments WHERE tenant_id = tid;
            DELETE FROM public.cameras WHERE tenant_id = tid;
            DELETE FROM public.class_sections WHERE tenant_id = tid;
            DELETE FROM public.subjects WHERE tenant_id = tid;
            DELETE FROM public.rooms WHERE tenant_id = tid;
            DELETE FROM public.holidays WHERE tenant_id = tid;
            DELETE FROM public.academic_terms WHERE tenant_id = tid;
            DELETE FROM public.email_outbox WHERE tenant_id = tid;
            DELETE FROM public.email_verification_tokens WHERE tenant_id = tid;
            DELETE FROM public.password_reset_tokens WHERE tenant_id = tid;
            DELETE FROM public.invites WHERE tenant_id = tid;
            DELETE FROM public.join_requests WHERE tenant_id = tid;
            DELETE FROM public.auth_events WHERE tenant_id = tid;
            DELETE FROM public.refresh_tokens WHERE tenant_id = tid;
        END LOOP;
        DELETE FROM public.email_outbox
            WHERE to_address ILIKE 'rtc_%' OR payload->>'requesterEmail' ILIKE 'rtc_%';
        DELETE FROM public.invites WHERE email ILIKE 'rtc_%';
        DELETE FROM public.join_requests WHERE email ILIKE 'rtc_%';
        DELETE FROM public.auth_events WHERE username_attempted ILIKE 'rtc_%';
        DELETE FROM public.email_verification_tokens
            WHERE user_id IN (SELECT id FROM public.users WHERE email ILIKE 'rtc_%' OR username ILIKE 'rtc_%');
        DELETE FROM public.password_reset_tokens
            WHERE user_id IN (SELECT id FROM public.users WHERE email ILIKE 'rtc_%' OR username ILIKE 'rtc_%');
        DELETE FROM public.refresh_tokens
            WHERE user_id IN (SELECT id FROM public.users WHERE email ILIKE 'rtc_%' OR username ILIKE 'rtc_%');
        DELETE FROM public.users
            WHERE email ILIKE 'rtc_%' OR username ILIKE 'rtc_%'
               OR tenant_id IN (SELECT id FROM public.tenants WHERE name LIKE 'RTC_%');
        DELETE FROM public.tenants WHERE name LIKE 'RTC_%';
    END $$;
    """)


def _mailpit_messages() -> list:
    resp = requests.get(f"{MAILPIT}/api/v1/messages?limit=200", timeout=15)
    resp.raise_for_status()
    return resp.json().get("messages", [])


def _mailpit_body(message_id: str) -> str:
    resp = requests.get(f"{MAILPIT}/api/v1/message/{message_id}", timeout=15)
    resp.raise_for_status()
    data = resp.json()
    return (data.get("Text") or "") + "\n" + (data.get("HTML") or "")


def _wait_email(env, to_addr: str, subject_part: str, timeout: int = 90) -> str:
    """Poll Mailpit until a matching email arrives; returns the message body."""
    deadline = time.time() + timeout
    seen = env.setdefault("mail_seen", set())
    while time.time() < deadline:
        for msg in _mailpit_messages():
            mid = msg.get("ID")
            if not mid or mid in seen:
                continue
            tos = [t.get("Address", "").lower() for t in msg.get("To", [])]
            subject = (msg.get("Subject") or "").lower()
            if to_addr.lower() in tos and subject_part.lower() in subject:
                seen.add(mid)
                return _mailpit_body(mid)
        time.sleep(3)
    raise AssertionError(f"Timed out waiting for Mailpit email to {to_addr} subject~{subject_part!r}")


def _extract_token(body: str) -> str:
    match = TOKEN_RE.search(body)
    assert match, f"No token= found in email body: {body[:400]}"
    return match.group(1)


def _api_login(identifier: str, password: str) -> dict:
    resp = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": identifier, "password": password},
        timeout=30,
    )
    assert resp.status_code == 200, f"API login failed for {identifier}: {resp.status_code} {resp.text[:200]}"
    return {"Authorization": f"Bearer {resp.json()['token']}"}


def _new_page(playwright):
    browser = playwright.chromium.launch(headless=True, args=["--no-sandbox"])
    context = browser.new_context(viewport={"width": 1280, "height": 900})
    return browser, context, context.new_page()


def _ui_login(page, identifier: str, password: str):
    page.goto(f"{FRONTEND}/login", wait_until="networkidle")
    page.locator("input[autocomplete='username']").fill(identifier)
    page.locator("input[autocomplete='current-password']").fill(password)
    page.get_by_role("button", name="Sign in").click()
    page.wait_for_url("**/app", wait_until="networkidle", timeout=30000)


@pytest.fixture(scope="module")
def e2e_env():
    _cleanup_rtc()
    env = {"run": RUN}
    try:
        yield env
    finally:
        try:
            requests.delete(f"{MAILPIT}/api/v1/messages", timeout=15)
        except Exception:
            pass
        _cleanup_rtc()


def test_01_signup_verify_login_admin_landing(e2e_env):
    with sync_playwright() as playwright:
        browser, _context, page = _new_page(playwright)
        try:
            # Wizard step 1: account details.
            page.goto(f"{FRONTEND}/signup", wait_until="networkidle")
            page.locator("#signup-name").fill(ADMIN_NAME)
            page.locator("#signup-email").fill(ADMIN_EMAIL)
            page.locator("#signup-password").fill(SIGNUP_PASSWORD)
            page.locator("#signup-confirm").fill(SIGNUP_PASSWORD)
            page.get_by_role("button", name="Next: Institution Details").click()

            # Step 2: institution.
            page.locator("#signup-inst").fill(INSTITUTION)
            page.get_by_role("button", name="Next: Role & Access").click()

            # Step 3: role (visual only).
            page.get_by_role("button", name="Next: Select Plan").click()

            # Step 4: submit -> POST /auth/signup.
            with page.expect_response(
                lambda r: r.url.endswith("/auth/signup") and r.request.method == "POST", timeout=30000
            ) as signup_res:
                page.get_by_role("button", name="Complete Setup").click()
            assert signup_res.value.status == 201
            page.get_by_text("Check your email").wait_for(timeout=15000)

            # Verification email -> token -> /verify-email.
            body = _wait_email(e2e_env, ADMIN_EMAIL, "Verify your ClassSight email")
            token = _extract_token(body)
            page.goto(f"{FRONTEND}/verify-email?token={token}", wait_until="networkidle")
            page.get_by_text("Email verified").wait_for(timeout=30000)

            # Login lands on /app as the new tenant admin.
            _ui_login(page, ADMIN_EMAIL, SIGNUP_PASSWORD)
            assert "/app" in page.url

            # The admin hub is reachable only for admin roles.
            page.goto(f"{FRONTEND}/app/admin", wait_until="networkidle")
            page.get_by_role("heading", name="Administration").wait_for(timeout=15000)
        finally:
            browser.close()


def test_02_admin_invites_teacher_accept_login(e2e_env):
    with sync_playwright() as playwright:
        browser, _context, page = _new_page(playwright)
        try:
            _ui_login(page, ADMIN_EMAIL, SIGNUP_PASSWORD)

            # Create the invite through the admin UI.
            page.goto(f"{FRONTEND}/app/admin/invites", wait_until="networkidle")
            page.locator("#invite-email").fill(TEACHER_EMAIL)
            page.locator("#invite-role").select_option("TEACHER")
            page.get_by_role("button", name="Send invite").click()
            page.get_by_role("cell", name=TEACHER_EMAIL).wait_for(timeout=15000)

            # Accept through the emailed link.
            body = _wait_email(e2e_env, TEACHER_EMAIL, "You have been invited to ClassSight")
            token = _extract_token(body)
            page.goto(f"{FRONTEND}/accept-invite?token={token}", wait_until="networkidle")
            page.get_by_text("Institution:").wait_for(timeout=15000)
            page.locator("#invite-name").fill("RTC E2E Teacher")
            page.locator("#invite-username").fill(TEACHER_USERNAME)
            page.locator("#invite-pw").fill(TEACHER_PASSWORD)
            page.locator("#invite-confirm").fill(TEACHER_PASSWORD)
            page.get_by_role("button", name="Accept Invitation").click()
            page.get_by_text("Invitation accepted").wait_for(timeout=15000)

            # Teacher can sign in and lands inside the workspace.
            _ui_login(page, TEACHER_USERNAME, TEACHER_PASSWORD)
            assert "/app" in page.url
        finally:
            browser.close()


def test_03_forgot_reset_old_password_fails(e2e_env):
    with sync_playwright() as playwright:
        browser, _context, page = _new_page(playwright)
        try:
            page.goto(f"{FRONTEND}/forgot-password", wait_until="networkidle")
            page.locator("#forgot-email").fill(ADMIN_EMAIL)
            with page.expect_response(
                lambda r: r.url.endswith("/auth/forgot-password") and r.request.method == "POST", timeout=30000
            ) as forgot_res:
                page.get_by_role("button", name="Send Recovery Instructions").click()
            assert forgot_res.value.status == 202
            page.get_by_text("Instructions sent").wait_for(timeout=15000)

            body = _wait_email(e2e_env, ADMIN_EMAIL, "Reset your ClassSight password")
            token = _extract_token(body)

            page.goto(f"{FRONTEND}/reset-password?token={token}", wait_until="networkidle")
            page.locator("#reset-pw").fill(NEW_PASSWORD)
            page.locator("#reset-confirm-pw").fill(NEW_PASSWORD)
            page.get_by_role("button", name="Update Password").click()
            page.get_by_text("Password updated").wait_for(timeout=15000)

            # Old password is rejected; new password works.
            page.goto(f"{FRONTEND}/login", wait_until="networkidle")
            page.locator("input[autocomplete='username']").fill(ADMIN_EMAIL)
            page.locator("input[autocomplete='current-password']").fill(SIGNUP_PASSWORD)
            page.get_by_role("button", name="Sign in").click()
            page.get_by_role("alert").wait_for(timeout=15000)
            assert "/app" not in page.url

            _ui_login(page, ADMIN_EMAIL, NEW_PASSWORD)
        finally:
            browser.close()


def test_04_join_request_approve_then_accept(e2e_env):
    # Public side: request to join the seeded "demo" institution via the UI.
    with sync_playwright() as playwright:
        browser, _context, page = _new_page(playwright)
        try:
            page.goto(f"{FRONTEND}/join-institution", wait_until="networkidle")
            # Guard against filling before React hydration wipes the controlled input.
            slug_input = page.locator("#join-slug")
            for _ in range(5):
                slug_input.fill("demo")
                page.wait_for_timeout(300)
                if slug_input.input_value() == "demo":
                    break
            assert slug_input.input_value() == "demo"
            page.get_by_role("button", name="Find Institution").click()
            page.get_by_text("Demo Institution").wait_for(timeout=15000)
            page.locator("#join-name").fill("RTC E2E Joiner")
            page.locator("#join-email").fill(JOIN_EMAIL)
            page.locator("#join-role").select_option("TEACHER")
            page.get_by_role("button", name="Send Join Request").click()
            page.get_by_text("Request received").wait_for(timeout=15000)
        finally:
            browser.close()

    # Admin side: approve via API (same endpoint the admin UI calls).
    demo_admin = _api_login("admin", "admin123")
    pending = requests.get(
        f"{BACKEND}/admin/join-requests", params={"status": "PENDING"},
        headers=demo_admin, timeout=15,
    )
    assert pending.status_code == 200
    matches = [r for r in pending.json() if r["email"] == JOIN_EMAIL]
    assert len(matches) == 1, f"expected one pending join request for {JOIN_EMAIL}"
    approve = requests.post(
        f"{BACKEND}/admin/join-requests/{matches[0]['id']}/approve",
        headers=demo_admin, timeout=15,
    )
    assert approve.status_code == 200, approve.text

    # Invitee side: accept through the emailed link, then sign in.
    body = _wait_email(e2e_env, JOIN_EMAIL, "join request was approved")
    token = _extract_token(body)
    with sync_playwright() as playwright:
        browser, _context, page = _new_page(playwright)
        try:
            page.goto(f"{FRONTEND}/accept-invite?token={token}", wait_until="networkidle")
            page.get_by_text("Institution:").wait_for(timeout=15000)
            page.locator("#invite-name").fill("RTC E2E Joiner")
            page.locator("#invite-username").fill(JOIN_USERNAME)
            page.locator("#invite-pw").fill(JOIN_PASSWORD)
            page.locator("#invite-confirm").fill(JOIN_PASSWORD)
            page.get_by_role("button", name="Accept Invitation").click()
            page.get_by_text("Invitation accepted").wait_for(timeout=15000)

            _ui_login(page, JOIN_USERNAME, JOIN_PASSWORD)
            assert "/app" in page.url
        finally:
            browser.close()


def test_05_garbage_tokens_show_generic_failure():
    with sync_playwright() as playwright:
        browser, _context, page = _new_page(playwright)
        try:
            page.goto(f"{FRONTEND}/verify-email?token={GARBAGE_TOKEN}", wait_until="networkidle")
            page.get_by_text("invalid or has expired").wait_for(timeout=30000)

            page.goto(f"{FRONTEND}/accept-invite?token={GARBAGE_TOKEN}", wait_until="networkidle")
            page.get_by_text("invalid or has expired").wait_for(timeout=30000)

            page.goto(f"{FRONTEND}/reset-password?token={GARBAGE_TOKEN}", wait_until="networkidle")
            page.locator("#reset-pw").fill("Rtc!Garbage-2026")
            page.locator("#reset-confirm-pw").fill("Rtc!Garbage-2026")
            page.get_by_role("button", name="Update Password").click()
            page.locator(".cs-banner-error").wait_for(timeout=15000)
        finally:
            browser.close()
