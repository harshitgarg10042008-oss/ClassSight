import os
import subprocess
import uuid
import pytest
import requests

BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")
XRW = {"X-Requested-With": "XMLHttpRequest"}


def _psql(sql: str) -> str:
    proc = subprocess.run(
        ["docker", "compose", "exec", "-T", "postgres", "psql", "-U", "classsight", "-d", "classsight", "-t", "-A", "-v", "ON_ERROR_STOP=1", "-c", sql],
        capture_output=True,
        text=True,
        check=True,
    )
    return proc.stdout.strip()


def _cleanup_rtc():
    _psql("""
    DO $$
    DECLARE
        tid BIGINT;
    BEGIN
        SELECT id INTO tid FROM public.tenants WHERE slug = 'rtc-auth-b';
        DELETE FROM public.auth_events WHERE username_attempted LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.refresh_tokens WHERE (tid IS NOT NULL AND tenant_id = tid)
            OR user_id IN (SELECT id FROM public.users WHERE username LIKE 'RTC_%');
        DELETE FROM public.users WHERE username LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.tenants WHERE name LIKE 'RTC_%' OR slug = 'rtc-auth-b';
    END $$;
    """)


def _count_rtc_rows() -> int:
    out = _psql("""
    SELECT
      (SELECT count(*) FROM public.tenants WHERE name LIKE 'RTC_%' OR slug = 'rtc-auth-b') +
      (SELECT count(*) FROM public.users WHERE username LIKE 'RTC_%') +
      (SELECT count(*) FROM public.auth_events WHERE username_attempted LIKE 'RTC_%');
    """)
    return int(out.splitlines()[-1].strip())


@pytest.fixture(scope="module")
def rtc_auth_env():
    assert _count_rtc_rows() == 0, "Leftover RTC_ rows detected before B1b auth suite start"
    run_id = uuid.uuid4().hex[:6]
    lock_username = f"RTC_lock_user_{run_id}"
    raw_ids = _psql(f"""
    DO $$
    DECLARE
        pwd_hash TEXT;
        t_b BIGINT;
        u_user_b BIGINT;
        u_admin_b BIGINT;
        u_lock_b BIGINT;
    BEGIN
        SELECT password INTO pwd_hash FROM public.users WHERE username = 'teacher';

        INSERT INTO public.tenants (name, slug, status)
        VALUES ('RTC_Auth_Tenant_B', 'rtc-auth-b', 'ACTIVE')
        RETURNING id INTO t_b;

        INSERT INTO public.users (username, password, full_name, email, role, enabled, must_change_password, tenant_id, email_verified, created_at)
        VALUES ('RTC_auth_user_b', pwd_hash, 'RTC Auth User B', 'rtc_auth_user_b@example.test', 'TEACHER', true, false, t_b, true, now())
        RETURNING id INTO u_user_b;

        INSERT INTO public.users (username, password, full_name, email, role, enabled, must_change_password, tenant_id, email_verified, created_at)
        VALUES ('RTC_auth_admin_b', pwd_hash, 'RTC Auth Admin B', 'rtc_auth_admin_b@example.test', 'INSTITUTION_ADMIN', true, false, t_b, true, now())
        RETURNING id INTO u_admin_b;

        INSERT INTO public.users (username, password, full_name, email, role, enabled, must_change_password, tenant_id, email_verified, created_at)
        VALUES ('{lock_username}', pwd_hash, 'RTC Lock User B', '{lock_username}@example.test', 'TEACHER', true, false, t_b, true, now())
        RETURNING id INTO u_lock_b;
    END $$;

    SELECT
      (SELECT id FROM public.tenants WHERE slug = 'rtc-auth-b') || ',' ||
      (SELECT id FROM public.users WHERE username = 'RTC_auth_user_b') || ',' ||
      (SELECT id FROM public.users WHERE username = 'RTC_auth_admin_b') || ',' ||
      (SELECT id FROM public.users WHERE username = '{lock_username}');
    """)
    parts = [int(x) for x in raw_ids.splitlines()[-1].split(",")]
    env = {
        "tenant_b_id": parts[0],
        "user_b_id": parts[1],
        "admin_b_id": parts[2],
        "lock_user_b_id": parts[3],
        "lock_username": lock_username,
    }
    try:
        yield env
    finally:
        _cleanup_rtc()
        assert _count_rtc_rows() == 0, "RTC_ auth cleanup failed"


def test_cookies_flags_and_legacy_jwt_rejected(rtc_auth_env):
    sess = requests.Session()
    resp = sess.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": "RTC_auth_user_b", "password": "teacher123"},
        timeout=15,
    )
    assert resp.status_code == 200
    set_cookie_headers = resp.raw.headers.getlist("Set-Cookie") if hasattr(resp.raw.headers, "getlist") else [resp.headers.get("Set-Cookie", "")]
    joined = "\n".join(set_cookie_headers)
    assert "cs_access=" in joined
    assert "cs_refresh=" in joined
    assert "HttpOnly" in joined
    assert "SameSite=Lax" in joined
    assert "Path=/" in joined
    assert "SameSite=Strict" in joined
    assert "Path=/auth" in joined

    access_val = resp.cookies.get("cs_access")
    assert access_val

    # /auth/me works with cs_access
    me_ok = requests.get(f"{BACKEND}/auth/me", cookies={"cs_access": access_val}, timeout=15)
    assert me_ok.status_code == 200
    assert me_ok.json()["username"] == "RTC_auth_user_b"

    # Old `jwt` cookie alone is rejected with 401
    me_old = requests.get(f"{BACKEND}/auth/me", cookies={"jwt": access_val}, timeout=15)
    assert me_old.status_code == 401

    # Legacy Thymeleaf HTML route redirects to /login when unauthenticated / legacy cookie only
    thyme = requests.get(
        f"{BACKEND}/select-room",
        cookies={"jwt": access_val},
        headers={"Accept": "text/html"},
        allow_redirects=False,
        timeout=15,
    )
    assert thyme.status_code == 302
    assert thyme.headers.get("Location", "").endswith("/login")


def test_refresh_rotation_race_reuse_detection_and_logout(rtc_auth_env):
    login_res = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": "RTC_auth_user_b", "password": "teacher123"},
        timeout=15,
    )
    assert login_res.status_code == 200
    t1 = login_res.cookies.get("cs_refresh")
    assert t1

    # Rotate T1 -> T2
    r1 = requests.post(
        f"{BACKEND}/auth/refresh",
        cookies={"cs_refresh": t1},
        headers=XRW,
        timeout=15,
    )
    assert r1.status_code == 200
    t2 = r1.cookies.get("cs_refresh")
    assert t2 and t2 != t1

    # Reuse T1 inside 10s race window -> 409 REFRESH_RACE, no revocation
    race = requests.post(
        f"{BACKEND}/auth/refresh",
        cookies={"cs_refresh": t1},
        headers=XRW,
        timeout=15,
    )
    assert race.status_code == 409
    assert race.json()["code"] == "REFRESH_RACE"

    # Age T2's issued_at by 15s in DB so reuse of T1 is outside the 10s race window
    _psql(f"UPDATE public.refresh_tokens SET issued_at = issued_at - interval '15 seconds' WHERE user_id = {rtc_auth_env['user_b_id']};")

    reuse = requests.post(
        f"{BACKEND}/auth/refresh",
        cookies={"cs_refresh": t1},
        headers=XRW,
        timeout=15,
    )
    assert reuse.status_code == 401

    # T2 is now revoked as part of the compromised family
    dead_t2 = requests.post(
        f"{BACKEND}/auth/refresh",
        cookies={"cs_refresh": t2},
        headers=XRW,
        timeout=15,
    )
    assert dead_t2.status_code == 401

    # Logout and logout-all
    l_a = requests.post(f"{BACKEND}/auth/login", json={"usernameOrEmail": "RTC_auth_user_b", "password": "teacher123"}, timeout=15)
    l_b = requests.post(f"{BACKEND}/auth/login", json={"usernameOrEmail": "RTC_auth_user_b", "password": "teacher123"}, timeout=15)
    ref_a = l_a.cookies.get("cs_refresh")
    ref_b = l_b.cookies.get("cs_refresh")
    acc_b = l_b.cookies.get("cs_access")

    out_a = requests.post(f"{BACKEND}/auth/logout", cookies={"cs_refresh": ref_a}, headers=XRW, timeout=15)
    assert out_a.status_code == 200
    assert requests.post(f"{BACKEND}/auth/refresh", cookies={"cs_refresh": ref_a}, headers=XRW, timeout=15).status_code == 401

    # ref_b still works until logout-all
    out_all = requests.post(f"{BACKEND}/auth/logout-all", cookies={"cs_access": acc_b}, headers=XRW, timeout=15)
    assert out_all.status_code == 200
    assert requests.post(f"{BACKEND}/auth/refresh", cookies={"cs_refresh": ref_b}, headers=XRW, timeout=15).status_code == 401


def test_suspended_tenant_blocks_refresh(rtc_auth_env):
    login_res = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": "RTC_auth_user_b", "password": "teacher123"},
        timeout=15,
    )
    assert login_res.status_code == 200
    ref = login_res.cookies.get("cs_refresh")

    try:
        _psql(f"UPDATE public.tenants SET status = 'SUSPENDED' WHERE id = {rtc_auth_env['tenant_b_id']};")
        res = requests.post(f"{BACKEND}/auth/refresh", cookies={"cs_refresh": ref}, headers=XRW, timeout=15)
        assert res.status_code == 401
    finally:
        _psql(f"UPDATE public.tenants SET status = 'ACTIVE' WHERE id = {rtc_auth_env['tenant_b_id']};")


def test_lockout_generic_message_and_tenant_scoped_admin_unlock(rtc_auth_env):
    lock_user = rtc_auth_env["lock_username"]
    unknown_res = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": f"RTC_unknown_{uuid.uuid4().hex[:6]}", "password": "bad"},
        timeout=15,
    )
    assert unknown_res.status_code == 401

    wrong_res = None
    for _ in range(5):
        wrong_res = requests.post(
            f"{BACKEND}/auth/login",
            json={"usernameOrEmail": lock_user, "password": "wrong-password"},
            timeout=15,
        )
        assert wrong_res.status_code == 401
        assert wrong_res.text == unknown_res.text

    # 6th attempt even with correct password is locked with same generic 401
    locked_res = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": lock_user, "password": "teacher123"},
        timeout=15,
    )
    assert locked_res.status_code == 401
    assert locked_res.text == wrong_res.text

    # Cross-tenant admin (Demo admin) -> 404
    demo_admin_login = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": "admin", "password": "admin123"},
        timeout=15,
    )
    assert demo_admin_login.status_code == 200
    demo_admin_cookie = {"cs_access": demo_admin_login.cookies.get("cs_access")}
    cross_unlock = requests.post(
        f"{BACKEND}/admin/users/{rtc_auth_env['lock_user_b_id']}/unlock",
        cookies=demo_admin_cookie,
        headers=XRW,
        timeout=15,
    )
    assert cross_unlock.status_code == 404

    # Same-tenant admin (RTC_auth_admin_b) -> 200 and unlocks
    b_admin_login = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": "RTC_auth_admin_b", "password": "teacher123"},
        timeout=15,
    )
    assert b_admin_login.status_code == 200
    b_admin_cookie = {"cs_access": b_admin_login.cookies.get("cs_access")}
    same_unlock = requests.post(
        f"{BACKEND}/admin/users/{rtc_auth_env['lock_user_b_id']}/unlock",
        cookies=b_admin_cookie,
        headers=XRW,
        timeout=15,
    )
    assert same_unlock.status_code == 200

    # Unlocked user can log in again
    ok_res = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": lock_user, "password": "teacher123"},
        timeout=15,
    )
    assert ok_res.status_code == 200

    # Tenant-scoped auth_events check: demo admin sees no RTC_ events, tenant B admin sees them
    demo_events = requests.get(f"{BACKEND}/admin/auth-events", cookies=demo_admin_cookie, timeout=15)
    assert demo_events.status_code == 200
    assert all(not (e.get("usernameAttempted") or "").startswith("RTC_") for e in demo_events.json())

    b_events = requests.get(f"{BACKEND}/admin/auth-events", cookies=b_admin_cookie, timeout=15)
    assert b_events.status_code == 200
    assert any(e.get("type") == "LOCKED" and e.get("usernameAttempted") == lock_user for e in b_events.json())
    assert any(e.get("type") == "UNLOCKED" and e.get("usernameAttempted") == lock_user for e in b_events.json())


def test_rate_limit_returns_429_with_retry_after_and_csrf_blocks_simple_post(rtc_auth_env):
    probe_user = f"RTC_rl_{uuid.uuid4().hex[:8]}"
    statuses = []
    retry_after = None
    for _ in range(12):
        r = requests.post(
            f"{BACKEND}/auth/login",
            json={"usernameOrEmail": probe_user, "password": "bad"},
            timeout=15,
        )
        statuses.append(r.status_code)
        if r.status_code == 429:
            retry_after = r.headers.get("Retry-After")
            break
    assert 429 in statuses
    assert retry_after is not None and int(retry_after) >= 1

    # CSRF simple-request rejection on live backend
    login_res = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": "RTC_auth_user_b", "password": "teacher123"},
        timeout=15,
    )
    cs_access = login_res.cookies.get("cs_access")

    simple_logout = requests.post(
        f"{BACKEND}/auth/logout",
        cookies={"cs_access": cs_access},
        data={"simple": "1"},
        timeout=15,
    )
    assert simple_logout.status_code == 403

    simple_capture = requests.post(
        f"{BACKEND}/capture",
        cookies={"cs_access": cs_access},
        files={"image": ("probe.jpg", b"not-a-real-jpg", "image/jpeg")},
        timeout=15,
    )
    assert simple_capture.status_code == 403
