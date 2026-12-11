"""
Stage B3 live API tests: student privacy & data rights + retention.

Covers, against the running docker-compose stack (backend :8080, postgres,
minio :9000):
  (a) POST /admin/students/{id}/consent/withdraw -> embedding rows gone,
      legacy ciphertext columns cleared, face photo DB ref + MinIO object
      gone, auth_events CONSENT_WITHDRAWN row written.
  (b) a capture session excludes students without ACTIVE consent from the
      recognition gallery (their attendance record is INCOMPLETE /
      "No face data; excluded from recognition") — verified for both a
      withdrawn student and a never-consented student.
  (c) GET /admin/students/{id}/export -> ZIP with profile/attendance/consent
      JSON and NO embedding/ciphertext material; STUDENT_EXPORTED event.
  (d) DELETE /admin/students/{id} -> student + child rows gone;
      STUDENT_DELETED event.
  (e) POST /admin/privacy/retention/run?dryRun=true reports without deleting;
      a real run deletes the expired capture object + DB refs and writes a
      purge_reports row. Runs inside an isolated RTC tenant so the demo
      tenant's >30-day-old sessions are NOT swept.
  (f) cross-tenant student id -> 404 for withdraw/export/delete.

All created data uses RTC_ prefixes / roll numbers and is removed in the
module fixture's finally block (psql + MinIO object deletes + auth_events /
purge_reports rows created during the run). MinIO access uses boto3 against
localhost:9000 (bucket classsight-captures, creds from docker-compose defaults).

Rate-limit note: backend buckets are in-memory; the orchestrator restarts the
backend before each run. This module performs ~4 logins and a handful of
admin calls — well inside every bucket.
"""

import io
import json
import os
import subprocess
import time
import uuid
import zipfile

import boto3
import pytest
import requests
from botocore.exceptions import ClientError

BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")
REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
MINIO_ENDPOINT = os.getenv("CLASSSIGHT_MINIO_URL", "http://localhost:9000")
MINIO_BUCKET = os.getenv("CLASSSIGHT_MINIO_BUCKET", "classsight-captures")
MINIO_KEY = os.getenv("CLASSSIGHT_MINIO_ACCESS_KEY", "minioadmin")
MINIO_SECRET = os.getenv("CLASSSIGHT_MINIO_SECRET_KEY", "minioadmin")

# Test capture image (real photo with faces; recognition will simply not match).
CAPTURE_IMAGE = os.path.join(REPO_ROOT, "golden-set", "obama_biden_group_2010.jpg")

RUN = uuid.uuid4().hex[:6]
DEMO_TENANT = 1
CLASS_SECTION = 1   # CS-2026-A in demo tenant
SUBJECT = 1         # MATH101
ROOM = 1
CAMERA = 1
FACULTY = 6         # teacher (owns assignment id 1: section 1 / subject 1)
ASSIGNMENT = 1

RTC_TENANT_NAME = f"RTC_B3_Tenant_{RUN}"
RTC_TENANT_SLUG = f"rtc-b3-{RUN}"
RTC_ADMIN_USERNAME = f"rtc_b3_admin_{RUN}"
RTC_ADMIN_PASSWORD = "admin123"  # hash copied from demo admin
X_TENANT_STUDENT_ROLL = f"RTC_X_{RUN}"

STU_WITHDRAW = f"RTC_WD_{RUN}"
STU_EXPORT = f"RTC_EXP_{RUN}"
STU_DELETE = f"RTC_DEL_{RUN}"
STU_NOCONSENT = f"RTC_NC_{RUN}"
RETENTION_SESSION_MARKER = f"rtc-b3-retention-{RUN}"


def _psql(sql: str) -> str:
    proc = subprocess.run(
        ["docker", "compose", "exec", "-T", "postgres", "psql", "-U", "classsight",
         "-d", "classsight", "-t", "-A", "-v", "ON_ERROR_STOP=1", "-c", sql],
        capture_output=True, text=True, check=True, cwd=REPO_ROOT,
    )
    return proc.stdout.strip()


def _s3():
    return boto3.client(
        "s3",
        endpoint_url=MINIO_ENDPOINT,
        aws_access_key_id=MINIO_KEY,
        aws_secret_access_key=MINIO_SECRET,
        region_name="us-east-1",
    )


def _minio_put(key: str, data: bytes = b"rtc-b3-test-object"):
    _s3().put_object(Bucket=MINIO_BUCKET, Key=key, Body=data)


def _minio_exists(key: str) -> bool:
    try:
        _s3().head_object(Bucket=MINIO_BUCKET, Key=key)
        return True
    except ClientError as exc:
        if exc.response.get("Error", {}).get("Code") in ("404", "NoSuchKey", "NotFound"):
            return False
        raise


def _minio_delete(key: str):
    try:
        _s3().delete_object(Bucket=MINIO_BUCKET, Key=key)
    except Exception:
        pass


def _login(identifier: str, password: str):
    return requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": identifier, "password": password},
        timeout=30,
    )


def _auth(identifier: str, password: str) -> dict:
    resp = _login(identifier, password)
    assert resp.status_code == 200, f"login failed for {identifier}: {resp.status_code} {resp.text[:200]}"
    return {"Authorization": f"Bearer {resp.json()['token']}"}


def _student_id(roll: str) -> int:
    out = _psql(f"SELECT id FROM public.students WHERE roll_number = '{roll}' ORDER BY id DESC LIMIT 1;")
    lines = [l for l in out.splitlines() if l.strip()]
    assert lines, f"student {roll} not found"
    return int(lines[-1].strip())


def _insert_student(roll: str, tenant_id: int, section_id: int, *,
                    consent: bool, withdrawn: bool = False,
                    photo_key: str | None = None,
                    embeddings: bool = False,
                    legacy_cipher: bool = False,
                    dob: str | None = None) -> int:
    """Insert a student row (+ optional embedding rows) directly via SQL."""
    consent_at = "now()" if consent else "NULL"
    withdrawn_at = "now()" if withdrawn else "NULL"
    photo = f"'{photo_key}'" if photo_key else "NULL"
    dob_sql = f"'{dob}'" if dob else "NULL"
    _psql(f"""
    INSERT INTO public.students
        (roll_number, first_name, last_name, active, class_section_id, tenant_id,
         consent_given, consented_at, consent_given_at, consent_version,
         consent_withdrawn_at, date_of_birth, face_photo_path,
         created_at, updated_at)
    VALUES ('{roll}', 'RTC', 'Privacy', true, {section_id}, {tenant_id},
            {'true' if consent else 'false'}, {consent_at}, {consent_at}, 'v1',
            {withdrawn_at}, {dob_sql}, {photo}, now(), now());
    """)
    sid = _student_id(roll)
    if consent:
        _psql(f"UPDATE public.students SET consented_by = 5 WHERE id = {sid};")
    if embeddings or legacy_cipher:
        ct = "'\\x0102030405060708090a0b0c0d0e0f10'::bytea"
        nonce = "'\\x0102030405060708090a0b'::bytea"
        sha = "'" + (RUN * 8)[:64].ljust(64, "0") + "'"
        if legacy_cipher:
            _psql(f"""
            UPDATE public.students SET
                face_embedding_ciphertext = {ct},
                face_embedding_nonce = {nonce},
                face_embedding_key_id = 'dev',
                face_embedding_sha256 = {sha}
            WHERE id = {sid};
            """)
        if embeddings:
            _psql(f"""
            INSERT INTO public.student_face_embeddings
                (student_id, model_version, tenant_id, embedding_ciphertext,
                 embedding_nonce, embedding_key_id, embedding_sha256, created_at)
            VALUES ({sid}, 'facenet-vggface2-128d', {tenant_id}, {ct}, {nonce},
                    'dev', {sha}, now());
            """)
    # Enroll in the section regardless of consent — a never-consented student
    # must still appear in the roster yet be excluded from the gallery.
    _psql(f"""
    INSERT INTO public.student_enrollments
        (student_id, class_section_id, subject_id, active, tenant_id, created_at, updated_at)
    VALUES ({sid}, {section_id}, NULL, true, {tenant_id}, now(), now());
    """)
    return sid


def _cleanup_rtc():
    _psql("""
    DO $$
    DECLARE
        tid BIGINT;
        rtc_students BIGINT[];
    BEGIN
        -- Children of RTC tenants first (FK order).
        FOR tid IN SELECT id FROM public.tenants WHERE name LIKE 'RTC_%' LOOP
            DELETE FROM public.attendance_records WHERE tenant_id = tid;
            DELETE FROM public.attendance_sessions WHERE tenant_id = tid;
            DELETE FROM public.student_enrollments WHERE tenant_id = tid;
            DELETE FROM public.student_face_embeddings WHERE tenant_id = tid;
            DELETE FROM public.students WHERE tenant_id = tid;
            DELETE FROM public.class_sections WHERE tenant_id = tid;
            DELETE FROM public.purge_reports WHERE tenant_id = tid;
            DELETE FROM public.email_outbox WHERE tenant_id = tid;
            DELETE FROM public.email_verification_tokens WHERE tenant_id = tid;
            DELETE FROM public.password_reset_tokens WHERE tenant_id = tid;
            DELETE FROM public.invites WHERE tenant_id = tid;
            DELETE FROM public.join_requests WHERE tenant_id = tid;
            DELETE FROM public.auth_events WHERE tenant_id = tid;
            DELETE FROM public.refresh_tokens WHERE tenant_id = tid;
        END LOOP;
        -- RTC_-roll students living in the DEMO tenant (fixture rows).
        SELECT array_agg(id) INTO rtc_students FROM public.students
            WHERE roll_number LIKE 'RTC\\_%';
        IF rtc_students IS NOT NULL THEN
            DELETE FROM public.attendance_records WHERE student_id = ANY(rtc_students);
            DELETE FROM public.student_enrollments WHERE student_id = ANY(rtc_students);
            DELETE FROM public.student_face_embeddings WHERE student_id = ANY(rtc_students);
            DELETE FROM public.students WHERE id = ANY(rtc_students);
        END IF;
        -- Rows living in NON-RTC tenants created by this suite.
        DELETE FROM public.email_outbox
            WHERE to_address ILIKE 'rtc_%' OR payload->>'requesterEmail' ILIKE 'rtc_%';
        DELETE FROM public.invites WHERE email ILIKE 'rtc_%';
        DELETE FROM public.join_requests WHERE email ILIKE 'rtc_%';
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
    # B3 audit rows written against the DEMO tenant by this suite (actor is the
    # demo admin/teacher, so they are not tenant-tagged to RTC). Only the four
    # data-rights event types this suite can produce are removed.
    _psql("""
    DELETE FROM public.auth_events
    WHERE type IN ('CONSENT_WITHDRAWN','GUARDIAN_CONSENT_RECORDED',
                   'STUDENT_EXPORTED','STUDENT_DELETED')
      AND created_at > now() - interval '6 hours';
    """)


@pytest.fixture(scope="module")
def b3_env():
    _cleanup_rtc()
    env = {
        "run": RUN,
        "minio_keys": [],
        "capture_session_ids": [],
        "retention_session_ids": [],
        "purge_report_max_before": int(_psql("SELECT COALESCE(max(id),0) FROM public.purge_reports;") or 0),
        "auth_event_max_before": int(_psql("SELECT COALESCE(max(id),0) FROM public.auth_events;") or 0),
    }
    # RTC tenant + admin (isolates the retention sweep from demo data).
    _psql(f"""
    INSERT INTO public.tenants (name, slug, status, created_at, updated_at)
    VALUES ('{RTC_TENANT_NAME}', '{RTC_TENANT_SLUG}', 'ACTIVE', now(), now());
    """)
    rtc_tenant_id = int(_psql(f"SELECT id FROM public.tenants WHERE slug='{RTC_TENANT_SLUG}';"))
    env["rtc_tenant_id"] = rtc_tenant_id
    _psql(f"""
    INSERT INTO public.class_sections (name, academic_year, active, description, tenant_id, created_at, updated_at)
    VALUES ('RTC-B3-SEC', 2026, true, 'RTC fixture', {rtc_tenant_id}, now(), now());
    """)
    rtc_section = int(_psql(
        f"SELECT id FROM public.class_sections WHERE tenant_id={rtc_tenant_id} AND name='RTC-B3-SEC';"))
    env["rtc_section_id"] = rtc_section
    _psql(f"""
    INSERT INTO public.users (username, password, full_name, email, role, enabled,
                              must_change_password, tenant_id, email_verified, created_at)
    SELECT '{RTC_ADMIN_USERNAME}', u.password, 'RTC B3 Admin',
           'rtc_{RUN}_b3admin@example.test', 'INSTITUTION_ADMIN',
           true, false, {rtc_tenant_id}, true, now()
    FROM public.users u WHERE u.username = 'admin';
    """)
    # Cross-tenant student lives in the RTC tenant.
    env["x_student_id"] = _insert_student(
        X_TENANT_STUDENT_ROLL, rtc_tenant_id, rtc_section,
        consent=True, embeddings=True)

    # Demo-tenant students.
    photo_key = f"captures/rtc-{RUN}-face.jpg"
    _minio_put(photo_key, b"\xff\xd8\xff\xe0" + b"RTCFAKEJPEG" * 100)
    env["minio_keys"].append(photo_key)
    env["withdraw_id"] = _insert_student(
        STU_WITHDRAW, DEMO_TENANT, CLASS_SECTION,
        consent=True, photo_key=photo_key,
        embeddings=True, legacy_cipher=True)
    env["export_id"] = _insert_student(
        STU_EXPORT, DEMO_TENANT, CLASS_SECTION, consent=True)
    # Give the export student one attendance record via a fixture session.
    exp_session_key = f"captures/rtc-{RUN}-exp-session.jpg"
    _minio_put(exp_session_key)
    env["minio_keys"].append(exp_session_key)
    _psql(f"""
    INSERT INTO public.attendance_sessions
        (status, created_at, updated_at, camera_id, class_section_id, faculty_id,
         room_id, subject_id, captured_photo_path, tenant_id, session_type,
         unknown_faces_reviewed)
    VALUES ('FINALIZED', now(), now(), {CAMERA}, {CLASS_SECTION}, {FACULTY},
            {ROOM}, {SUBJECT}, '{exp_session_key}', {DEMO_TENANT}, 'ATTENDANCE', false)
    RETURNING id;
    """)
    exp_sid = int(_psql(
        "SELECT id FROM public.attendance_sessions WHERE captured_photo_path = "
        f"'{exp_session_key}' ORDER BY id DESC LIMIT 1;"))
    env["export_session_id"] = exp_sid
    _psql(f"""
    INSERT INTO public.attendance_records
        (session_id, student_id, status, recognition_state, created_at, updated_at, tenant_id)
    VALUES ({exp_sid}, {env['export_id']}, 'PRESENT', 'AUTO', now(), now(), {DEMO_TENANT});
    """)
    env["delete_id"] = _insert_student(
        STU_DELETE, DEMO_TENANT, CLASS_SECTION, consent=True)
    env["noconsent_id"] = _insert_student(
        STU_NOCONSENT, DEMO_TENANT, CLASS_SECTION, consent=False, embeddings=True)

    # Old expired session inside the RTC tenant for the retention test.
    retention_key = f"captures/{RETENTION_SESSION_MARKER}.jpg"
    _minio_put(retention_key)
    env["minio_keys"].append(retention_key)
    env["retention_photo_key"] = retention_key
    _psql(f"""
    INSERT INTO public.attendance_sessions
        (status, created_at, updated_at, camera_id, class_section_id, faculty_id,
         room_id, subject_id, captured_photo_path, captured_photo_paths, tenant_id,
         session_type, unknown_faces_reviewed)
    VALUES ('FINALIZED', now() - interval '45 days', now() - interval '45 days',
            {CAMERA}, {rtc_section}, {FACULTY}, {ROOM}, {SUBJECT},
            '{retention_key}', '{retention_key}', {rtc_tenant_id}, 'ATTENDANCE', false);
    """)
    env["retention_session_id"] = int(_psql(
        "SELECT id FROM public.attendance_sessions WHERE captured_photo_path = "
        f"'{retention_key}' ORDER BY id DESC LIMIT 1;"))

    env["demo_admin"] = _auth("admin", "admin123")
    env["teacher"] = _auth("teacher", "teacher123")
    env["rtc_admin"] = _auth(RTC_ADMIN_USERNAME, RTC_ADMIN_PASSWORD)
    try:
        yield env
    finally:
        # Remove capture-created sessions + their MinIO objects.
        for sid in env.get("capture_session_ids", []):
            paths = _psql(
                f"SELECT captured_photo_path, captured_photo_paths FROM public.attendance_sessions WHERE id={sid};")
            for line in paths.splitlines():
                for part in line.replace("|", "\n").splitlines():
                    p = part.strip()
                    if p and (p.startswith("captures/") or p.startswith("/app/data/captures/")):
                        env["minio_keys"].append(p.split("captures/", 1)[-1] if "/" in p else p)
            _psql(f"DELETE FROM public.attendance_records WHERE session_id={sid};")
            _psql(f"DELETE FROM public.attendance_sessions WHERE id={sid};")
        # Retention-test session (may already be purged of photo refs).
        rsid = env.get("retention_session_id")
        if rsid:
            _psql(f"DELETE FROM public.attendance_records WHERE session_id={rsid};")
            _psql(f"DELETE FROM public.attendance_sessions WHERE id={rsid};")
        exp_sid = env.get("export_session_id")
        if exp_sid:
            _psql(f"DELETE FROM public.attendance_records WHERE session_id={exp_sid};")
            _psql(f"DELETE FROM public.attendance_sessions WHERE id={exp_sid};")
        # purge_reports rows created during this run (any tenant).
        before = env.get("purge_report_max_before", 0)
        _psql(f"DELETE FROM public.purge_reports WHERE id > {before};")
        _psql(f"DELETE FROM public.auth_events WHERE id > {env.get('auth_event_max_before', 0)} "
              "AND type IN ('CONSENT_WITHDRAWN','GUARDIAN_CONSENT_RECORDED','STUDENT_EXPORTED','STUDENT_DELETED');")
        _cleanup_rtc()
        for key in set(env.get("minio_keys", [])):
            # Keys may be stored as 'captures/...' or bare; normalize to bucket key.
            k = key if key.startswith("captures/") else f"captures/{key}"
            _minio_delete(k)
        # Verify nothing RTC_-tagged remains.
        leftover = _psql("""
        SELECT (SELECT count(*) FROM public.students WHERE roll_number LIKE 'RTC\\_%') +
               (SELECT count(*) FROM public.tenants WHERE name LIKE 'RTC_%') +
               (SELECT count(*) FROM public.users WHERE username ILIKE 'rtc_%' OR email ILIKE 'rtc_%');
        """)
        assert leftover.splitlines()[-1].strip() == "0", f"RTC_ cleanup failed: {leftover}"


# ---------------------------------------------------------------------------
# (a) consent withdrawal
# ---------------------------------------------------------------------------

def test_01_withdraw_consent_purges_biometrics(b3_env):
    sid = b3_env["withdraw_id"]
    roll = STU_WITHDRAW
    photo_key = f"captures/rtc-{RUN}-face.jpg"
    assert _minio_exists(photo_key), "fixture face photo missing in MinIO"
    assert _psql(
        f"SELECT count(*) FROM public.student_face_embeddings WHERE student_id={sid};"
    ).splitlines()[-1].strip() == "1"

    resp = requests.post(
        f"{BACKEND}/admin/students/{sid}/consent/withdraw",
        headers=b3_env["demo_admin"], timeout=30)
    assert resp.status_code == 200, resp.text
    body = resp.json()
    assert body["status"] == "success" and body["studentId"] == sid
    assert body["consentWithdrawnAt"]

    # DB: consent stamp + embedding rows + legacy ciphertext + photo ref gone.
    row = _psql(f"""
    SELECT consent_withdrawn_at IS NOT NULL,
           face_embedding_ciphertext IS NULL,
           face_embedding_nonce IS NULL,
           face_embedding_key_id IS NULL,
           face_embedding_sha256 IS NULL,
           face_photo_path IS NULL
    FROM public.students WHERE id={sid};
    """).splitlines()[-1].strip()
    assert row == "t|t|t|t|t|t", f"post-withdraw student row: {row}"
    assert _psql(
        f"SELECT count(*) FROM public.student_face_embeddings WHERE student_id={sid};"
    ).splitlines()[-1].strip() == "0"

    # MinIO object deleted.
    assert not _minio_exists(photo_key), "face photo object still in MinIO after withdrawal"

    # Audit event.
    ev = _psql(f"""
    SELECT count(*) FROM public.auth_events
    WHERE type='CONSENT_WITHDRAWN' AND user_id=5 AND created_at > now() - interval '10 minutes';
    """).splitlines()[-1].strip()
    assert ev == "1", f"expected 1 CONSENT_WITHDRAWN event, got {ev}"

    # Idempotent second call still 200.
    again = requests.post(
        f"{BACKEND}/admin/students/{sid}/consent/withdraw",
        headers=b3_env["demo_admin"], timeout=30)
    assert again.status_code == 200


def test_02_gallery_excludes_students_without_active_consent(b3_env):
    """One real capture; both the withdrawn and never-consented students must
    get INCOMPLETE records (hasFaceReference == false)."""
    if not os.path.exists(CAPTURE_IMAGE):
        pytest.skip(f"capture fixture image missing: {CAPTURE_IMAGE}")
    with open(CAPTURE_IMAGE, "rb") as fh:
        img = fh.read()
    resp = requests.post(
        f"{BACKEND}/capture",
        files={"image": ("capture.jpg", img, "image/jpeg")},
        data={"roomId": str(ROOM), "cameraId": str(CAMERA),
              "assignmentId": str(ASSIGNMENT)},
        headers=b3_env["teacher"], timeout=120)
    assert resp.status_code == 200, resp.text[:400]
    session_id = resp.json()["sessionId"]
    b3_env["capture_session_ids"].append(session_id)

    for label, sid in (("withdrawn", b3_env["withdraw_id"]),
                       ("never-consented", b3_env["noconsent_id"])):
        row = _psql(f"""
        SELECT recognition_state, quality_warning FROM public.attendance_records
        WHERE session_id={session_id} AND student_id={sid};
        """).splitlines()
        rows = [l for l in row if "|" in l]
        assert len(rows) == 1, f"{label} student {sid}: expected 1 attendance record, got {rows}"
        state, warning = rows[0].split("|", 1)
        assert state.strip() == "INCOMPLETE", f"{label}: recognition_state={state}"
        assert "excluded from recognition" in warning, f"{label}: warning={warning}"


# ---------------------------------------------------------------------------
# (c) export
# ---------------------------------------------------------------------------

def test_03_export_zip_has_no_biometric_material(b3_env):
    sid = b3_env["export_id"]
    resp = requests.get(
        f"{BACKEND}/admin/students/{sid}/export",
        headers=b3_env["demo_admin"], timeout=30)
    assert resp.status_code == 200, resp.text[:300]
    assert "application/zip" in resp.headers.get("Content-Type", "")
    assert "attachment" in resp.headers.get("Content-Disposition", "")
    assert f"student-{sid}-export.zip" in resp.headers.get("Content-Disposition", "")

    zf = zipfile.ZipFile(io.BytesIO(resp.content))
    names = set(zf.namelist())
    assert names == {"profile.json", "attendance.json", "consent.json"}, names

    profile = json.loads(zf.read("profile.json"))
    attendance = json.loads(zf.read("attendance.json"))
    consent = json.loads(zf.read("consent.json"))
    assert profile["rollNumber"] == STU_EXPORT
    assert profile["id"] == sid
    # The capture in test_02 also produced a REVIEW record for this student;
    # the fixture PRESENT record must be present.
    assert isinstance(attendance, list) and len(attendance) >= 1
    assert any(r["status"] == "PRESENT" for r in attendance), attendance
    assert consent["consentGiven"] is True
    assert consent["hasActiveConsent"] is True

    # No embedding/ciphertext/key material anywhere in the archive.
    raw = resp.content
    for forbidden in (b"embedding_ciphertext", b"ciphertext", b"nonce",
                      b"key_id", b"keyId", b"sha256", b"face_photo",
                      b"faceEmbedding", b"face_embedding"):
        assert forbidden not in raw, f"export leaks {forbidden!r}"

    ev = _psql("""
    SELECT count(*) FROM public.auth_events
    WHERE type='STUDENT_EXPORTED' AND created_at > now() - interval '10 minutes';
    """).splitlines()[-1].strip()
    assert ev == "1"


# ---------------------------------------------------------------------------
# (d) delete
# ---------------------------------------------------------------------------

def test_04_delete_student_removes_rows(b3_env):
    sid = b3_env["delete_id"]
    roll = STU_DELETE
    resp = requests.delete(
        f"{BACKEND}/admin/students/{sid}",
        headers=b3_env["demo_admin"], timeout=30)
    assert resp.status_code == 200, resp.text
    assert resp.json()["status"] == "success"

    assert _psql(f"SELECT count(*) FROM public.students WHERE id={sid};").splitlines()[-1].strip() == "0"
    assert _psql(f"SELECT count(*) FROM public.student_face_embeddings WHERE student_id={sid};").splitlines()[-1].strip() == "0"
    assert _psql(f"SELECT count(*) FROM public.student_enrollments WHERE student_id={sid};").splitlines()[-1].strip() == "0"
    # Follow-up GET on the list must not contain the student.
    listing = requests.get(f"{BACKEND}/admin/students", headers=b3_env["demo_admin"], timeout=30)
    assert listing.status_code == 200
    assert all(s["id"] != sid for s in listing.json())

    ev = _psql("""
    SELECT count(*) FROM public.auth_events
    WHERE type='STUDENT_DELETED' AND created_at > now() - interval '10 minutes';
    """).splitlines()[-1].strip()
    assert ev == "1"

    # Second delete -> 404.
    again = requests.delete(
        f"{BACKEND}/admin/students/{sid}",
        headers=b3_env["demo_admin"], timeout=30)
    assert again.status_code == 404


# ---------------------------------------------------------------------------
# (e) retention dry-run + real run (isolated RTC tenant)
# ---------------------------------------------------------------------------

def test_05_retention_dry_run_then_real(b3_env):
    key = b3_env["retention_photo_key"]
    rsid = b3_env["retention_session_id"]
    assert _minio_exists(key)

    before_reports = int(_psql("SELECT COALESCE(max(id),0) FROM public.purge_reports;") or 0)

    # Dry run: reports but deletes nothing.
    dry = requests.post(
        f"{BACKEND}/admin/privacy/retention/run?dryRun=true",
        headers=b3_env["rtc_admin"], timeout=60)
    assert dry.status_code == 200, dry.text
    dry_body = dry.json()
    assert dry_body["dryRun"] is True
    assert dry_body["tenantsProcessed"] >= 1
    tenant_reports = [r for r in dry_body["reports"] if r["tenantId"] == b3_env["rtc_tenant_id"]]
    assert tenant_reports, f"no purge report for RTC tenant: {dry_body}"
    assert tenant_reports[0]["dryRun"] is True
    assert tenant_reports[0]["photosDeleted"] >= 1

    # Nothing deleted: object + DB refs intact, purge_reports row flagged dry.
    assert _minio_exists(key), "dry-run deleted the MinIO object"
    still = _psql(f"SELECT captured_photo_path FROM public.attendance_sessions WHERE id={rsid};")
    assert key in still, f"dry-run cleared DB refs: {still}"
    dry_rows = _psql(f"""
    SELECT count(*) FROM public.purge_reports
    WHERE id > {before_reports} AND dry_run = true AND tenant_id = {b3_env['rtc_tenant_id']};
    """).splitlines()[-1].strip()
    assert dry_rows == "1"

    # Real run.
    real = requests.post(
        f"{BACKEND}/admin/privacy/retention/run?dryRun=false",
        headers=b3_env["rtc_admin"], timeout=60)
    assert real.status_code == 200, real.text
    real_body = real.json()
    assert real_body["dryRun"] is False

    # Object gone, DB refs cleared, session row kept.
    deadline = time.time() + 15
    while _minio_exists(key) and time.time() < deadline:
        time.sleep(1)
    assert not _minio_exists(key), "retention did not delete the expired capture object"
    row = _psql(f"""
    SELECT captured_photo_path IS NULL, captured_photo_paths IS NULL
    FROM public.attendance_sessions WHERE id={rsid};
    """)
    assert "|t" in row or row.strip().endswith("t|t") or "t|t" in row, f"refs not cleared: {row}"
    assert _psql(f"SELECT count(*) FROM public.attendance_sessions WHERE id={rsid};").splitlines()[-1].strip() == "1"

    real_rows = _psql(f"""
    SELECT count(*) FROM public.purge_reports
    WHERE id > {before_reports} AND dry_run = false AND tenant_id = {b3_env['rtc_tenant_id']}
      AND storage_deleted >= 1;
    """).splitlines()[-1].strip()
    assert real_rows == "1", "expected a real purge_reports row with storage_deleted>=1"

    # Idempotent: second real run finds nothing left for this session.
    again = requests.post(
        f"{BACKEND}/admin/privacy/retention/run?dryRun=false",
        headers=b3_env["rtc_admin"], timeout=60)
    assert again.status_code == 200


# ---------------------------------------------------------------------------
# (f) cross-tenant isolation
# ---------------------------------------------------------------------------

def test_06_cross_tenant_student_returns_404(b3_env):
    xid = b3_env["x_student_id"]
    admin = b3_env["demo_admin"]

    w = requests.post(f"{BACKEND}/admin/students/{xid}/consent/withdraw",
                      headers=admin, timeout=30)
    assert w.status_code == 404, w.text

    e = requests.get(f"{BACKEND}/admin/students/{xid}/export",
                     headers=admin, timeout=30)
    assert e.status_code == 404, e.text

    g = requests.post(f"{BACKEND}/admin/students/{xid}/guardian-consent",
                      headers=admin, timeout=30)
    assert g.status_code == 404, g.text

    d = requests.delete(f"{BACKEND}/admin/students/{xid}",
                        headers=admin, timeout=30)
    assert d.status_code == 404, d.text

    # The cross-tenant student is untouched.
    assert _psql(f"SELECT count(*) FROM public.students WHERE id={xid};").splitlines()[-1].strip() == "1"
