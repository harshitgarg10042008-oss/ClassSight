"""Browser coverage for student/parent portals and the admin integrations screen."""

import os
import subprocess
import uuid

import pytest
from playwright.sync_api import sync_playwright

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")
REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
RUN = uuid.uuid4().hex[:8]
PREFIX = f"RTC_B4UI_{RUN}"
STUDENT_USERNAME = f"{PREFIX}_student"
PARENT_USERNAME = f"{PREFIX}_parent"
STUDENT_ROLL = f"{PREFIX}_ROLL"


def _psql(sql: str) -> str:
    proc = subprocess.run(
        ["docker", "compose", "exec", "-T", "postgres", "psql", "-U", "classsight",
         "-d", "classsight", "-t", "-A", "-v", "ON_ERROR_STOP=1", "-c", sql],
        capture_output=True, text=True, check=True, cwd=REPO_ROOT,
    )
    return proc.stdout.strip()


def _cleanup():
    _psql(f"""
    DELETE FROM public.auth_events WHERE username_attempted ILIKE '{PREFIX}%';
    DELETE FROM public.guardian_links WHERE parent_user_id IN
        (SELECT id FROM public.users WHERE username LIKE '{PREFIX}%');
    DELETE FROM public.students WHERE roll_number LIKE '{PREFIX}%';
    DELETE FROM public.users WHERE username LIKE '{PREFIX}%';
    """)


def _create_fixtures():
    _psql(f"""
    DO $$
    DECLARE
        pwd TEXT;
        student_user BIGINT;
        parent_user BIGINT;
        student_id BIGINT;
    BEGIN
        SELECT password INTO pwd FROM public.users WHERE username = 'teacher';
        INSERT INTO public.users (username, password, full_name, email, role, enabled,
                                  must_change_password, tenant_id, email_verified, created_at)
        VALUES ('{STUDENT_USERNAME}', pwd, 'RTC Portal Student', '{STUDENT_USERNAME}@example.test',
                'STUDENT', true, false, 1, true, now())
        RETURNING id INTO student_user;
        INSERT INTO public.users (username, password, full_name, email, role, enabled,
                                  must_change_password, tenant_id, email_verified, created_at)
        VALUES ('{PARENT_USERNAME}', pwd, 'RTC Portal Parent', '{PARENT_USERNAME}@example.test',
                'PARENT', true, false, 1, true, now())
        RETURNING id INTO parent_user;
        INSERT INTO public.students (roll_number, first_name, last_name, email, active, consent_given,
                                     guardian_consent_recorded, class_section_id, tenant_id, created_at, user_id)
        VALUES ('{STUDENT_ROLL}', 'RTC Portal', 'Student', '{STUDENT_USERNAME}@example.test', true,
                false, false, 1, 1, now(), student_user)
        RETURNING id INTO student_id;
        INSERT INTO public.guardian_links (tenant_id, parent_user_id, student_id, relation,
                                           guardian_consent_recorded, verified_at)
        VALUES (1, parent_user, student_id, 'guardian', false, now());
    END $$;
    """)


def _new_page(playwright):
    browser = playwright.chromium.launch(headless=True, args=["--no-sandbox"])
    context = browser.new_context(viewport={"width": 1400, "height": 900})
    return browser, context, context.new_page()


def _ui_login(page, username: str, password: str):
    page.goto(f"{FRONTEND}/login", wait_until="networkidle")
    page.locator("input[autocomplete='username']").fill(username)
    page.locator("input[autocomplete='current-password']").fill(password)
    with page.expect_response(lambda response: response.url.endswith("/auth/login"), timeout=30000) as login:
        page.get_by_role("button", name="Sign in").click()
    assert login.value.status == 200, f"Login failed: {login.value.status}"
    try:
        page.wait_for_url("**/app", wait_until="networkidle", timeout=30000)
    except Exception as exc:
        raise AssertionError(f"Login succeeded but navigation failed: {page.url}: {page.locator('body').inner_text()[:1000]}") from exc


@pytest.fixture(scope="module", autouse=True)
def rtc_portal_fixtures():
    _cleanup()
    _create_fixtures()
    try:
        yield
    finally:
        _cleanup()


def test_b4_student_parent_and_admin_portal_pages():
    with sync_playwright() as playwright:
        browser, context, page = _new_page(playwright)
        try:
            _ui_login(page, "admin", "admin123")
            page.goto(f"{FRONTEND}/app/admin/integrations", wait_until="networkidle")
            page.get_by_role("heading", name="Portal and integrations").wait_for(timeout=20000)
            page.get_by_role("heading", name="Student account claims").wait_for()
            page.get_by_role("heading", name="Endpoint management").wait_for()

            page.close()
            page = context.new_page()
            _ui_login(page, STUDENT_USERNAME, "teacher123")
            page.goto(f"{FRONTEND}/portal", wait_until="networkidle")
            try:
                page.get_by_role("heading", name="RTC Portal Student").wait_for(timeout=20000)
            except Exception as exc:
                raise AssertionError(f"Student portal did not render: {page.url}: {page.locator('body').inner_text()[:1000]}") from exc
            page.get_by_text(STUDENT_ROLL, exact=True).wait_for()
            page.get_by_role("tab", name="Attendance").click()
            page.get_by_text("No records to show.").wait_for()

            page.close()
            page = context.new_page()
            _ui_login(page, PARENT_USERNAME, "teacher123")
            page.goto(f"{FRONTEND}/portal", wait_until="networkidle")
            page.get_by_role("heading", name="Linked students").wait_for(timeout=20000)
            page.get_by_text(STUDENT_ROLL).wait_for()
            page.get_by_role("heading", name="Attendance summary").wait_for()
        finally:
            browser.close()
