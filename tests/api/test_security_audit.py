"""Security audit regression tests (B1/B2).

Static checks that need no running stack, plus live checks against the local
stack for role hardening, headers, CORS, CSRF, cookies, actuator exposure.
All created data uses the RTC_ prefix and is removed after the module.
"""

import os
import re
import subprocess
import sys
import uuid

import pytest
import requests

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from rtc_cleanup import cleanup_rtc, create_rtc_teacher, psql  # noqa: E402

BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")
FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")
REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))


def _git(*args):
    return subprocess.run(
        ["git", *args], cwd=REPO_ROOT, capture_output=True, text=True, check=False
    )


# ── Static checks ─────────────────────────────────────────────────────────────

def test_env_file_is_not_tracked_and_no_secret_patterns_in_tracked_files():
    tracked = _git("ls-files", ".env")
    assert ".env\n" not in tracked.stdout and tracked.stdout.strip() == "", \
        ".env must not be tracked in git"

    tracked_files = _git("ls-files").stdout.splitlines()
    secret_names = (".env.prod", ".env.local")
    for f in tracked_files:
        base = os.path.basename(f)
        assert base not in secret_names, f"secret env file tracked: {f}"
        assert not base.endswith((".pem", ".key", ".p12", ".jks", ".dump")), f"secret file tracked: {f}"

    pattern = re.compile(
        r"BEGIN [A-Z ]*PRIVATE KEY|AKIA[0-9A-Z]{16}|AIza[0-9A-Za-z_-]{30,}|"
        r"rzp_live_[A-Za-z0-9]{10,}|sk-[A-Za-z0-9]{30,}"
    )
    offenders = []
    for f in tracked_files:
        if f in (".env.example", ".env.prod.example", "tests/api/test_security_audit.py"):
            continue
        full = os.path.join(REPO_ROOT, f)
        if not os.path.isfile(full) or os.path.getsize(full) > 2_000_000:
            continue
        try:
            text = open(full, encoding="utf-8", errors="ignore").read()
        except OSError:
            continue
        if pattern.search(text):
            offenders.append(f)
    assert not offenders, f"secret-like patterns in tracked files: {offenders}"


def test_frontend_has_no_server_secret_or_api_key_patterns():
    frontend = os.path.join(REPO_ROOT, "frontend-next")
    patterns = re.compile(
        r"AIza[0-9A-Za-z_-]{20,}|sk-[A-Za-z0-9]{20,}|AKIA[0-9A-Z]{16}|"
        r"rzp_(live|test)_[A-Za-z0-9]{10,}|BEGIN (RSA |EC )?PRIVATE KEY|"
        r"POSTGRES_PASSWORD|MINIO_SECRET_KEY|JWT_SECRET|FACE_SERVICE_API_KEY"
    )
    hits = []
    for folder in ("app", "components", "lib", "config"):
        root = os.path.join(frontend, folder)
        for dirpath, _, files in os.walk(root):
            for name in files:
                if not name.endswith((".ts", ".tsx", ".js", ".jsx", ".css")):
                    continue
                path = os.path.join(dirpath, name)
                text = open(path, encoding="utf-8", errors="ignore").read()
                if patterns.search(text):
                    hits.append(os.path.relpath(path, REPO_ROOT))
    assert not hits, f"secret-like values in frontend source: {hits}"


def test_backup_script_fails_closed_without_passphrase():
    script = os.path.join(REPO_ROOT, "scripts", "backup-db.sh")
    env = {k: v for k, v in os.environ.items() if k not in ("BACKUP_PASSPHRASE", "BACKUP_ALLOW_UNENCRYPTED")}
    res = subprocess.run(
        ["bash", script, "/tmp/classsight-backup-test"], env=env,
        capture_output=True, text=True, timeout=30,
    )
    assert res.returncode != 0, "backup-db.sh must refuse to write an unencrypted dump"
    assert "BACKUP_PASSPHRASE" in (res.stderr + res.stdout)
    assert not os.path.exists("/tmp/classsight-backup-test")


def test_compose_backup_is_encrypted():
    compose = open(os.path.join(REPO_ROOT, "docker-compose.yml"), encoding="utf-8").read()
    assert "BACKUP_PASSPHRASE" in compose
    block = compose[compose.index("backup-postgres:"):compose.index("backup-minio:")]
    assert "openssl enc -aes-256-cbc" in block
    assert "refusing to write an unencrypted dump" in block
    assert "image: postgres:15\n" in block, "backup-postgres needs an image that ships openssl"


def test_compose_publishes_dev_ports_on_loopback_only():
    compose = open(os.path.join(REPO_ROOT, "docker-compose.yml"), encoding="utf-8").read()
    published = re.findall(r'^\s+- "([0-9.:]+:[0-9]+:[0-9]+)"', compose, flags=re.M)
    assert published, "expected published dev ports"
    for mapping in published:
        assert mapping.startswith("127.0.0.1:"), f"port published beyond loopback: {mapping}"


def test_security_config_declares_role_hardening():
    cfg = open(
        os.path.join(REPO_ROOT, "backend-spring", "src", "main", "java", "com", "classsight", "config", "SecurityConfig.java"),
        encoding="utf-8",
    ).read()
    for needle in [
        '"/api/billing/**"',
        '"/api/students/import/**"',
        '"/api/rooms"',
        '"/api/cameras"',
        '"/api/class-sections"',
        '"/api/capture-warnings/**"',
        '"/owner/**", "/api/owner/**"',
        '.anyRequest().authenticated()',
    ]:
        assert needle in cfg, f"SecurityConfig missing {needle}"


# ── Live checks ───────────────────────────────────────────────────────────────

@pytest.fixture(scope="module")
def roles():
    cleanup_rtc()
    try:
        student = create_rtc_teacher(role="STUDENT")
        teacher = create_rtc_teacher(role="TEACHER")
        student_headers = _login(student)
        teacher_headers = _login(teacher)
        teacher_session, cookie_headers = _login_cookies(teacher)
        yield {
            "student": student_headers,
            "teacher": teacher_headers,
            "teacher_cookies": teacher_session,
            "cookie_headers": cookie_headers,
            "student_user": student,
        }
    finally:
        cleanup_rtc()


def _login(user):
    resp = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": user["username"], "password": user["password"]},
        timeout=30,
    )
    assert resp.status_code == 200, f"login failed: {resp.status_code} {resp.text[:200]}"
    data = resp.json()
    assert "token" in data, f"unexpected login response keys: {list(data.keys())}"
    return {"Authorization": f"Bearer {data['token']}"}


def _login_cookies(user):
    sess = requests.Session()
    resp = sess.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": user["username"], "password": user["password"]},
        timeout=30,
    )
    assert resp.status_code == 200
    headers = resp.raw.headers.getlist("Set-Cookie") if hasattr(resp.raw.headers, "getlist") else [resp.headers.get("Set-Cookie", "")]
    return sess, "\n".join(headers)


def test_student_cannot_call_faculty_or_admin_apis(roles):
    student = roles["student"]
    for method, path in [
        ("GET", "/api/rooms"),
        ("GET", "/api/cameras"),
        ("GET", "/api/class-sections"),
        ("GET", "/api/capture-warnings"),
        ("GET", "/api/students/import/batches"),
        ("GET", "/api/billing/status"),
        ("GET", "/api/billing/invoices"),
        ("POST", "/api/billing/pause"),
        ("GET", "/api/owner/overview"),
        ("GET", "/api/owner/institutions"),
        ("GET", "/admin/rooms"),
    ]:
        resp = requests.request(method, f"{BACKEND}{path}", headers=student, timeout=30)
        assert resp.status_code == 403, f"STUDENT {method} {path} -> {resp.status_code}"


def test_teacher_cannot_manage_billing_or_owner(roles):
    teacher = roles["teacher"]
    assert requests.post(f"{BACKEND}/api/billing/pause", headers=teacher, timeout=30).status_code == 403
    assert requests.get(f"{BACKEND}/api/owner/overview", headers=teacher, timeout=30).status_code == 403
    assert requests.get(f"{BACKEND}/api/rooms", headers=teacher, timeout=30).status_code == 200
    assert requests.get(f"{BACKEND}/api/students/import/batches", headers=teacher, timeout=30).status_code == 200


def test_unauthenticated_private_endpoints_return_401():
    for path in ["/api/rooms", "/api/billing/status", "/api/owner/overview", "/admin/rooms", "/students", "/api/students/import/batches"]:
        resp = requests.get(f"{BACKEND}{path}", timeout=30)
        assert resp.status_code == 401, f"anonymous {path} -> {resp.status_code}"


def test_api_security_headers_and_actuator_exposure():
    resp = requests.get(f"{BACKEND}/api/rooms", timeout=30)
    assert resp.headers.get("Content-Security-Policy", "").startswith("default-src 'none'")
    assert resp.headers.get("X-Frame-Options") == "DENY"
    assert resp.headers.get("X-Content-Type-Options") == "nosniff"
    assert resp.headers.get("Referrer-Policy") == "no-referrer"
    assert "Strict-Transport-Security" in resp.headers

    health = requests.get(f"{BACKEND}/actuator/health", timeout=30)
    assert health.status_code == 200
    for sensitive in ["/actuator/env", "/actuator/beans", "/actuator/configprops", "/actuator/mappings", "/actuator/heapdump"]:
        r = requests.get(f"{BACKEND}{sensitive}", timeout=30)
        assert r.status_code != 200, f"sensitive actuator endpoint open: {sensitive}"


def test_frontend_security_headers():
    resp = requests.get(f"{FRONTEND}/", timeout=30)
    assert resp.status_code == 200
    csp = resp.headers.get("Content-Security-Policy", "")
    assert "default-src 'self'" in csp
    assert "frame-ancestors 'none'" in csp
    assert resp.headers.get("X-Frame-Options") == "DENY"
    assert resp.headers.get("X-Content-Type-Options") == "nosniff"
    assert "Referrer-Policy" in resp.headers


def test_cookie_flags_on_login(roles):
    joined = roles["cookie_headers"]
    assert "cs_access=" in joined and "cs_refresh=" in joined
    assert "HttpOnly" in joined
    assert "SameSite=Lax" in joined
    assert "SameSite=Strict" in joined
    assert "Path=/auth" in joined


def test_cors_rejects_foreign_origin_and_allows_localhost():
    evil = requests.options(
        f"{BACKEND}/api/rooms",
        headers={"Origin": "https://evil.example", "Access-Control-Request-Method": "GET"},
        timeout=30,
    )
    assert evil.headers.get("Access-Control-Allow-Origin") not in ("*", "https://evil.example")
    local = requests.options(
        f"{BACKEND}/api/rooms",
        headers={"Origin": "http://localhost:3000", "Access-Control-Request-Method": "GET"},
        timeout=30,
    )
    assert local.headers.get("Access-Control-Allow-Origin") == "http://localhost:3000"


def test_csrf_blocks_simple_cross_site_post(roles):
    sess = roles["teacher_cookies"]
    resp = sess.post(f"{BACKEND}/auth/logout", data={"simple": "1"}, timeout=30)
    assert resp.status_code == 403
    assert "CSRF_REJECTED" in resp.text
