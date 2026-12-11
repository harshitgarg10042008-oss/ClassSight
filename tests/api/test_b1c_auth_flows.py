"""
Stage B1c live API tests: signup > email verification > login in a NEW tenant,
unverified-login generic 401, indistinguishable duplicate signup, forgot/reset
password flow, generic token failures, admin invite > accept > login, HOD invite
restrictions, join-request approve/reject, foreign-tenant 404s, 429 rate limit,
and SMTP-down outbox resilience.

Rate-limit budget (all tests share 127.0.0.1; buckets are in-memory):
  signup 5/hour IP + 3/hour email   -> we use 4 signups (main, duplicate, expired-token, smtp-down)
  forgot-password 5/hour IP + 3/hour email -> we use 6 calls (2 legit + hammer to 429)
  resend-verification 10/hour IP + 3/hour email -> we use 2
  join-request 10/hour IP + 5/hour email -> we use 4
  login 60/hour IP + 10/hour per user -> we stay well under

NOTE: the orchestrator restarts the backend between the two required runs, which
resets the in-memory Bucket4j buckets. This module is designed to fit inside one
run's budget; run 2 after a backend restart behaves identically.

All created data uses the rtc_/RTC_ prefixes and is removed in the module
fixture's finally block (psql + Mailpit message purge).
"""

import hashlib
import os
import re
import subprocess
import time
import uuid

import pytest
import requests

BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")
MAILPIT = os.getenv("CLASSSIGHT_MAILPIT_URL", "http://localhost:8025")
REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
XRW = {"X-Requested-With": "XMLHttpRequest"}

RUN = uuid.uuid4().hex[:6]

ADMIN_EMAIL = f"rtc_{RUN}_admin@example.test"
INVITED_EMAIL = f"rtc_{RUN}_invited@example.test"
HOD_EMAIL = f"rtc_{RUN}_hod@example.test"
HOD_TEACHER_EMAIL = f"rtc_{RUN}_hod_teacher@example.test"
JOIN1_EMAIL = f"rtc_{RUN}_join1@example.test"
JOIN2_EMAIL = f"rtc_{RUN}_join2@example.test"
RTC_JOIN_EMAIL = f"rtc_{RUN}_selfjoin@example.test"
SMTP_EMAIL = f"rtc_{RUN}_smtp@example.test"
GHOST_EMAIL = f"rtc_{RUN}_ghost@example.test"

INSTITUTION = "RTC_B1c_Inst"
ADMIN_NAME = "RTC B1c Admin"
SIGNUP_PASSWORD = "Rtc!B1cAdmin-2026"
NEW_PASSWORD = "Rtc!B1cReset-2027"
INVITE_PASSWORD = "Rtc!InvitePass-2026"
JOIN_PASSWORD = "Rtc!JoinPass-2026"
HOD_USERNAME = "RTC_HOD_B1c"

TOKEN_RE = re.compile(r"[?&]token=([A-Za-z0-9_\-]{20,})")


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
            DELETE FROM public.email_outbox WHERE tenant_id = tid;
            DELETE FROM public.email_verification_tokens WHERE tenant_id = tid;
            DELETE FROM public.password_reset_tokens WHERE tenant_id = tid;
            DELETE FROM public.invites WHERE tenant_id = tid;
            DELETE FROM public.join_requests WHERE tenant_id = tid;
            DELETE FROM public.auth_events WHERE tenant_id = tid;
            DELETE FROM public.refresh_tokens WHERE tenant_id = tid;
        END LOOP;
        -- Rows living in NON-RTC tenants (demo) created by this suite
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


def _rtc_leftover_count() -> int:
    out = _psql("""
    SELECT
      (SELECT count(*) FROM public.tenants WHERE name LIKE 'RTC_%') +
      (SELECT count(*) FROM public.users WHERE email ILIKE 'rtc_%' OR username ILIKE 'rtc_%') +
      (SELECT count(*) FROM public.invites WHERE email ILIKE 'rtc_%') +
      (SELECT count(*) FROM public.join_requests WHERE email ILIKE 'rtc_%') +
      (SELECT count(*) FROM public.email_outbox WHERE to_address ILIKE 'rtc_%');
    """)
    return int(out.splitlines()[-1].strip())


def _mailpit_get(path: str):
    return requests.get(f"{MAILPIT}{path}", timeout=15)


def _mailpit_messages() -> list:
    resp = _mailpit_get("/api/v1/messages?limit=200")
    resp.raise_for_status()
    return resp.json().get("messages", [])


def _mailpit_body(message_id: str) -> str:
    resp = _mailpit_get(f"/api/v1/message/{message_id}")
    resp.raise_for_status()
    data = resp.json()
    return (data.get("Text") or "") + "\n" + (data.get("HTML") or "")


def _wait_email(env, to_addr: str, subject_part: str, timeout: int = 90) -> dict:
    """Poll Mailpit until an email to `to_addr` whose subject contains
    `subject_part` arrives that we have not seen before."""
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
                return {"id": mid, "subject": msg.get("Subject"), "created": msg.get("Created")}
        time.sleep(3)
    raise AssertionError(f"Timed out waiting for Mailpit email to {to_addr} subject~{subject_part!r}")


def _extract_token(body: str) -> str:
    match = TOKEN_RE.search(body)
    assert match, f"No token= found in email body: {body[:400]}"
    return match.group(1)


def _login(identifier: str, password: str):
    return requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": identifier, "password": password},
        timeout=30,
    )


def _auth(identifier: str, password: str) -> dict:
    resp = _login(identifier, password)
    assert resp.status_code == 200, f"login failed for {identifier}: {resp.status_code} {resp.text[:200]}"
    data = resp.json()
    return {
        "token": data["token"],
        "headers": {"Authorization": f"Bearer {data['token']}"},
        "cookies": {"cs_access": resp.cookies.get("cs_access"),
                    "cs_refresh": resp.cookies.get("cs_refresh")},
        "user": data,
    }


def _signup_payload(email: str = ADMIN_EMAIL, institution: str = INSTITUTION,
                    name: str = ADMIN_NAME, password: str = SIGNUP_PASSWORD) -> dict:
    return {
        "institutionName": institution,
        "adminName": name,
        "email": email,
        "password": password,
    }


@pytest.fixture(scope="module")
def b1c_env():
    # Best-effort pre-clean in case a previous run crashed mid-flight.
    _cleanup_rtc()
    env = {"run": RUN}
    try:
        yield env
    finally:
        # Always leave Mailpit running even if the SMTP test failed midway.
        subprocess.run(["docker", "compose", "start", "mailpit"],
                       capture_output=True, text=True, cwd=REPO_ROOT, timeout=60)
        try:
            requests.delete(f"{MAILPIT}/api/v1/messages", timeout=15)
        except Exception:
            pass
        _cleanup_rtc()
        leftover = _rtc_leftover_count()
        assert leftover == 0, f"RTC_ cleanup failed: {leftover} rows left"


def test_01_signup_unverified_login_and_verify(b1c_env):
    # 1) Signup -> always 201 generic body.
    resp = requests.post(f"{BACKEND}/auth/signup", json=_signup_payload(), timeout=30)
    assert resp.status_code == 201, resp.text
    assert resp.json() == {"status": "accepted"}
    b1c_env["signup_body"] = resp.json()

    # 2) Login before verification -> generic 401, identical to a wrong password.
    good = _login(ADMIN_EMAIL, SIGNUP_PASSWORD)
    bad = _login(ADMIN_EMAIL, "Rtc!WrongPass-000")
    assert good.status_code == 401
    assert bad.status_code == 401
    assert good.text == bad.text == "Invalid username or password"

    # 3) Verification email arrives; resend invalidates the first token.
    mail1 = _wait_email(b1c_env, ADMIN_EMAIL, "Verify your ClassSight email")
    token1 = _extract_token(_mailpit_body(mail1["id"]))

    resend = requests.post(f"{BACKEND}/auth/resend-verification",
                           json={"email": ADMIN_EMAIL}, timeout=15)
    assert resend.status_code == 202

    mail2 = _wait_email(b1c_env, ADMIN_EMAIL, "Verify your ClassSight email")
    token2 = _extract_token(_mailpit_body(mail2["id"]))
    assert token2 != token1

    stale = requests.post(f"{BACKEND}/auth/verify-email", json={"token": token1}, timeout=15)
    assert stale.status_code == 400

    ok = requests.post(f"{BACKEND}/auth/verify-email", json={"token": token2}, timeout=15)
    assert ok.status_code == 200
    assert ok.json()["status"] == "verified"
    b1c_env["used_verify_token"] = token2


def test_02_duplicate_signup_indistinguishable(b1c_env):
    resp = requests.post(f"{BACKEND}/auth/signup", json=_signup_payload(), timeout=30)
    assert resp.status_code == 201
    assert resp.json() == b1c_env["signup_body"] == {"status": "accepted"}

    # No second user/tenant was created.
    users = _psql(f"SELECT count(*) FROM public.users WHERE email = '{ADMIN_EMAIL}';")
    assert users.splitlines()[-1].strip() == "1"
    tenants = _psql(f"SELECT count(*) FROM public.tenants WHERE name = '{INSTITUTION}';")
    assert tenants.splitlines()[-1].strip() == "1"

    # The existing address gets an "account exists" notice instead.
    mail = _wait_email(b1c_env, ADMIN_EMAIL, "ClassSight account notice")
    assert mail["id"]


def test_03_login_me_and_new_tenant_sees_no_demo_data(b1c_env):
    session = _auth(ADMIN_EMAIL, SIGNUP_PASSWORD)
    b1c_env["rtc_admin"] = session

    me = requests.get(f"{BACKEND}/auth/me", headers=session["headers"], timeout=15)
    assert me.status_code == 200
    body = me.json()
    assert body["role"] == "INSTITUTION_ADMIN"
    assert body["email"] == ADMIN_EMAIL
    assert body["tenant"]["name"] == INSTITUTION
    assert body["tenant"]["slug"] != "demo"
    assert body["tenant"]["slug"].startswith("rtc")
    b1c_env["rtc_slug"] = body["tenant"]["slug"]

    # The brand-new tenant must see none of Demo Institution's data.
    rooms = requests.get(f"{BACKEND}/admin/rooms", headers=session["headers"], timeout=15)
    assert rooms.status_code == 200
    assert rooms.json() == []
    students = requests.get(f"{BACKEND}/admin/students", headers=session["headers"], timeout=15)
    assert students.status_code == 200
    assert students.json() == []


def test_04_invalid_verify_tokens_all_generic(b1c_env):
    responses = []

    used = requests.post(f"{BACKEND}/auth/verify-email",
                         json={"token": b1c_env["used_verify_token"]}, timeout=15)
    responses.append((used.status_code, used.json()))

    garbage = requests.post(f"{BACKEND}/auth/verify-email",
                            json={"token": "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"}, timeout=15)
    responses.append((garbage.status_code, garbage.json()))

    # Genuinely expired token: a fresh signup stays unverified, so its
    # verification token can be aged in the DB before being presented.
    exp_email = f"rtc_{RUN}_exp@example.test"
    signup = requests.post(f"{BACKEND}/auth/signup",
                           json=_signup_payload(email=exp_email,
                                                institution="RTC_B1c_Exp",
                                                name="RTC Exp Admin",
                                                password=SIGNUP_PASSWORD),
                           timeout=30)
    assert signup.status_code == 201
    mail3 = _wait_email(b1c_env, exp_email, "Verify your ClassSight email")
    token3 = _extract_token(_mailpit_body(mail3["id"]))
    digest = hashlib.sha256(token3.encode("utf-8")).hexdigest()
    _psql(f"UPDATE public.email_verification_tokens SET expires_at = now() - interval '1 hour' "
          f"WHERE token_hash = '{digest}';")
    expired = requests.post(f"{BACKEND}/auth/verify-email", json={"token": token3}, timeout=15)
    responses.append((expired.status_code, expired.json()))

    # Used, garbage and expired tokens are indistinguishable.
    assert responses[0] == responses[1] == responses[2]
    assert responses[0][0] == 400
    assert responses[0][1]["code"] == "INVALID_TOKEN"


def test_05_forgot_password_enumeration_safe(b1c_env):
    known = requests.post(f"{BACKEND}/auth/forgot-password",
                          json={"email": ADMIN_EMAIL}, timeout=15)
    unknown = requests.post(f"{BACKEND}/auth/forgot-password",
                            json={"email": GHOST_EMAIL}, timeout=15)
    assert known.status_code == 202
    assert unknown.status_code == 202
    assert known.json() == unknown.json() == {"status": "accepted"}


def test_06_password_reset_flow(b1c_env):
    # Fresh session so we hold a refresh cookie that must die on reset.
    old_session = _auth(ADMIN_EMAIL, SIGNUP_PASSWORD)
    old_refresh = old_session["cookies"]["cs_refresh"]
    assert old_refresh

    mail = _wait_email(b1c_env, ADMIN_EMAIL, "Reset your ClassSight password")
    reset_token = _extract_token(_mailpit_body(mail["id"]))

    reset = requests.post(f"{BACKEND}/auth/reset-password",
                          json={"token": reset_token, "newPassword": NEW_PASSWORD}, timeout=15)
    assert reset.status_code == 200
    assert reset.json()["status"] == "updated"

    # Old password stops working, new password works.
    assert _login(ADMIN_EMAIL, SIGNUP_PASSWORD).status_code == 401
    assert _login(ADMIN_EMAIL, NEW_PASSWORD).status_code == 200

    # Every refresh-token family was revoked.
    refresh = requests.post(f"{BACKEND}/auth/refresh",
                            cookies={"cs_refresh": old_refresh},
                            headers=XRW, timeout=15)
    assert refresh.status_code == 401

    # Reset token is single-use; garbage gives the identical generic failure.
    reused = requests.post(f"{BACKEND}/auth/reset-password",
                           json={"token": reset_token, "newPassword": NEW_PASSWORD}, timeout=15)
    garbage = requests.post(f"{BACKEND}/auth/reset-password",
                            json={"token": "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB",
                                  "newPassword": NEW_PASSWORD}, timeout=15)
    assert (reused.status_code, reused.json()) == (garbage.status_code, garbage.json())
    assert reused.status_code == 400

    # Access tokens issued before the reset are still valid JWTs; refresh the
    # stored admin session so later tests use a live token regardless.
    b1c_env["rtc_admin"] = _auth(ADMIN_EMAIL, NEW_PASSWORD)


def test_07_forgot_password_rate_limit_429(b1c_env):
    """Hammer /auth/forgot-password past the per-IP capacity (5/hour).
    Two legitimate calls already happened in test_05, so the 6th call overall
    must be rejected with 429 + Retry-After."""
    statuses = []
    retry_after = None
    for i in range(8):
        resp = requests.post(f"{BACKEND}/auth/forgot-password",
                             json={"email": f"rtc_{RUN}_rl{i}@example.test"}, timeout=15)
        statuses.append(resp.status_code)
        if resp.status_code == 429:
            retry_after = resp.headers.get("Retry-After")
            break
    assert 429 in statuses, f"expected 429, got {statuses}"
    assert all(s == 202 for s in statuses[:-1]), statuses
    assert retry_after is not None and int(retry_after) >= 1


def test_08_admin_invite_teacher_accept_login(b1c_env):
    demo_admin = _auth("admin", "admin123")
    b1c_env["demo_admin"] = demo_admin

    created = requests.post(f"{BACKEND}/admin/invites",
                            headers=demo_admin["headers"],
                            json={"email": INVITED_EMAIL, "role": "TEACHER"}, timeout=15)
    assert created.status_code == 201, created.text
    invite = created.json()
    assert invite["role"] == "TEACHER"
    assert invite["status"] == "PENDING"
    demo_invite_id = invite["id"]
    b1c_env["demo_invite_id"] = demo_invite_id

    listing = requests.get(f"{BACKEND}/admin/invites", headers=demo_admin["headers"], timeout=15)
    assert listing.status_code == 200
    assert any(i["id"] == demo_invite_id for i in listing.json())

    mail = _wait_email(b1c_env, INVITED_EMAIL, "You have been invited to ClassSight")
    invite_token = _extract_token(_mailpit_body(mail["id"]))

    info = requests.get(f"{BACKEND}/auth/invite-info", params={"token": invite_token}, timeout=15)
    assert info.status_code == 200
    assert info.json()["tenantName"] == "Demo Institution"
    assert info.json()["role"] == "TEACHER"
    assert "***" in info.json()["emailMasked"]

    accepted = requests.post(f"{BACKEND}/auth/accept-invite",
                             json={"token": invite_token, "name": "RTC Invited Teacher",
                                   "username": "RTC_Invited_Teach", "password": INVITE_PASSWORD},
                             timeout=15)
    assert accepted.status_code == 201, accepted.text
    invited_username = accepted.json()["username"]

    # Token is single-use.
    again = requests.post(f"{BACKEND}/auth/accept-invite",
                          json={"token": invite_token, "name": "RTC Invited Teacher",
                                "username": "RTC_Invited_Teach", "password": INVITE_PASSWORD},
                          timeout=15)
    assert again.status_code == 400

    invited = _auth(invited_username, INVITE_PASSWORD)
    me = requests.get(f"{BACKEND}/auth/me", headers=invited["headers"], timeout=15).json()
    assert me["role"] == "TEACHER"
    assert me["tenant"]["slug"] == "demo"


def test_09_hod_cannot_invite_admin_or_hod_but_can_teacher(b1c_env):
    # No HOD is seeded; create one inside the RTC tenant reusing the admin's
    # current password hash (admin password was reset in test_06).
    _psql(f"""
    INSERT INTO public.users (username, password, full_name, email, role, enabled,
                              must_change_password, tenant_id, email_verified, created_at)
    SELECT '{HOD_USERNAME}', u.password, 'RTC HOD B1c', '{HOD_EMAIL}', 'HOD',
           true, false, u.tenant_id, true, now()
    FROM public.users u WHERE u.email = '{ADMIN_EMAIL}';
    """)

    hod = _auth(HOD_USERNAME, NEW_PASSWORD)
    b1c_env["hod"] = hod

    for forbidden_role in ("INSTITUTION_ADMIN", "HOD"):
        resp = requests.post(f"{BACKEND}/admin/invites", headers=hod["headers"],
                             json={"email": f"rtc_{RUN}_forbidden@example.test",
                                   "role": forbidden_role}, timeout=15)
        assert resp.status_code == 403, f"HOD inviting {forbidden_role}: {resp.status_code}"

    allowed = requests.post(f"{BACKEND}/admin/invites", headers=hod["headers"],
                            json={"email": HOD_TEACHER_EMAIL, "role": "TEACHER"}, timeout=15)
    assert allowed.status_code == 201, allowed.text
    rtc_invite_id = allowed.json()["id"]
    b1c_env["rtc_invite_id"] = rtc_invite_id

    # HOD sees only own-tenant invites.
    listing = requests.get(f"{BACKEND}/admin/invites", headers=hod["headers"], timeout=15)
    ids = {i["id"] for i in listing.json()}
    assert rtc_invite_id in ids
    assert b1c_env["demo_invite_id"] not in ids


def test_10_join_request_approve_and_reject(b1c_env):
    demo_admin = b1c_env["demo_admin"]["headers"]

    lookup = requests.get(f"{BACKEND}/auth/institutions/lookup", params={"slug": "demo"}, timeout=15)
    assert lookup.status_code == 200
    assert lookup.json() == {"name": "Demo Institution", "slug": "demo"}
    assert requests.get(f"{BACKEND}/auth/institutions/lookup",
                        params={"slug": "no-such-tenant-xyz"}, timeout=15).status_code == 404

    # Submit -> 202; resubmit collapses silently (still one PENDING row).
    for _ in range(2):
        sub = requests.post(f"{BACKEND}/auth/join-request",
                            json={"slug": "demo", "name": "RTC Joiner One",
                                  "email": JOIN1_EMAIL, "requestedRole": "TEACHER"}, timeout=15)
        assert sub.status_code == 202
        assert sub.json() == {"status": "received"}

    pending = requests.get(f"{BACKEND}/admin/join-requests",
                           params={"status": "PENDING"}, headers=demo_admin, timeout=15)
    assert pending.status_code == 200
    matches = [r for r in pending.json() if r["email"] == JOIN1_EMAIL]
    assert len(matches) == 1
    jr1_id = matches[0]["id"]
    b1c_env["jr1_id"] = jr1_id

    approved = requests.post(f"{BACKEND}/admin/join-requests/{jr1_id}/approve",
                             headers=demo_admin, timeout=15)
    assert approved.status_code == 200
    assert approved.json()["status"] == "APPROVED"

    # Approval emails an invite; accept it and log in inside demo tenant.
    mail = _wait_email(b1c_env, JOIN1_EMAIL, "join request was approved")
    join_token = _extract_token(_mailpit_body(mail["id"]))
    accepted = requests.post(f"{BACKEND}/auth/accept-invite",
                             json={"token": join_token, "name": "RTC Joiner One",
                                   "username": "RTC_Joiner_One", "password": JOIN_PASSWORD},
                             timeout=15)
    assert accepted.status_code == 201, accepted.text
    joiner = _auth(accepted.json()["username"], JOIN_PASSWORD)
    me = requests.get(f"{BACKEND}/auth/me", headers=joiner["headers"], timeout=15).json()
    assert me["role"] == "TEACHER"
    assert me["tenant"]["slug"] == "demo"

    # Reject path on a second request.
    sub2 = requests.post(f"{BACKEND}/auth/join-request",
                         json={"slug": "demo", "name": "RTC Joiner Two",
                               "email": JOIN2_EMAIL, "requestedRole": "STUDENT"}, timeout=15)
    assert sub2.status_code == 202
    pending2 = requests.get(f"{BACKEND}/admin/join-requests",
                            params={"status": "PENDING"}, headers=demo_admin, timeout=15).json()
    jr2 = [r for r in pending2 if r["email"] == JOIN2_EMAIL]
    assert len(jr2) == 1
    jr2_id = jr2[0]["id"]
    b1c_env["jr2_id"] = jr2_id

    rejected = requests.post(f"{BACKEND}/admin/join-requests/{jr2_id}/reject",
                             headers=demo_admin, json={"note": "RTC reject note"}, timeout=15)
    assert rejected.status_code == 200
    assert rejected.json()["status"] == "REJECTED"
    assert rejected.json()["note"] == "RTC reject note"


def test_11_foreign_tenant_invite_and_join_ids_404(b1c_env):
    rtc_admin = _auth(ADMIN_EMAIL, NEW_PASSWORD)["headers"]
    demo_admin = b1c_env["demo_admin"]["headers"]
    demo_invite_id = b1c_env["demo_invite_id"]
    rtc_invite_id = b1c_env["rtc_invite_id"]

    # Invite ids: RTC admin cannot touch the demo invite; demo admin cannot
    # touch the RTC-tenant invite. List endpoints show only own rows.
    assert requests.delete(f"{BACKEND}/admin/invites/{demo_invite_id}",
                           headers=rtc_admin, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/admin/invites/{demo_invite_id}/resend",
                         headers=rtc_admin, timeout=15).status_code == 404
    assert requests.delete(f"{BACKEND}/admin/invites/{rtc_invite_id}",
                           headers=demo_admin, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/admin/invites/{rtc_invite_id}/resend",
                         headers=demo_admin, timeout=15).status_code == 404

    rtc_invites = {i["id"] for i in
                   requests.get(f"{BACKEND}/admin/invites", headers=rtc_admin, timeout=15).json()}
    demo_invites = {i["id"] for i in
                    requests.get(f"{BACKEND}/admin/invites", headers=demo_admin, timeout=15).json()}
    assert rtc_invite_id in rtc_invites and demo_invite_id not in rtc_invites
    assert demo_invite_id in demo_invites and rtc_invite_id not in demo_invites

    # Create a join request inside the RTC tenant itself (slug from DB).
    rtc_slug = _psql("SELECT slug FROM public.tenants WHERE name = 'RTC_B1c_Inst';").splitlines()[-1].strip()
    sub = requests.post(f"{BACKEND}/auth/join-request",
                        json={"slug": rtc_slug, "name": "RTC Self Joiner",
                              "email": RTC_JOIN_EMAIL, "requestedRole": "TEACHER"}, timeout=15)
    assert sub.status_code == 202

    rtc_jr = requests.get(f"{BACKEND}/admin/join-requests", headers=rtc_admin, timeout=15).json()
    rtc_rows = [r for r in rtc_jr if r["email"] == RTC_JOIN_EMAIL]
    assert len(rtc_rows) == 1
    rtc_jr_id = rtc_rows[0]["id"]

    demo_jr = requests.get(f"{BACKEND}/admin/join-requests", headers=demo_admin, timeout=15).json()
    assert all(r["email"] != RTC_JOIN_EMAIL for r in demo_jr)
    assert all(r["id"] != rtc_jr_id for r in demo_jr)

    # Demo admin cannot decide the RTC-tenant request; RTC admin cannot decide
    # the demo-tenant requests (both directions -> 404).
    assert requests.post(f"{BACKEND}/admin/join-requests/{rtc_jr_id}/approve",
                         headers=demo_admin, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/admin/join-requests/{rtc_jr_id}/reject",
                         headers=demo_admin, json={"note": "x"}, timeout=15).status_code == 404
    for jr_id in (b1c_env["jr1_id"], b1c_env["jr2_id"]):
        assert requests.post(f"{BACKEND}/admin/join-requests/{jr_id}/approve",
                             headers=rtc_admin, timeout=15).status_code == 404
        assert requests.post(f"{BACKEND}/admin/join-requests/{jr_id}/reject",
                             headers=rtc_admin, json={"note": "x"}, timeout=15).status_code == 404

    rtc_jr_all = requests.get(f"{BACKEND}/admin/join-requests", headers=rtc_admin, timeout=15).json()
    assert all(r["email"] not in (JOIN1_EMAIL, JOIN2_EMAIL) for r in rtc_jr_all)


def test_12_smtp_outage_signup_still_201_and_outbox_drains(b1c_env):
    """Stop Mailpit, signup must still return 201 and leave a PENDING/FAILED
    outbox row; once Mailpit is back the sender drains it to SENT and the
    verification email arrives."""
    stop = subprocess.run(["docker", "compose", "stop", "mailpit"],
                          capture_output=True, text=True, cwd=REPO_ROOT, timeout=90)
    assert stop.returncode == 0, stop.stderr
    try:
        resp = requests.post(f"{BACKEND}/auth/signup",
                             json=_signup_payload(email=SMTP_EMAIL,
                                                  institution="RTC_Smtp_Inst",
                                                  name="RTC Smtp Admin",
                                                  password=SIGNUP_PASSWORD),
                             timeout=30)
        assert resp.status_code == 201, resp.text
        assert resp.json() == {"status": "accepted"}

        # Give the scheduled sender (~15s) a chance to attempt and fail once.
        time.sleep(20)
        row = _psql(
            f"SELECT status || '|' || attempts FROM public.email_outbox "
            f"WHERE to_address = '{SMTP_EMAIL}' ORDER BY id DESC LIMIT 1;")
        assert row, "no email_outbox row enqueued for SMTP-down signup"
        status, _, attempts = row.splitlines()[-1].partition("|")
        assert status in ("PENDING", "FAILED"), f"unexpected outbox status {status}"
        b1c_env["smtp_outbox_status_during_outage"] = status
    finally:
        start = subprocess.run(["docker", "compose", "start", "mailpit"],
                               capture_output=True, text=True, cwd=REPO_ROOT, timeout=90)
        assert start.returncode == 0, start.stderr

    # Wait for the outbox row to drain to SENT (backoff can push retries out).
    deadline = time.time() + 240
    sent = False
    while time.time() < deadline and not sent:
        st = _psql(
            f"SELECT status FROM public.email_outbox WHERE to_address = '{SMTP_EMAIL}' "
            f"ORDER BY id DESC LIMIT 1;").splitlines()[-1].strip()
        if st == "SENT":
            sent = True
            break
        time.sleep(5)
    assert sent, "email_outbox row never reached SENT after Mailpit recovery"

    mail = _wait_email(b1c_env, SMTP_EMAIL, "Verify your ClassSight email", timeout=60)
    assert _extract_token(_mailpit_body(mail["id"]))
