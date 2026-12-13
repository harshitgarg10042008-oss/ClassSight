"""Stage B2 live API coverage. All database and mail data uses RTC_B2_ names."""

import base64
import hashlib
import hmac
import os
import re
import struct
import subprocess
import time
import uuid

import requests

BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")
MAILPIT = os.getenv("CLASSSIGHT_MAILPIT_URL", "http://localhost:8025")
REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
RUN = uuid.uuid4().hex[:8]
EMAIL = f"rtc_b2_{RUN}_admin@example.test"
USERNAME = f"rtcb2admin{RUN}"
PASSWORD = "Rtc!B2Admin-2026"
OWNER = f"rtc_b2_owner_{RUN}"
OWNER_EMAIL = f"rtc_b2_owner_{RUN}@example.test"
INSTITUTION = f"RTC_B2_{RUN}"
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
    _psql("""
    DO $$
    DECLARE tid BIGINT;
    BEGIN
        FOR tid IN SELECT id FROM public.tenants WHERE name LIKE 'RTC_B2_%' LOOP
            DELETE FROM public.users WHERE tenant_id = tid;
            DELETE FROM public.tenants WHERE id = tid;
        END LOOP;
        DELETE FROM public.users WHERE username LIKE 'rtc_b2_owner_%' OR email ILIKE 'rtc_b2_owner_%';
        DELETE FROM public.email_outbox WHERE to_address ILIKE 'rtc_b2_%';
    END $$;
    """)


def _cleanup_mailpit_messages():
    try:
        response = requests.get(f"{MAILPIT}/api/v1/messages?limit=500", timeout=15)
        response.raise_for_status()
        test_message_ids = []
        for message in response.json().get("messages", []):
            recipients = [entry.get("Address", "").lower() for entry in message.get("To", [])]
            if any(address.startswith("rtc_b2_") for address in recipients):
                test_message_ids.append(message["ID"])
        if test_message_ids:
            deleted = requests.delete(
                f"{MAILPIT}/api/v1/messages", json={"IDs": test_message_ids}, timeout=15)
            deleted.raise_for_status()
        remaining = requests.get(f"{MAILPIT}/api/v1/messages?limit=500", timeout=15)
        remaining.raise_for_status()
        assert not any(
            any(entry.get("Address", "").lower().startswith("rtc_b2_") for entry in message.get("To", []))
            for message in remaining.json().get("messages", [])
        ), "RTC B2 Mailpit messages were not fully cleaned up"
    except requests.RequestException as exc:
        raise AssertionError("Could not clean RTC B2 Mailpit messages") from exc


def _wait_verification_token():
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
    raise AssertionError("Timed out waiting for B2 signup verification email")


def _totp(secret: str, step_offset: int = 0) -> str:
    key = base64.b32decode(secret, casefold=True)
    step = int(time.time() // 30) + step_offset
    digest = hmac.new(key, struct.pack(">Q", step), hashlib.sha1).digest()
    offset = digest[-1] & 0x0F
    binary = struct.unpack(">I", digest[offset:offset + 4])[0] & 0x7FFFFFFF
    return f"{binary % 1_000_000:06d}"


def _login(identifier: str, password: str) -> dict:
    response = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": identifier, "password": password},
        headers=XHR, timeout=30,
    )
    assert response.status_code == 200, f"login failed: {response.status_code} {response.text[:200]}"
    return response.json()


def _auth_headers(token: str) -> dict:
    return {"Authorization": f"Bearer {token}", **XHR}


def test_b2_plans_notifications_audit_and_two_factor():
    _cleanup()
    try:
        signup = requests.post(
            f"{BACKEND}/auth/signup",
            json={"institutionName": INSTITUTION, "adminName": "RTC B2 Admin",
                  "email": EMAIL, "password": PASSWORD},
            headers=XHR, timeout=30,
        )
        assert signup.status_code == 201
        verify = requests.post(f"{BACKEND}/auth/verify-email",
                               json={"token": _wait_verification_token()}, headers=XHR, timeout=30)
        assert verify.status_code == 200

        admin = _login(EMAIL, PASSWORD)
        admin_headers = _auth_headers(admin["token"])
        me = requests.get(f"{BACKEND}/auth/me", headers=admin_headers, timeout=30)
        assert me.status_code == 200
        tenant_id = me.json()["tenant"]["id"]

        catalog_response = requests.get(f"{BACKEND}/public/plans", timeout=30)
        assert catalog_response.status_code == 200
        catalog = catalog_response.json()
        assert catalog["plans"]["essential"]["prices"] == {"monthly": 1999, "yearly": 21599}
        assert "FT11" not in catalog["plans"]["essential"]["features"]

        current = requests.get(f"{BACKEND}/admin/plan", headers=admin_headers, timeout=30)
        assert current.status_code == 200
        assert current.json()["plan"]["key"] == "essential"
        assert current.json()["usage"]["students"] == 0

        preferences = requests.get(f"{BACKEND}/admin/notification-preferences",
                                   headers=admin_headers, timeout=30)
        assert preferences.status_code == 200
        saved = requests.put(
            f"{BACKEND}/admin/notification-preferences",
            json={"lowAttendanceThreshold": 82.5, "emailEnabled": True,
                  "smsEnabled": True, "whatsappEnabled": False},
            headers=admin_headers, timeout=30,
        )
        assert saved.status_code == 200
        assert saved.json()["lowAttendanceThreshold"] == 82.5
        assert saved.json()["stubChannels"]["sms"]

        owner_insert = f"""
        INSERT INTO public.users
            (username, password, full_name, email, role, enabled, must_change_password,
             tenant_id, email_verified, created_at)
        SELECT '{OWNER}', password, 'RTC B2 Owner', '{OWNER_EMAIL}', 'PLATFORM_OWNER',
               true, false, NULL, true, now()
        FROM public.users WHERE username = 'teacher'
        """
        _psql(owner_insert)
        owner = _login(OWNER, "teacher123")
        owner_headers = _auth_headers(owner["token"])
        owner_profile = requests.get(f"{BACKEND}/auth/me", headers=owner_headers, timeout=30)
        assert owner_profile.status_code == 200 and owner_profile.json()["role"] == "PLATFORM_OWNER"
        cookie_only = requests.put(
            f"{BACKEND}/owner/tenants/{tenant_id}/plan",
            json={"planKey": "advanced", "status": "ACTIVE"},
            headers={"Cookie": f"cs_access={owner['token']}", **XHR}, timeout=30,
        )
        assert cookie_only.status_code == 403
        changed = requests.put(
            f"{BACKEND}/owner/tenants/{tenant_id}/plan",
            json={"planKey": "pro", "status": "ACTIVE", "reason": "RTC B2 plan test"},
            headers=owner_headers, timeout=30,
        )
        assert changed.status_code == 200, changed.text[:250]
        assert changed.json()["paymentTaken"] is False
        assert requests.put(
            f"{BACKEND}/owner/tenants/999999999/plan",
            json={"planKey": "advanced", "status": "ACTIVE"},
            headers=owner_headers, timeout=30,
        ).status_code == 404
        assert requests.get(f"{BACKEND}/owner/tenants/{tenant_id}/plan",
                            headers=admin_headers, timeout=30).status_code == 403

        upgraded = requests.get(f"{BACKEND}/admin/plan", headers=admin_headers, timeout=30).json()
        assert upgraded["plan"]["key"] == "pro"
        audit = requests.get(f"{BACKEND}/admin/audit-log?action=PLAN_CHANGED",
                             headers=admin_headers, timeout=30)
        assert audit.status_code == 200
        assert any(row["action"] == "PLAN_CHANGED" for row in audit.json()["content"])

        enrollment = requests.post(f"{BACKEND}/auth/2fa/enroll", headers=admin_headers, timeout=30)
        assert enrollment.status_code == 200
        secret = enrollment.json()["secret"]
        user_id = me.json()["id"]
        ciphertext = _psql(
            f"SELECT encode(secret_ciphertext, 'base64') FROM public.user_totp WHERE user_id = {user_id}"
        )
        assert secret not in ciphertext

        confirmed = requests.post(
            f"{BACKEND}/auth/2fa/confirm", json={"code": _totp(secret)},
            headers=admin_headers, timeout=30,
        )
        assert confirmed.status_code == 200, confirmed.text[:250]
        recovery_codes = confirmed.json()["recoveryCodes"]
        assert len(recovery_codes) == 10
        stored_hashes = _psql(
            f"SELECT string_agg(token_hash, ',') FROM public.totp_recovery_codes WHERE user_id = {user_id}"
        )
        assert recovery_codes[0].replace("-", "") not in stored_hashes

        advanced = requests.put(
            f"{BACKEND}/owner/tenants/{tenant_id}/plan",
            json={"planKey": "advanced", "status": "ACTIVE", "reason": "RTC B2 2FA policy test"},
            headers=owner_headers, timeout=30,
        )
        assert advanced.status_code == 200, advanced.text[:250]

        policy = requests.put(
            f"{BACKEND}/admin/security/2fa-requirement", json={"required": True},
            headers=admin_headers, timeout=30,
        )
        assert policy.status_code == 200 and policy.json()["required"] is True
        assert requests.post(
            f"{BACKEND}/auth/2fa/disable",
            json={"password": PASSWORD, "code": recovery_codes[9]},
            headers=admin_headers, timeout=30,
        ).status_code == 409

        challenge = _login(EMAIL, PASSWORD)
        assert challenge["status"] == "2FA_REQUIRED"
        assert "token" not in challenge
        verified = requests.post(
            f"{BACKEND}/auth/2fa/verify",
            json={"challengeToken": challenge["challengeToken"], "code": _totp(secret, 1)},
            headers=XHR, timeout=30,
        )
        assert verified.status_code == 200
        replay = requests.post(
            f"{BACKEND}/auth/2fa/verify",
            json={"challengeToken": challenge["challengeToken"], "code": _totp(secret, 1)},
            headers=XHR, timeout=30,
        )
        assert replay.status_code == 401

        recovery_challenge = _login(EMAIL, PASSWORD)
        recovery_login = requests.post(
            f"{BACKEND}/auth/2fa/verify",
            json={"challengeToken": recovery_challenge["challengeToken"], "code": recovery_codes[0]},
            headers=XHR, timeout=30,
        )
        assert recovery_login.status_code == 200
        assert requests.get(f"{BACKEND}/admin/audit-log?action=TOTP_ENROLLED",
                            headers=_auth_headers(recovery_login.json()["token"]),
                            timeout=30).status_code == 200
    finally:
        _cleanup_mailpit_messages()
        _cleanup()
