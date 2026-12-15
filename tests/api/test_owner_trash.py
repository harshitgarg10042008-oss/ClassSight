"""Phase 2 API tests: Owner delete powers, soft delete, Trash, Undo, Hard Purge + MinIO cleanup.

All created rows use the RTC_ prefix and are cleaned up in the module fixture.
"""

from __future__ import annotations

import io
import os
import sys
import uuid
import zipfile

import boto3
import pytest
import requests
from botocore.exceptions import ClientError

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from rtc_cleanup import _pbkdf2_spring, cleanup_rtc, non_rtc_snapshot, psql  # noqa: E402
from api.test_owner_console import _owner_login, _read_owner_credentials, _totp  # noqa: E402

BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")
MINIO_ENDPOINT = os.getenv("CLASSSIGHT_MINIO_URL", "http://localhost:9000")
MINIO_BUCKET = os.getenv("CLASSSIGHT_MINIO_BUCKET", "classsight-captures")
MINIO_KEY = os.getenv("CLASSSIGHT_MINIO_ACCESS_KEY", "minioadmin")
MINIO_SECRET = os.getenv("CLASSSIGHT_MINIO_SECRET_KEY", "minioadmin")


def _s3():
    return boto3.client(
        "s3",
        endpoint_url=MINIO_ENDPOINT,
        aws_access_key_id=MINIO_KEY,
        aws_secret_access_key=MINIO_SECRET,
        region_name="us-east-1",
    )


def _minio_put(key: str, data: bytes = b"rtc-trash-test-object"):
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


def _seed_rtc_fixture():
    run = uuid.uuid4().hex[:6]
    inst1 = f"RTC_Trash_One_{run}"
    inst2 = f"RTC_Trash_Two_{run}"
    slug1 = f"rtc-trash-1-{run}"
    slug2 = f"rtc-trash-2-{run}"
    user1 = f"rtc_trash_u1_{run}"
    user2 = f"rtc_trash_u2_{run}"
    teacher_pwd = "Rtc!TrashUser-2026"
    pwd_hash = _pbkdf2_spring(teacher_pwd)
    stu_key = f"captures/rtc-trash-stu-{run}.jpg"
    sess_key = f"captures/rtc-trash-sess-{run}.jpg"
    _minio_put(stu_key)
    _minio_put(sess_key)

    out = psql(f"""
    DO $$
    DECLARE
        t1 BIGINT; t2 BIGINT;
        u1 BIGINT; u2 BIGINT;
        s1 BIGINT; sec1 BIGINT; sub1 BIGINT;
        rm1 BIGINT; cam1 BIGINT;
        sess1 BIGINT; pay1 BIGINT;
    BEGIN
        INSERT INTO public.tenants (name, slug, status, plan_key, created_at, updated_at)
        VALUES ('{inst1}', '{slug1}', 'ACTIVE', 'pro', now(), now()) RETURNING id INTO t1;
        INSERT INTO public.tenants (name, slug, status, plan_key, created_at, updated_at)
        VALUES ('{inst2}', '{slug2}', 'ACTIVE', 'essential', now(), now()) RETURNING id INTO t2;

        INSERT INTO public.subscriptions (tenant_id, plan_key, status, created_at, updated_at)
        VALUES (t1, 'pro', 'TRIAL', now(), now());
        INSERT INTO public.subscriptions (tenant_id, plan_key, status, created_at, updated_at)
        VALUES (t2, 'essential', 'TRIAL', now(), now());

        INSERT INTO public.users (username, password, full_name, email, role, enabled, must_change_password, tenant_id, email_verified, created_at, updated_at)
        VALUES ('{user1}', '{pwd_hash}', 'RTC Trash User One', '{user1}@example.test', 'TEACHER', true, false, t1, true, now(), now())
        RETURNING id INTO u1;
        INSERT INTO public.users (username, password, full_name, email, role, enabled, must_change_password, tenant_id, email_verified, created_at, updated_at)
        VALUES ('{user2}', '{pwd_hash}', 'RTC Trash User Two', '{user2}@example.test', 'TEACHER', true, false, t2, true, now(), now())
        RETURNING id INTO u2;

        INSERT INTO public.class_sections (tenant_id, name, academic_year, active, created_at, updated_at)
        VALUES (t1, 'RTC-SEC-1', 2026, true, now(), now()) RETURNING id INTO sec1;
        INSERT INTO public.subjects (tenant_id, code, name, active, created_at, updated_at)
        VALUES (t1, 'RTC101', 'RTC Subject', true, now(), now()) RETURNING id INTO sub1;
        INSERT INTO public.rooms (tenant_id, name, building, capacity, active, created_at, updated_at)
        VALUES (t1, 'RTC-RM-1', 'Main', 60, true, now(), now()) RETURNING id INTO rm1;
        INSERT INTO public.cameras (tenant_id, name, stream_url, status, room_id, created_at, updated_at)
        VALUES (t1, 'RTC-CAM-1', 'rtsp://127.0.0.1/rtc', 'ACTIVE', rm1, now(), now()) RETURNING id INTO cam1;

        INSERT INTO public.students (tenant_id, class_section_id, roll_number, first_name, last_name, active, face_photo_path, consent_given, created_at, updated_at)
        VALUES (t1, sec1, 'RTC_R_{run}', 'RTC_First', 'Student', true, '{stu_key}', true, now(), now())
        RETURNING id INTO s1;

        INSERT INTO public.student_face_embeddings (tenant_id, student_id, embedding, model_version, created_at)
        VALUES (t1, s1, ARRAY[0.1,0.2,0.3]::double precision[], 'facenet-v1', now());

        INSERT INTO public.attendance_sessions (tenant_id, class_section_id, subject_id, faculty_id, room_id, camera_id, session_type, unknown_faces_reviewed, status, captured_photo_path, created_at, updated_at)
        VALUES (t1, sec1, sub1, u1, rm1, cam1, 'LECTURE', true, 'FINALIZED', '{sess_key}', now(), now())
        RETURNING id INTO sess1;

        INSERT INTO public.attendance_records (tenant_id, session_id, student_id, status, review_status, created_at, updated_at)
        VALUES (t1, sess1, s1, 'PRESENT', 1, now(), now());

        INSERT INTO public.payments (tenant_id, plan_key, months, student_count, amount_inr, amount_paise, currency, razorpay_order_id, status, created_at)
        VALUES (t1, 'pro', 1, 100, 3900, 390000, 'INR', 'order_rtc_{run}', 'CREATED', now())
        RETURNING id INTO pay1;
    END $$;
    """)
    # Fetch ids explicitly via SELECT for reliability
    ids_raw = psql(f"""
        SELECT t1.id || ',' || t2.id || ',' || u1.id || ',' || u2.id || ',' || s.id || ',' || p.id
        FROM public.tenants t1
        JOIN public.tenants t2 ON t2.name = '{inst2}'
        JOIN public.users u1 ON u1.username = '{user1}'
        JOIN public.users u2 ON u2.username = '{user2}'
        JOIN public.students s ON s.tenant_id = t1.id
        JOIN public.payments p ON p.tenant_id = t1.id
        WHERE t1.name = '{inst1}';
    """)
    t1, t2, u1, u2, s1, pay1 = [int(x) for x in ids_raw.split(",")]
    return {
        "t1": t1, "t2": t2, "inst1": inst1, "inst2": inst2,
        "u1": u1, "u2": u2, "user1": user1, "user2": user2, "teacher_pwd": teacher_pwd,
        "s1": s1, "student_name": "RTC_First Student", "pay1": pay1,
        "stu_key": stu_key, "sess_key": sess_key,
    }


@pytest.fixture(scope="module")
def fx():
    cleanup_rtc()
    before = non_rtc_snapshot()
    data = _seed_rtc_fixture()
    try:
        yield data
    finally:
        _minio_delete(data["stu_key"])
        _minio_delete(data["sess_key"])
        cleanup_rtc()
        after = non_rtc_snapshot()
        assert after == before, f"Non-RTC_ snapshot changed: before={before} after={after}"


def test_role_checks_on_trash_endpoints(fx):
    # Anonymous -> 401/403
    assert requests.get(f"{BACKEND}/api/owner/trash", timeout=15).status_code in (401, 403)
    assert requests.post(f"{BACKEND}/api/owner/trash", json={"entityType": "USER", "entityId": fx["u1"]}, timeout=15).status_code in (401, 403)

    # Non-owner TEACHER -> 403
    login = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": fx["user1"], "password": fx["teacher_pwd"]},
        timeout=15,
    )
    assert login.status_code == 200, login.text
    t_headers = {"Authorization": f"Bearer {login.json()['token']}"}
    for method, path, body in [
        ("GET", "/api/owner/trash", None),
        ("GET", "/api/owner/users", None),
        ("GET", "/api/owner/students", None),
        ("POST", "/api/owner/trash/preview", {"entityType": "USER", "entityId": fx["u1"]}),
        ("POST", "/api/owner/trash", {"entityType": "USER", "entityId": fx["u1"], "confirmName": "RTC Trash User One", "password": "x"}),
    ]:
        r = requests.request(method, f"{BACKEND}{path}", headers=t_headers, json=body, timeout=15)
        assert r.status_code == 403, f"{method} {path} returned {r.status_code}"


def test_owner_cannot_delete_platform_owner_and_reauth_name_guards(fx):
    owner_headers = _owner_login()
    owner_pwd, _ = _read_owner_credentials()
    owner_id = int(psql("SELECT id FROM public.users WHERE role = 'PLATFORM_OWNER' LIMIT 1;"))

    # 1. PLATFORM_OWNER account cannot be previewed/deleted
    r_owner = requests.post(
        f"{BACKEND}/api/owner/trash",
        headers=owner_headers,
        json={"entityType": "USER", "entityId": owner_id, "confirmName": "Platform Owner", "password": owner_pwd},
        timeout=15,
    )
    assert r_owner.status_code == 400
    assert "platform owner" in r_owner.text.lower()

    # 2. Wrong re-auth refused (401)
    r_bad_pw = requests.post(
        f"{BACKEND}/api/owner/trash",
        headers=owner_headers,
        json={"entityType": "USER", "entityId": fx["u2"], "confirmName": "RTC Trash User Two", "password": "WrongPassword!123"},
        timeout=15,
    )
    assert r_bad_pw.status_code == 401

    # 3. Wrong typed confirmation refused (400)
    r_bad_name = requests.post(
        f"{BACKEND}/api/owner/trash",
        headers=owner_headers,
        json={"entityType": "USER", "entityId": fx["u2"], "confirmName": "Wrong Name", "password": owner_pwd},
        timeout=15,
    )
    assert r_bad_name.status_code == 400


def test_soft_delete_hides_and_blocks_login_then_undo_restores(fx):
    owner_headers = _owner_login()
    owner_pwd, _ = _read_owner_credentials()

    # Preview institution
    prev = requests.post(
        f"{BACKEND}/api/owner/trash/preview",
        headers=owner_headers,
        json={"entityType": "INSTITUTION", "entityId": fx["t1"]},
        timeout=15,
    )
    assert prev.status_code == 200
    assert prev.json()["displayName"] == fx["inst1"]
    assert prev.json()["counts"]["students"] == 1

    # Export institution ZIP before delete
    exp = requests.get(f"{BACKEND}/api/owner/institutions/{fx['t1']}/export", headers=owner_headers, timeout=15)
    assert exp.status_code == 200
    with zipfile.ZipFile(io.BytesIO(exp.content)) as zf:
        names = set(zf.namelist())
        assert "roster.csv" in names and "attendance.csv" in names
        assert f"RTC_R_" in zf.read("roster.csv").decode("utf-8")

    # Soft delete institution 1
    sd = requests.post(
        f"{BACKEND}/api/owner/trash",
        headers=owner_headers,
        json={"entityType": "INSTITUTION", "entityId": fx["t1"], "confirmName": fx["inst1"], "password": owner_pwd},
        timeout=15,
    )
    assert sd.status_code == 200, sd.text
    trash_id = sd.json()["items"][0]["id"]

    # Hidden from institutions list
    inst_list = requests.get(f"{BACKEND}/api/owner/institutions?q={fx['inst1']}", headers=owner_headers, timeout=15).json()
    assert not any(i["id"] == fx["t1"] for i in inst_list["items"])

    # Login of user in trashed institution must be refused
    bad_login = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": fx["user1"], "password": fx["teacher_pwd"]},
        timeout=15,
    )
    assert bad_login.status_code in (401, 403), f"Expected login refused for trashed tenant, got {bad_login.status_code}"

    # Undo restores it and login works again
    undo = requests.post(f"{BACKEND}/api/owner/trash/{trash_id}/undo", headers=owner_headers, timeout=15)
    assert undo.status_code == 200
    assert undo.json()["status"] == "RESTORED"

    inst_list2 = requests.get(f"{BACKEND}/api/owner/institutions?q={fx['inst1']}", headers=owner_headers, timeout=15).json()
    assert any(i["id"] == fx["t1"] for i in inst_list2["items"])
    ok_login = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": fx["user1"], "password": fx["teacher_pwd"]},
        timeout=15,
    )
    assert ok_login.status_code == 200


def test_pilot_payment_bulk_and_hard_purge_removes_db_and_minio(fx):
    owner_headers = _owner_login()
    owner_pwd, _ = _read_owner_credentials()

    # Soft delete pending pilot + undo
    sd_pilot = requests.post(
        f"{BACKEND}/api/owner/trash",
        headers=owner_headers,
        json={"entityType": "PILOT", "entityId": fx["t2"], "confirmName": f"Pilot — {fx['inst2']}", "password": owner_pwd},
        timeout=15,
    )
    assert sd_pilot.status_code == 200, sd_pilot.text
    pilots_now = requests.get(f"{BACKEND}/api/owner/pilots", headers=owner_headers, timeout=15).json()
    assert not any(p["tenantId"] == fx["t2"] for p in pilots_now), "Soft-deleted pilot still visible in /pilots"
    requests.post(f"{BACKEND}/api/owner/trash/{sd_pilot.json()['items'][0]['id']}/undo", headers=owner_headers, timeout=15)

    # Bulk soft delete users (u1, u2) with DELETE 2 ITEMS, then undo group
    prev_bulk = requests.post(
        f"{BACKEND}/api/owner/trash/preview",
        headers=owner_headers,
        json={"entityType": "USER", "entityIds": [fx["u1"], fx["u2"]]},
        timeout=15,
    )
    assert prev_bulk.status_code == 200
    assert prev_bulk.json()["confirmText"] == "DELETE 2 ITEMS"

    sd_bulk = requests.post(
        f"{BACKEND}/api/owner/trash",
        headers=owner_headers,
        json={"entityType": "USER", "entityIds": [fx["u1"], fx["u2"]], "confirmName": "DELETE 2 ITEMS", "password": owner_pwd},
        timeout=15,
    )
    assert sd_bulk.status_code == 200, sd_bulk.text
    group_key = sd_bulk.json()["items"][0]["groupKey"]
    assert group_key
    undo_group = requests.post(f"{BACKEND}/api/owner/trash/group/{group_key}/undo", headers=owner_headers, timeout=15)
    assert undo_group.status_code == 200
    assert undo_group.json()["count"] == 2

    # Soft delete + hard purge student -> verifies MinIO photo + DB embedding removed
    assert _minio_exists(fx["stu_key"])
    sd_stu = requests.post(
        f"{BACKEND}/api/owner/trash",
        headers=owner_headers,
        json={"entityType": "STUDENT", "entityId": fx["s1"], "confirmName": fx["student_name"], "password": owner_pwd},
        timeout=15,
    )
    assert sd_stu.status_code == 200, sd_stu.text
    stu_trash_id = sd_stu.json()["items"][0]["id"]

    # Wrong re-auth on purge refused
    assert requests.post(
        f"{BACKEND}/api/owner/trash/{stu_trash_id}/purge",
        headers=owner_headers,
        json={"password": "bad"},
        timeout=15,
    ).status_code == 401

    purge_stu = requests.post(
        f"{BACKEND}/api/owner/trash/{stu_trash_id}/purge",
        headers=owner_headers,
        json={"password": owner_pwd},
        timeout=15,
    )
    assert purge_stu.status_code == 200, purge_stu.text
    assert purge_stu.json()["objectsRemoved"] >= 1
    assert not _minio_exists(fx["stu_key"]), "Student MinIO photo object was not deleted on purge"
    assert int(psql(f"SELECT count(*) FROM public.students WHERE id = {fx['s1']};")) == 0
    assert int(psql(f"SELECT count(*) FROM public.student_face_embeddings WHERE student_id = {fx['s1']};")) == 0

    # Soft delete + hard purge institution 1 -> verifies attendance session MinIO photo removed + tenant row gone
    assert _minio_exists(fx["sess_key"])
    sd_inst = requests.post(
        f"{BACKEND}/api/owner/trash",
        headers=owner_headers,
        json={"entityType": "INSTITUTION", "entityId": fx["t1"], "confirmName": fx["inst1"], "password": owner_pwd},
        timeout=15,
    )
    assert sd_inst.status_code == 200, sd_inst.text
    inst_trash_id = sd_inst.json()["items"][0]["id"]

    purge_inst = requests.post(
        f"{BACKEND}/api/owner/trash/{inst_trash_id}/purge",
        headers=owner_headers,
        json={"password": owner_pwd},
        timeout=15,
    )
    assert purge_inst.status_code == 200, purge_inst.text
    assert purge_inst.json()["objectsRemoved"] >= 1
    assert not _minio_exists(fx["sess_key"]), "Session MinIO photo object was not deleted on institution purge"
    assert int(psql(f"SELECT count(*) FROM public.tenants WHERE id = {fx['t1']};")) == 0

    # Audit log must contain OWNER_ITEM_PURGED with NO personal data
    audit_details = psql("SELECT summary::text FROM public.audit_log WHERE action = 'OWNER_ITEM_PURGED' ORDER BY id DESC LIMIT 2;")
    assert "RTC_First" not in audit_details
    assert "RTC_R_" not in audit_details
