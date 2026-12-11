"""
Stage B3 browser e2e: the wired admin student-privacy UI (/app/admin/students).

Covers, through the real UI (Playwright) plus psql/MinIO for fixture state:
  1. Admin login -> /app/admin/students lists real students from
     GET /admin/students with consent badges.
  2. "Withdraw consent" on an RTC_ fixture student -> confirm dialog -> the row
     flips to Withdrawn and the withdraw API was really called (DB verified).
  3. "Export" triggers a real ZIP download (browser download event).
  4. "Delete" requires typing the roll number; wrong text is rejected, correct
     text deletes the student (DB verified).

Fixture students are RTC_-prefixed SQL rows in the demo tenant (same approach
as tests/api/test_b3_privacy.py) and are removed in teardown.
"""

import os
import subprocess
import uuid

import pytest
import requests
from playwright.sync_api import sync_playwright

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")
BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")
REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))

RUN = uuid.uuid4().hex[:6]
STU_WITHDRAW = f"RTC_UI_WD_{RUN}"
STU_DELETE = f"RTC_UI_DEL_{RUN}"
STU_EXPORT = f"RTC_UI_EXP_{RUN}"
CLASS_SECTION = 1
DEMO_TENANT = 1


def _psql(sql: str) -> str:
    proc = subprocess.run(
        ["docker", "compose", "exec", "-T", "postgres", "psql", "-U", "classsight",
         "-d", "classsight", "-t", "-A", "-v", "ON_ERROR_STOP=1", "-c", sql],
        capture_output=True, text=True, check=True, cwd=REPO_ROOT,
    )
    return proc.stdout.strip()


def _insert_student(roll: str) -> int:
    _psql(f"""
    INSERT INTO public.students
        (roll_number, first_name, last_name, active, class_section_id, tenant_id,
         consent_given, consented_at, consent_given_at, consent_version,
         created_at, updated_at)
    VALUES ('{roll}', 'RTC', 'UiPrivacy', true, {CLASS_SECTION}, {DEMO_TENANT},
            true, now(), now(), 'v1', now(), now());
    """)
    sid = int(_psql(
        f"SELECT id FROM public.students WHERE roll_number='{roll}' ORDER BY id DESC LIMIT 1;")
        .splitlines()[-1].strip())
    _psql(f"UPDATE public.students SET consented_by = 5 WHERE id = {sid};")
    _psql(f"""
    INSERT INTO public.student_enrollments
        (student_id, class_section_id, subject_id, active, tenant_id, created_at, updated_at)
    VALUES ({sid}, {CLASS_SECTION}, NULL, true, {DEMO_TENANT}, now(), now());
    """)
    return sid


def _cleanup_rtc():
    _psql("""
    DO $$
    DECLARE
        rtc_students BIGINT[];
    BEGIN
        SELECT array_agg(id) INTO rtc_students FROM public.students
            WHERE roll_number LIKE 'RTC\\_%';
        IF rtc_students IS NOT NULL THEN
            DELETE FROM public.attendance_disputes WHERE student_id = ANY(rtc_students);
            DELETE FROM public.attendance_override_audit WHERE student_id = ANY(rtc_students);
            DELETE FROM public.attendance_records WHERE student_id = ANY(rtc_students);
            DELETE FROM public.student_enrollments WHERE student_id = ANY(rtc_students);
            DELETE FROM public.student_face_embeddings WHERE student_id = ANY(rtc_students);
            DELETE FROM public.student_leaves WHERE student_id = ANY(rtc_students);
            DELETE FROM public.students WHERE id = ANY(rtc_students);
        END IF;
        DELETE FROM public.auth_events
        WHERE type IN ('CONSENT_WITHDRAWN','GUARDIAN_CONSENT_RECORDED',
                       'STUDENT_EXPORTED','STUDENT_DELETED')
          AND created_at > now() - interval '6 hours';
    END $$;
    """)


def _new_page(playwright):
    browser = playwright.chromium.launch(headless=True, args=["--no-sandbox"])
    context = browser.new_context(viewport={"width": 1400, "height": 900})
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
    env = {
        "run": RUN,
        "withdraw_id": _insert_student(STU_WITHDRAW),
        "delete_id": _insert_student(STU_DELETE),
        "export_id": _insert_student(STU_EXPORT),
    }
    try:
        yield env
    finally:
        _cleanup_rtc()
        leftover = _psql(
            "SELECT count(*) FROM public.students WHERE roll_number LIKE 'RTC\\_%';"
        ).splitlines()[-1].strip()
        assert leftover == "0", f"RTC_ student cleanup failed: {leftover} rows left"


def _row_for(page, roll: str):
    return page.locator("tr", has_text=roll)


def test_01_admin_students_page_lists_consent(e2e_env):
    with sync_playwright() as playwright:
        browser, _context, page = _new_page(playwright)
        try:
            _ui_login(page, "admin", "admin123")
            page.goto(f"{FRONTEND}/app/admin/students", wait_until="networkidle")
            page.get_by_role("heading", name="Student privacy actions").wait_for(timeout=20000)
            for roll in (STU_WITHDRAW, STU_DELETE, STU_EXPORT):
                row = _row_for(page, roll)
                row.wait_for(timeout=15000)
                assert "Active" in row.inner_text()
        finally:
            browser.close()


def test_02_withdraw_consent_via_ui(e2e_env):
    sid = e2e_env["withdraw_id"]
    with sync_playwright() as playwright:
        browser, _context, page = _new_page(playwright)
        try:
            page.on("dialog", lambda dialog: dialog.accept())
            _ui_login(page, "admin", "admin123")
            page.goto(f"{FRONTEND}/app/admin/students", wait_until="networkidle")
            row = _row_for(page, STU_WITHDRAW)
            row.wait_for(timeout=20000)
            row.get_by_role("button", name="Withdraw consent").click()
            # Confirm state: success notice + row flips to Withdrawn.
            page.get_by_text("Consent withdrawn for").wait_for(timeout=20000)
            row = _row_for(page, STU_WITHDRAW)
            row.get_by_text("Withdrawn", exact=True).wait_for(timeout=15000)
        finally:
            browser.close()

    # Backend truth: consent stamp set, withdraw is idempotent server-side.
    assert _psql(
        f"SELECT consent_withdrawn_at IS NOT NULL FROM public.students WHERE id={sid};"
    ).splitlines()[-1].strip() == "t"
    assert _psql(
        "SELECT count(*) FROM public.auth_events WHERE type='CONSENT_WITHDRAWN' "
        "AND created_at > now() - interval '15 minutes';"
    ).splitlines()[-1].strip() == "1"


def test_03_export_downloads_zip(e2e_env):
    with sync_playwright() as playwright:
        browser, context, page = _new_page(playwright)
        try:
            _ui_login(page, "admin", "admin123")
            page.goto(f"{FRONTEND}/app/admin/students", wait_until="networkidle")
            row = _row_for(page, STU_EXPORT)
            row.wait_for(timeout=20000)
            with page.expect_download(timeout=20000) as download_info:
                row.get_by_role("button", name="Export").click()
            download = download_info.value
            assert download.suggested_filename.endswith(".zip")
            path = download.path()
            assert path and os.path.getsize(path) > 100
            page.get_by_text("Export downloaded for").wait_for(timeout=15000)
        finally:
            browser.close()


def test_04_delete_requires_typed_roll_number(e2e_env):
    sid = e2e_env["delete_id"]
    with sync_playwright() as playwright:
        browser, _context, page = _new_page(playwright)
        try:
            _ui_login(page, "admin", "admin123")
            page.goto(f"{FRONTEND}/app/admin/students", wait_until="networkidle")
            row = _row_for(page, STU_DELETE)
            row.wait_for(timeout=20000)
            row.get_by_role("button", name="Delete", exact=True).click()

            # Inline typed-confirm banner appears for this student.
            banner = page.locator(".cs-banner-error").filter(has_text=STU_DELETE)
            banner.wait_for(timeout=10000)

            # Wrong roll number -> error, student still present.
            banner.locator("input").fill("WRONG-ROLL")
            banner.get_by_role("button", name="Delete permanently").click()
            page.get_by_text("Type the roll number").wait_for(timeout=10000)
            assert _psql(f"SELECT count(*) FROM public.students WHERE id={sid};").splitlines()[-1].strip() == "1"

            # Correct roll number -> deleted.
            banner.locator("input").fill(STU_DELETE)
            banner.get_by_role("button", name="Delete permanently").click()
            page.get_by_text("was permanently deleted").wait_for(timeout=20000)
        finally:
            browser.close()

    assert _psql(f"SELECT count(*) FROM public.students WHERE id={sid};").splitlines()[-1].strip() == "0"
