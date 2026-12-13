"""Live B4 coverage for linked portals, webhook signing/retries and external API keys."""

import hashlib
import hmac
import json
import os
import re
import subprocess
import threading
import time
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import requests

BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")
MAILPIT = os.getenv("CLASSSIGHT_MAILPIT_URL", "http://localhost:8025")
REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
RUN = uuid.uuid4().hex[:8]
PREFIX = f"rtc_b4_{RUN}"
TOKEN_RE = re.compile(r"[?&]token=([A-Za-z0-9_-]{20,})")
XHR = {"X-Requested-With": "XMLHttpRequest"}
PASSWORD = "Rtc!B4Portal-2026"


def _psql(sql: str) -> str:
    proc = subprocess.run(
        ["docker", "compose", "exec", "-T", "postgres", "psql", "-U", "classsight", "-d", "classsight",
         "-t", "-A", "-v", "ON_ERROR_STOP=1", "-c", sql],
        capture_output=True, text=True, check=True, cwd=REPO_ROOT,
    )
    return proc.stdout.strip()


def _cleanup():
    _psql(f"""
    DELETE FROM public.email_outbox WHERE to_address ILIKE '{PREFIX}%';
    DELETE FROM public.auth_events WHERE username_attempted ILIKE '{PREFIX}%';
    DELETE FROM public.students WHERE tenant_id IN
        (SELECT id FROM public.tenants WHERE name LIKE 'RTC_B4_{RUN}%');
    DELETE FROM public.class_sections WHERE tenant_id IN
        (SELECT id FROM public.tenants WHERE name LIKE 'RTC_B4_{RUN}%');
    DELETE FROM public.users WHERE username ILIKE '{PREFIX}%' OR email ILIKE '{PREFIX}%';
    DELETE FROM public.tenants WHERE name LIKE 'RTC_B4_{RUN}%';
    """)
    try:
        messages = requests.get(f"{MAILPIT}/api/v1/messages?limit=500", timeout=10).json().get("messages", [])
        ids = [message["ID"] for message in messages
               if any(item.get("Address", "").lower().startswith(PREFIX) for item in message.get("To", []))]
        if ids:
            requests.delete(f"{MAILPIT}/api/v1/messages", json={"IDs": ids}, timeout=10).raise_for_status()
    except requests.RequestException:
        pass


def _login(username: str, password: str = "teacher123") -> dict:
    response = requests.post(
        f"{BACKEND}/auth/login", json={"usernameOrEmail": username, "password": password},
        headers=XHR, timeout=30,
    )
    assert response.status_code == 200, response.text[:300]
    return {"token": response.json()["token"], "headers": {"Authorization": f"Bearer {response.json()['token']}", **XHR}}


def _wait_invite_token(email: str, timeout: int = 90) -> str:
    deadline = time.time() + timeout
    while time.time() < deadline:
        response = requests.get(f"{MAILPIT}/api/v1/messages?limit=300", timeout=15)
        response.raise_for_status()
        for message in response.json().get("messages", []):
            recipients = [item.get("Address", "").lower() for item in message.get("To", [])]
            if email.lower() not in recipients:
                continue
            detail = requests.get(f"{MAILPIT}/api/v1/message/{message['ID']}", timeout=15)
            detail.raise_for_status()
            body = (detail.json().get("Text") or "") + "\n" + (detail.json().get("HTML") or "")
            match = TOKEN_RE.search(body)
            if match:
                return match.group(1)
        time.sleep(2)
    raise AssertionError("Timed out waiting for the parent invitation email")


def _fixtures():
    sql = f"""
    DO $$
    DECLARE
        pwd TEXT;
        ta BIGINT;
        tb BIGINT;
        sec_a BIGINT;
        sec_b BIGINT;
        admin_a BIGINT;
        student_user_a BIGINT;
        unlinked_user_a BIGINT;
        student_a BIGINT;
        student_claim BIGINT;
        student_user_b BIGINT;
        student_b BIGINT;
        parent_b BIGINT;
    BEGIN
        SELECT password INTO pwd FROM public.users WHERE username = 'teacher';
        INSERT INTO public.tenants (name, slug, status, plan_key) VALUES ('RTC_B4_{RUN}', 'rtc-b4-{RUN}', 'ACTIVE', 'advanced') RETURNING id INTO ta;
        INSERT INTO public.tenants (name, slug, status, plan_key) VALUES ('RTC_B4_{RUN}_FOREIGN', 'rtc-b4-{RUN}-foreign', 'ACTIVE', 'advanced') RETURNING id INTO tb;
        INSERT INTO public.class_sections (name, academic_year, active, created_at, tenant_id)
        VALUES ('{PREFIX}_ClassA', 2026, true, now(), ta) RETURNING id INTO sec_a;
        INSERT INTO public.class_sections (name, academic_year, active, created_at, tenant_id)
        VALUES ('{PREFIX}_ClassB', 2026, true, now(), tb) RETURNING id INTO sec_b;

        INSERT INTO public.users (username, password, full_name, email, role, enabled, must_change_password,
                                  tenant_id, email_verified, created_at)
        VALUES ('{PREFIX}_admin', pwd, 'RTC B4 Admin', '{PREFIX}_admin@example.test', 'INSTITUTION_ADMIN',
                true, false, ta, true, now()) RETURNING id INTO admin_a;
        INSERT INTO public.users (username, password, full_name, email, role, enabled, must_change_password,
                                  tenant_id, email_verified, created_at)
        VALUES ('{PREFIX}_student', pwd, 'RTC B4 Student', '{PREFIX}_student@example.test', 'STUDENT',
                true, false, ta, true, now()) RETURNING id INTO student_user_a;
        INSERT INTO public.users (username, password, full_name, email, role, enabled, must_change_password,
                                  tenant_id, email_verified, created_at)
        VALUES ('{PREFIX}_unlinked', pwd, 'RTC B4 Unlinked', '{PREFIX}_unlinked@example.test', 'STUDENT',
                true, false, ta, true, now()) RETURNING id INTO unlinked_user_a;
        INSERT INTO public.students (roll_number, first_name, last_name, email, active, consent_given,
                                     guardian_consent_recorded, class_section_id, tenant_id, created_at, user_id)
        VALUES ('{PREFIX}_ROLL1', 'RTC', 'Student One', '{PREFIX}_student@example.test', true, false,
                false, sec_a, ta, now(), student_user_a) RETURNING id INTO student_a;
        INSERT INTO public.students (roll_number, first_name, last_name, email, active, consent_given,
                                     guardian_consent_recorded, class_section_id, tenant_id, created_at)
        VALUES ('{PREFIX}_ROLL2', 'RTC', 'Student Two', '{PREFIX}_unlinked@example.test', true, false,
                false, sec_a, ta, now()) RETURNING id INTO student_claim;
        INSERT INTO public.users (username, password, full_name, email, role, enabled, must_change_password,
                                  tenant_id, email_verified, created_at)
        VALUES ('{PREFIX}_foreign_student', pwd, 'RTC Foreign Student', '{PREFIX}_foreign_student@example.test',
                'STUDENT', true, false, tb, true, now()) RETURNING id INTO student_user_b;
        INSERT INTO public.students (roll_number, first_name, last_name, email, active, consent_given,
                                     guardian_consent_recorded, class_section_id, tenant_id, created_at, user_id)
        VALUES ('{PREFIX}_FOREIGN', 'RTC', 'Foreign Student', '{PREFIX}_foreign_student@example.test', true,
                false, false, sec_b, tb, now(), student_user_b) RETURNING id INTO student_b;
        INSERT INTO public.users (username, password, full_name, email, role, enabled, must_change_password,
                                  tenant_id, email_verified, created_at)
        VALUES ('{PREFIX}_foreign_parent', pwd, 'RTC Foreign Parent', '{PREFIX}_foreign_parent@example.test',
                'PARENT', true, false, tb, true, now()) RETURNING id INTO parent_b;
        INSERT INTO public.portal_claim_requests (tenant_id, user_id, student_id)
        VALUES (tb, student_user_b, student_b);
    END $$;
    SELECT
      (SELECT id FROM public.tenants WHERE slug = 'rtc-b4-{RUN}') || '|' ||
      (SELECT id FROM public.tenants WHERE slug = 'rtc-b4-{RUN}-foreign') || '|' ||
      (SELECT id FROM public.students WHERE roll_number = '{PREFIX}_ROLL1') || '|' ||
      (SELECT id FROM public.students WHERE roll_number = '{PREFIX}_ROLL2') || '|' ||
      (SELECT id FROM public.students WHERE roll_number = '{PREFIX}_FOREIGN') || '|' ||
      (SELECT id FROM public.users WHERE username = '{PREFIX}_foreign_parent') || '|' ||
      (SELECT id FROM public.portal_claim_requests WHERE tenant_id = (SELECT id FROM public.tenants WHERE slug = 'rtc-b4-{RUN}-foreign'));
    """
    parts = _psql(sql).splitlines()[-1].split("|")
    return {
        "tenant": int(parts[0]), "foreign_tenant": int(parts[1]), "student": int(parts[2]),
        "claim_student": int(parts[3]), "foreign_student": int(parts[4]),
        "foreign_parent": int(parts[5]), "foreign_claim": int(parts[6]),
        "slug": f"rtc-b4-{RUN}", "student_username": f"{PREFIX}_student",
        "unlinked_username": f"{PREFIX}_unlinked",
    }


def test_b4_portal_guardians_webhooks_and_external_api():
    _cleanup()
    try:
        fixture = _fixtures()
    except Exception:
        _cleanup()
        raise
    receiver_state = {"count": 0, "valid": False, "lock": threading.Lock()}

    class Receiver(BaseHTTPRequestHandler):
        def do_POST(self):
            body = self.rfile.read(int(self.headers.get("Content-Length", "0")))
            signature = self.headers.get("X-ClassSight-Signature", "")
            timestamp = self.headers.get("X-ClassSight-Timestamp", "")
            with receiver_state["lock"]:
                receiver_state["count"] += 1
                expected = hmac.new(
                    self.server.secret.encode(),
                    (timestamp + ".").encode() + body,
                    hashlib.sha256,
                ).hexdigest()
                receiver_state["valid"] = signature == f"t={timestamp},v1={expected}"
                attempt = receiver_state["count"]
            self.send_response(503 if attempt == 1 else 204)
            self.end_headers()

        def log_message(self, *_):
            return

    receiver = ThreadingHTTPServer(("0.0.0.0", 0), Receiver)
    receiver_thread = threading.Thread(target=receiver.serve_forever, daemon=True)
    receiver_thread.start()
    try:
        admin = _login(f"{PREFIX}_admin")
        student = _login(fixture["student_username"])
        unlinked = _login(fixture["unlinked_username"])

        own = requests.get(f"{BACKEND}/portal/student/profile", headers=student["headers"], timeout=20)
        assert own.status_code == 200 and own.json()["id"] == fixture["student"]
        forged_roll = requests.get(
            f"{BACKEND}/student/profile?rollNumber={PREFIX}_ROLL2", headers=student["headers"], timeout=20)
        assert forged_roll.status_code == 200 and forged_roll.json()["id"] == fixture["student"]

        claim = requests.post(
            f"{BACKEND}/portal/claims",
            json={"institutionSlug": fixture["slug"], "rollNumber": f"{PREFIX}_ROLL2"},
            headers=unlinked["headers"], timeout=20,
        )
        assert claim.status_code == 201 and claim.json()["status"] == "PENDING", claim.text[:300]
        claim_rows = requests.get(f"{BACKEND}/admin/portal-claims", headers=admin["headers"], timeout=20)
        assert claim_rows.status_code == 200
        assert any(row["id"] == claim.json()["id"] for row in claim_rows.json())
        approved = requests.post(
            f"{BACKEND}/admin/portal-claims/{claim.json()['id']}/approve", headers=admin["headers"], timeout=20)
        assert approved.status_code == 200, approved.text[:250]
        linked_profile = requests.get(f"{BACKEND}/portal/student/profile", headers=unlinked["headers"], timeout=20)
        assert linked_profile.status_code == 200 and linked_profile.json()["id"] == fixture["claim_student"]

        parent_email = f"{PREFIX}_parent@example.test"
        invite = requests.post(
            f"{BACKEND}/admin/invites",
            json={"email": parent_email, "role": "PARENT", "studentId": fixture["student"], "relation": "mother"},
            headers=admin["headers"], timeout=20,
        )
        assert invite.status_code == 201, invite.text[:300]
        token = _wait_invite_token(parent_email)
        accepted = requests.post(
            f"{BACKEND}/auth/accept-invite",
            json={"token": token, "name": "RTC B4 Parent", "username": f"{PREFIX}_parent",
                  "password": PASSWORD},
            headers=XHR, timeout=20,
        )
        assert accepted.status_code == 201, accepted.text[:300]
        parent = _login(accepted.json()["username"], PASSWORD)
        children = requests.get(f"{BACKEND}/portal/parent/students", headers=parent["headers"], timeout=20)
        assert children.status_code == 200
        assert [row["studentId"] for row in children.json()] == [fixture["student"]]
        assert requests.get(
            f"{BACKEND}/portal/parent/students/{fixture['claim_student']}/summary",
            headers=parent["headers"], timeout=20).status_code == 404
        assert requests.get(
            f"{BACKEND}/portal/parent/students/{fixture['foreign_student']}/summary",
            headers=parent["headers"], timeout=20).status_code == 404
        assert requests.post(
            f"{BACKEND}/admin/guardian-links",
            json={"parentUserId": fixture["foreign_parent"], "studentId": fixture["student"], "relation": "guardian"},
            headers=admin["headers"], timeout=20).status_code == 404
        assert requests.post(
            f"{BACKEND}/admin/portal-claims/{fixture['foreign_claim']}/approve",
            headers=admin["headers"], timeout=20).status_code == 404

        api_key_response = requests.post(
            f"{BACKEND}/admin/api-keys",
            json={"name": "RTC B4 students read", "scopes": ["read:students"]},
            headers=admin["headers"], timeout=20,
        )
        assert api_key_response.status_code == 201, api_key_response.text[:250]
        api_key = api_key_response.json()["key"]
        external_headers = {"X-API-Key": api_key}
        external_students = requests.get(
            f"{BACKEND}/api/v1/external/students?page=0&size=50",
            headers=external_headers, timeout=20,
        )
        assert external_students.status_code == 200
        assert any(row["id"] == fixture["student"] for row in external_students.json()["content"])
        assert not any(row["id"] == fixture["foreign_student"] for row in external_students.json()["content"])
        assert requests.get(
            f"{BACKEND}/api/v1/external/attendance", headers=external_headers, timeout=20).status_code == 403
        api_key_id = api_key_response.json()["id"]
        assert requests.delete(
            f"{BACKEND}/admin/api-keys/{api_key_id}", headers=admin["headers"], timeout=20).status_code == 204
        assert requests.get(
            f"{BACKEND}/api/v1/external/students", headers=external_headers, timeout=20).status_code == 401

        receiver.secret = "pending"
        receiver_url = f"http://host.docker.internal:{receiver.server_port}/webhook"
        webhook = requests.post(
            f"{BACKEND}/admin/webhooks",
            json={"name": "RTC receiver", "url": receiver_url, "events": ["attendance.finalized"]},
            headers=admin["headers"], timeout=20,
        )
        assert webhook.status_code == 201, webhook.text[:300]
        receiver.secret = webhook.json()["secret"]
        ping = requests.post(
            f"{BACKEND}/admin/webhooks/{webhook.json()['id']}/ping",
            headers=admin["headers"], timeout=20,
        )
        assert ping.status_code == 202
        deadline = time.time() + 40
        delivery = None
        while time.time() < deadline:
            logs = requests.get(
                f"{BACKEND}/admin/webhooks/{webhook.json()['id']}/deliveries",
                headers=admin["headers"], timeout=15,
            )
            assert logs.status_code == 200
            delivery = next((row for row in logs.json() if row["id"] == ping.json()["deliveryId"]), None)
            if delivery and delivery["status"] == "RETRY":
                break
            time.sleep(1)
        assert delivery and delivery["status"] == "RETRY" and delivery["attempts"] == 1
        assert receiver_state["valid"] and receiver_state["count"] == 1
        _psql(f"UPDATE public.webhook_deliveries SET next_retry_at = now() - interval '1 second' WHERE id = {ping.json()['deliveryId']}")
        deadline = time.time() + 30
        while time.time() < deadline:
            logs = requests.get(
                f"{BACKEND}/admin/webhooks/{webhook.json()['id']}/deliveries",
                headers=admin["headers"], timeout=15,
            )
            delivery = next((row for row in logs.json() if row["id"] == ping.json()["deliveryId"]), None)
            if delivery and delivery["status"] == "DELIVERED":
                break
            time.sleep(1)
        assert delivery and delivery["status"] == "DELIVERED" and delivery["attempts"] == 2
        assert receiver_state["valid"] and receiver_state["count"] == 2
    finally:
        receiver.shutdown()
        receiver.server_close()
        _cleanup()
