"""Stage B2 browser workflows against the real frontend, API, PostgreSQL and Mailpit."""

import base64
import hashlib
import hmac
import os
import re
import struct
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
RUN = uuid.uuid4().hex[:8]
EMAIL = f"rtc_b2_e2e_{RUN}@example.test"
PASSWORD = "Rtc!B2Browser-2026"
INSTITUTION = f"RTC_B2_E2E_{RUN}"
TOKEN_RE = re.compile(r"[?&]token=([A-Za-z0-9_-]{20,})")
XHR = {"X-Requested-With": "XMLHttpRequest"}


def _psql(sql: str) -> str:
    proc = subprocess.run(
        ["docker", "compose", "exec", "-T", "postgres", "psql", "-U", "classsight", "-d", "classsight",
         "-t", "-A", "-v", "ON_ERROR_STOP=1", "-c", sql],
        capture_output=True, text=True, check=True, cwd=REPO_ROOT,
    )
    return proc.stdout.strip()


def _cleanup():
    _psql(f"""
    DO $$
    DECLARE tid BIGINT;
    BEGIN
        FOR tid IN SELECT id FROM public.tenants WHERE name = '{INSTITUTION}' LOOP
            DELETE FROM public.users WHERE tenant_id = tid;
            DELETE FROM public.tenants WHERE id = tid;
        END LOOP;
        DELETE FROM public.email_outbox WHERE to_address ILIKE 'rtc_b2_e2e_%';
    END $$;
    """)


def _cleanup_mailpit_messages():
    try:
        response = requests.get(f"{MAILPIT}/api/v1/messages?limit=500", timeout=15)
        response.raise_for_status()
        test_message_ids = []
        for message in response.json().get("messages", []):
            recipients = [entry.get("Address", "").lower() for entry in message.get("To", [])]
            if any(address.startswith("rtc_b2_e2e_") for address in recipients):
                test_message_ids.append(message["ID"])
        if test_message_ids:
            deleted = requests.delete(
                f"{MAILPIT}/api/v1/messages", json={"IDs": test_message_ids}, timeout=15)
            deleted.raise_for_status()
        remaining = requests.get(f"{MAILPIT}/api/v1/messages?limit=500", timeout=15)
        remaining.raise_for_status()
        assert not any(
            any(entry.get("Address", "").lower().startswith("rtc_b2_e2e_") for entry in message.get("To", []))
            for message in remaining.json().get("messages", [])
        ), "RTC B2 browser Mailpit messages were not fully cleaned up"
    except requests.RequestException as exc:
        raise AssertionError("Could not clean RTC B2 browser Mailpit messages") from exc


def _verification_token() -> str:
    deadline = time.time() + 90
    while time.time() < deadline:
        response = requests.get(f"{MAILPIT}/api/v1/messages?limit=200", timeout=15)
        response.raise_for_status()
        for message in response.json().get("messages", []):
            recipients = [entry.get("Address", "").lower() for entry in message.get("To", [])]
            if EMAIL.lower() not in recipients:
                continue
            details = requests.get(f"{MAILPIT}/api/v1/message/{message['ID']}", timeout=15)
            details.raise_for_status()
            body = (details.json().get("Text") or "") + "\n" + (details.json().get("HTML") or "")
            match = TOKEN_RE.search(body)
            if match:
                return match.group(1)
        time.sleep(2)
    raise AssertionError("Timed out waiting for B2 verification email")


def _totp(secret: str, step_offset: int = 0) -> str:
    key = base64.b32decode(secret, casefold=True)
    step = int(time.time() // 30) + step_offset
    digest = hmac.new(key, struct.pack(">Q", step), hashlib.sha1).digest()
    offset = digest[-1] & 0x0F
    binary = struct.unpack(">I", digest[offset:offset + 4])[0] & 0x7FFFFFFF
    return f"{binary % 1_000_000:06d}"


def _enter_otp(page, code: str):
    for index, digit in enumerate(code):
        page.locator(".cs-otp-group input").nth(index).fill(digit)


@pytest.fixture(scope="module", autouse=True)
def rtc_b2_data():
    _cleanup()
    try:
        yield
    finally:
        _cleanup_mailpit_messages()
        _cleanup()


def test_b2_login_challenge_plans_notifications_and_audit():
    signup = requests.post(
        f"{BACKEND}/auth/signup",
        json={"institutionName": INSTITUTION, "adminName": "RTC B2 Browser Admin",
              "email": EMAIL, "password": PASSWORD},
        headers=XHR, timeout=30,
    )
    assert signup.status_code == 201
    verification = requests.post(f"{BACKEND}/auth/verify-email",
                                 json={"token": _verification_token()}, headers=XHR, timeout=30)
    assert verification.status_code == 200

    login = requests.post(f"{BACKEND}/auth/login",
                          json={"usernameOrEmail": EMAIL, "password": PASSWORD},
                          headers=XHR, timeout=30)
    assert login.status_code == 200
    admin_headers = {"Authorization": f"Bearer {login.json()['token']}", **XHR}
    me = requests.get(f"{BACKEND}/auth/me", headers=admin_headers, timeout=30).json()
    tenant_id = me["tenant"]["id"]
    _psql(
        f"UPDATE public.tenants SET plan_key = 'pro' WHERE id = {tenant_id};"
        f"UPDATE public.subscriptions SET plan_key = 'pro', status = 'ACTIVE' WHERE tenant_id = {tenant_id};"
    )

    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(headless=True, args=["--no-sandbox"])
        context = browser.new_context(viewport={"width": 1280, "height": 900})
        page = context.new_page()
        try:
            page.goto(f"{FRONTEND}/login", wait_until="networkidle")
            page.locator("#login-username").fill(EMAIL)
            page.locator("#login-password").fill(PASSWORD)
            page.get_by_role("button", name="Sign In").click()
            page.wait_for_url("**/app", wait_until="networkidle", timeout=30000)

            page.goto(f"{FRONTEND}/app/settings/two-factor", wait_until="networkidle")
            page.get_by_role("button", name="Set up authenticator").click()
            secret = page.locator("code").first.inner_text()
            page.locator("#enrollment-code").fill(_totp(secret))
            page.get_by_role("button", name="Verify and enable").click()
            page.get_by_role("heading", name="Save your recovery codes").wait_for(timeout=15000)
            assert page.locator("li code").count() == 10

            context.clear_cookies()
            page.goto(f"{FRONTEND}/login", wait_until="networkidle")
            page.locator("#login-username").fill(EMAIL)
            page.locator("#login-password").fill(PASSWORD)
            page.get_by_role("button", name="Sign In").click()
            page.wait_for_url("**/two-factor", wait_until="networkidle", timeout=30000)
            _enter_otp(page, _totp(secret, 1))
            page.get_by_role("button", name="Verify & Sign In").click()
            page.wait_for_url("**/app", wait_until="networkidle", timeout=30000)

            page.goto(f"{FRONTEND}/app/admin/plan", wait_until="networkidle")
            page.get_by_role("heading", name="Pro").wait_for(timeout=15000)
            page.get_by_text("Monthly attendance captures").wait_for()

            page.goto(f"{FRONTEND}/app/admin/audit-log", wait_until="networkidle")
            page.get_by_text("TOTP_ENROLLED").wait_for(timeout=15000)

            page.goto(f"{FRONTEND}/app/settings?tab=notifications", wait_until="networkidle")
            page.get_by_text("Enable SMS parent alerts").wait_for(timeout=15000)
            page.get_by_label("Low-attendance threshold (%)").fill("81")
            page.get_by_role("button", name="Save Notification Rules").click()
            page.get_by_role("status").filter(has_text="Notification preferences saved").wait_for(timeout=15000)
        finally:
            context.close()
            browser.close()
