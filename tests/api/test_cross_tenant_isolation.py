import os
import subprocess
import uuid
import pytest
import requests

BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")


def _psql(sql: str) -> str:
    proc = subprocess.run(
        ["docker", "compose", "exec", "-T", "postgres", "psql", "-U", "classsight", "-d", "classsight", "-t", "-A", "-v", "ON_ERROR_STOP=1", "-c", sql],
        capture_output=True,
        text=True,
        check=True,
    )
    return proc.stdout.strip()


def _login(username: str, password: str = "teacher123") -> dict:
    resp = requests.post(
        f"{BACKEND}/auth/login",
        json={"usernameOrEmail": username, "password": password},
        timeout=30,
    )
    resp.raise_for_status()
    data = resp.json()
    return {
        "token": data["token"],
        "headers": {"Authorization": f"Bearer {data['token']}"},
        "cookies": {"cs_access": resp.cookies.get("cs_access") or data["token"]},
        "user": data,
    }


def _cleanup_rtc():
    _psql("""
    DO $$
    DECLARE
        tid BIGINT;
    BEGIN
        SELECT id INTO tid FROM public.tenants WHERE slug = 'rtc-tenant-b';
        DELETE FROM public.erp_sync_audits WHERE actor LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.erp_sync_records WHERE actor LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.attendance_override_audit WHERE reason LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.attendance_disputes WHERE reason LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.late_capture_audit WHERE reason LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.attendance_records WHERE (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.attendance_sessions WHERE (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.student_leaves WHERE reason LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.teacher_leaves WHERE reason LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.class_sessions WHERE (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.timetable_slots WHERE (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.holidays WHERE name LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.academic_terms WHERE name LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.student_enrollments WHERE (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.student_face_embeddings WHERE (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.students WHERE roll_number LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.faculty_subject_assignments WHERE (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.cameras WHERE name LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.class_sections WHERE name LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.subjects WHERE code LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.rooms WHERE name LIKE 'RTC_%' OR (tid IS NOT NULL AND tenant_id = tid);
        -- B1c tables (tenant B rows + RTC_-email rows in any tenant, e.g. demo)
        DELETE FROM public.email_outbox WHERE tenant_id = tid OR to_address ILIKE 'rtc_%' OR payload->>'requesterEmail' ILIKE 'rtc_%';
        DELETE FROM public.email_verification_tokens WHERE tenant_id = tid;
        DELETE FROM public.password_reset_tokens WHERE tenant_id = tid;
        DELETE FROM public.invites WHERE tenant_id = tid OR email ILIKE 'rtc_%';
        DELETE FROM public.join_requests WHERE tenant_id = tid OR email ILIKE 'rtc_%';
        DELETE FROM public.auth_events WHERE username_attempted ILIKE 'rtc_%' OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.users
        WHERE username ILIKE 'rtc_%' OR email ILIKE 'rtc_%'
           OR (tid IS NOT NULL AND tenant_id = tid);
        DELETE FROM public.tenants WHERE name LIKE 'RTC_%' OR slug = 'rtc-tenant-b';
    END $$;
    """)


def _count_rtc_rows() -> int:
    out = _psql("""
    SELECT
      (SELECT count(*) FROM public.tenants WHERE name LIKE 'RTC_%' OR slug = 'rtc-tenant-b') +
      (SELECT count(*) FROM public.users WHERE username LIKE 'RTC_%') +
      (SELECT count(*) FROM public.rooms WHERE name LIKE 'RTC_%') +
      (SELECT count(*) FROM public.subjects WHERE code LIKE 'RTC_%') +
      (SELECT count(*) FROM public.class_sections WHERE name LIKE 'RTC_%') +
      (SELECT count(*) FROM public.students WHERE roll_number LIKE 'RTC_%') +
      (SELECT count(*) FROM public.cameras WHERE name LIKE 'RTC_%') +
      (SELECT count(*) FROM public.invites WHERE email ILIKE 'rtc_%') +
      (SELECT count(*) FROM public.join_requests WHERE email ILIKE 'rtc_%') +
      (SELECT count(*) FROM public.email_outbox WHERE to_address ILIKE 'rtc_%' OR payload->>'requesterEmail' ILIKE 'rtc_%');
    """)
    return int(out.splitlines()[-1].strip())


@pytest.fixture(scope="module")
def tenant_isolation_env():
    # Prove previous run cleaned up completely
    assert _count_rtc_rows() == 0, "Leftover RTC_ rows detected before fixture start"

    # Seed RTC_Tenant_B and fixture rows via SQL (dev/test only)
    ids_raw = _psql("""
    DO $$
    DECLARE
        pwd_hash TEXT;
        t_b BIGINT;
        u_teacher_b BIGINT;
        u_admin_b BIGINT;
        u_owner BIGINT;
        r_b BIGINT;
        c_b BIGINT;
        sub_b BIGINT;
        sec_b BIGINT;
        asgn_b BIGINT;
        stu_b BIGINT;
        term_b BIGINT;
        hol_b BIGINT;
        slot_b BIGINT;
        cs_b BIGINT;
        tl_b BIGINT;
        sl_b BIGINT;
        sess_b_rev BIGINT;
        sess_b_fin BIGINT;
        sess_b_test BIGINT;
        rec_b_fin BIGINT;
        disp_b BIGINT;
        erp_b BIGINT;
    BEGIN
        SELECT password INTO pwd_hash FROM public.users WHERE username = 'teacher';

        INSERT INTO public.tenants (name, slug, status, plan_key)
        VALUES ('RTC_Tenant_B', 'rtc-tenant-b', 'ACTIVE', 'advanced')
        RETURNING id INTO t_b;

        INSERT INTO public.users (username, password, full_name, email, role, enabled, must_change_password, tenant_id, email_verified, created_at)
        VALUES ('RTC_teacher_b', pwd_hash, 'RTC Teacher B', 'rtc_teacher_b@example.test', 'TEACHER', true, false, t_b, true, now())
        RETURNING id INTO u_teacher_b;

        INSERT INTO public.users (username, password, full_name, email, role, enabled, must_change_password, tenant_id, email_verified, created_at)
        VALUES ('RTC_admin_b', pwd_hash, 'RTC Admin B', 'rtc_admin_b@example.test', 'INSTITUTION_ADMIN', true, false, t_b, true, now())
        RETURNING id INTO u_admin_b;

        INSERT INTO public.users (username, password, full_name, email, role, enabled, must_change_password, tenant_id, email_verified, created_at)
        VALUES ('RTC_platform_owner', pwd_hash, 'RTC Platform Owner', 'rtc_owner@example.test', 'PLATFORM_OWNER', true, false, NULL, true, now())
        RETURNING id INTO u_owner;

        INSERT INTO public.rooms (name, building, floor, capacity, active, tenant_id, created_at)
        VALUES ('RTC_Room_B', 'RTC Building', 2, 30, true, t_b, now())
        RETURNING id INTO r_b;

        INSERT INTO public.cameras (name, room_id, status, stream_url, tenant_id, created_at)
        VALUES ('RTC_Cam_B', r_b, 'ONLINE', 'browser://webcam', t_b, now())
        RETURNING id INTO c_b;

        INSERT INTO public.subjects (code, name, description, active, tenant_id, created_at)
        VALUES ('RTC_SUB_B', 'RTC Subject B', 'Isolated Subject B', true, t_b, now())
        RETURNING id INTO sub_b;

        INSERT INTO public.class_sections (name, description, academic_year, active, tenant_id, created_at)
        VALUES ('RTC_Class_B', 'Isolated Class B', 2026, true, t_b, now())
        RETURNING id INTO sec_b;

        INSERT INTO public.faculty_subject_assignments (faculty_id, subject_id, class_section_id, active, tenant_id, created_at)
        VALUES (u_teacher_b, sub_b, sec_b, true, t_b, now())
        RETURNING id INTO asgn_b;

        INSERT INTO public.students (roll_number, first_name, last_name, active, class_section_id, consent_given, tenant_id, created_at)
        VALUES ('RTC_STU_B1', 'RTC', 'StudentB', true, sec_b, true, t_b, now())
        RETURNING id INTO stu_b;

        INSERT INTO public.student_enrollments (student_id, class_section_id, subject_id, active, tenant_id, created_at)
        VALUES (stu_b, sec_b, sub_b, true, t_b, now());

        INSERT INTO public.academic_terms (name, start_date, end_date, active, tenant_id, created_at)
        VALUES ('RTC_Term_B', CURRENT_DATE - 30, CURRENT_DATE + 60, true, t_b, now())
        RETURNING id INTO term_b;

        INSERT INTO public.holidays (term_id, date, name, tenant_id, created_at)
        VALUES (term_b, CURRENT_DATE + 10, 'RTC_Holiday_B', t_b, now())
        RETURNING id INTO hol_b;

        INSERT INTO public.timetable_slots (term_id, day_of_week, start_time, end_time, subject_id, class_section_id, teacher_id, room_id, active, tenant_id, created_at)
        VALUES (term_b, 1, '09:00:00', '10:00:00', sub_b, sec_b, u_teacher_b, r_b, true, t_b, now())
        RETURNING id INTO slot_b;

        INSERT INTO public.class_sessions (slot_id, date, start_time, end_time, subject_id, class_section_id, teacher_id, room_id, status, type, tenant_id, created_at)
        VALUES (slot_b, CURRENT_DATE, '09:00:00', '10:00:00', sub_b, sec_b, u_teacher_b, r_b, 'SCHEDULED', 'REGULAR', t_b, now())
        RETURNING id INTO cs_b;

        INSERT INTO public.teacher_leaves (teacher_id, from_date, to_date, reason, approved, tenant_id, created_at)
        VALUES (u_teacher_b, CURRENT_DATE + 1, CURRENT_DATE + 2, 'RTC_Leave_B', false, t_b, now())
        RETURNING id INTO tl_b;

        INSERT INTO public.student_leaves (student_id, leave_type, from_date, to_date, reason, status, tenant_id, created_at)
        VALUES (stu_b, 'MEDICAL', CURRENT_DATE + 1, CURRENT_DATE + 2, 'RTC_StudentLeave_B', 'PENDING', t_b, now())
        RETURNING id INTO sl_b;

        INSERT INTO public.attendance_sessions (faculty_id, room_id, camera_id, subject_id, class_section_id, status, session_type, started_at, unknown_faces_reviewed, tenant_id, created_at)
        VALUES (u_teacher_b, r_b, c_b, sub_b, sec_b, 'REVIEW_REQUIRED', 'ATTENDANCE', now(), false, t_b, now())
        RETURNING id INTO sess_b_rev;

        INSERT INTO public.attendance_records (session_id, student_id, status, review_status, recognition_state, tenant_id, created_at)
        VALUES (sess_b_rev, stu_b, 'REVIEW', 0, 'ABSENT_CANDIDATE', t_b, now());

        INSERT INTO public.attendance_sessions (faculty_id, room_id, camera_id, subject_id, class_section_id, status, session_type, started_at, ended_at, unknown_faces_reviewed, finalized_by, finalized_at, tenant_id, created_at)
        VALUES (u_teacher_b, r_b, c_b, sub_b, sec_b, 'FINALIZED', 'ATTENDANCE', now() - interval '1 hour', now(), true, u_teacher_b, now(), t_b, now())
        RETURNING id INTO sess_b_fin;

        INSERT INTO public.attendance_records (session_id, student_id, status, review_status, recognition_state, tenant_id, created_at)
        VALUES (sess_b_fin, stu_b, 'PRESENT', 1, 'RECOGNIZED', t_b, now())
        RETURNING id INTO rec_b_fin;

        INSERT INTO public.attendance_sessions (faculty_id, room_id, camera_id, subject_id, class_section_id, status, session_type, started_at, unknown_faces_reviewed, tenant_id, created_at)
        VALUES (u_teacher_b, r_b, c_b, sub_b, sec_b, 'OPEN', 'TEST', now(), false, t_b, now())
        RETURNING id INTO sess_b_test;

        INSERT INTO public.attendance_disputes (student_id, attendance_record_id, class_session_id, reason, status, tenant_id, created_at)
        VALUES (stu_b, rec_b_fin, cs_b, 'RTC_Dispute_B', 'PENDING', t_b, now())
        RETURNING id INTO disp_b;

        INSERT INTO public.attendance_override_audit (session_id, record_id, student_id, old_status, new_status, modified_by, reason, tenant_id, created_at)
        VALUES (sess_b_fin, rec_b_fin, stu_b, 'ABSENT', 'PRESENT', u_teacher_b, 'RTC_Audit_B', t_b, now());

        INSERT INTO public.erp_sync_records (session_id, status, attempt_count, actor, tenant_id, created_at, updated_at)
        VALUES (sess_b_fin, 'PENDING', 0, 'RTC_admin_b', t_b, now(), now())
        RETURNING id INTO erp_b;

        INSERT INTO public.erp_sync_audits (sync_record_id, from_status, to_status, actor, note, transitioned_at, tenant_id)
        VALUES (erp_b, NULL, 'PENDING', 'RTC_admin_b', 'RTC_Erp_Audit_B', now(), t_b);
    END $$;

    SELECT
      (SELECT id FROM public.tenants WHERE slug = 'rtc-tenant-b') || ',' ||
      (SELECT id FROM public.rooms WHERE name = 'RTC_Room_B') || ',' ||
      (SELECT id FROM public.cameras WHERE name = 'RTC_Cam_B') || ',' ||
      (SELECT id FROM public.subjects WHERE code = 'RTC_SUB_B') || ',' ||
      (SELECT id FROM public.class_sections WHERE name = 'RTC_Class_B') || ',' ||
      (SELECT id FROM public.faculty_subject_assignments WHERE tenant_id = (SELECT id FROM public.tenants WHERE slug = 'rtc-tenant-b') LIMIT 1) || ',' ||
      (SELECT id FROM public.students WHERE roll_number = 'RTC_STU_B1') || ',' ||
      (SELECT id FROM public.academic_terms WHERE name = 'RTC_Term_B') || ',' ||
      (SELECT id FROM public.holidays WHERE name = 'RTC_Holiday_B') || ',' ||
      (SELECT id FROM public.timetable_slots WHERE tenant_id = (SELECT id FROM public.tenants WHERE slug = 'rtc-tenant-b') LIMIT 1) || ',' ||
      (SELECT id FROM public.class_sessions WHERE tenant_id = (SELECT id FROM public.tenants WHERE slug = 'rtc-tenant-b') LIMIT 1) || ',' ||
      (SELECT id FROM public.teacher_leaves WHERE reason = 'RTC_Leave_B') || ',' ||
      (SELECT id FROM public.student_leaves WHERE reason = 'RTC_StudentLeave_B') || ',' ||
      (SELECT id FROM public.attendance_sessions WHERE tenant_id = (SELECT id FROM public.tenants WHERE slug = 'rtc-tenant-b') AND status = 'REVIEW_REQUIRED' LIMIT 1) || ',' ||
      (SELECT id FROM public.attendance_sessions WHERE tenant_id = (SELECT id FROM public.tenants WHERE slug = 'rtc-tenant-b') AND status = 'FINALIZED' LIMIT 1) || ',' ||
      (SELECT id FROM public.attendance_sessions WHERE tenant_id = (SELECT id FROM public.tenants WHERE slug = 'rtc-tenant-b') AND session_type = 'TEST' LIMIT 1) || ',' ||
      (SELECT id FROM public.attendance_records WHERE tenant_id = (SELECT id FROM public.tenants WHERE slug = 'rtc-tenant-b') AND status = 'PRESENT' LIMIT 1) || ',' ||
      (SELECT id FROM public.attendance_disputes WHERE reason = 'RTC_Dispute_B') || ',' ||
      (SELECT id FROM public.erp_sync_records WHERE actor = 'RTC_admin_b' LIMIT 1) || ',' ||
      (SELECT id FROM public.users WHERE username = 'RTC_teacher_b');
    """)

    demo_ids_raw = _psql("""
    SELECT
      (SELECT id FROM public.rooms WHERE tenant_id = 1 LIMIT 1) || ',' ||
      (SELECT id FROM public.cameras WHERE tenant_id = 1 LIMIT 1) || ',' ||
      (SELECT id FROM public.subjects WHERE tenant_id = 1 LIMIT 1) || ',' ||
      (SELECT id FROM public.class_sections WHERE tenant_id = 1 LIMIT 1) || ',' ||
      (SELECT id FROM public.faculty_subject_assignments WHERE tenant_id = 1 LIMIT 1) || ',' ||
      (SELECT id FROM public.students WHERE tenant_id = 1 LIMIT 1) || ',' ||
      (SELECT roll_number FROM public.students WHERE tenant_id = 1 LIMIT 1) || ',' ||
      (SELECT id FROM public.attendance_sessions WHERE tenant_id = 1 ORDER BY id LIMIT 1) || ',' ||
      (SELECT id FROM public.users WHERE username = 'teacher');
    """)

    b_vals = [int(x) for x in ids_raw.splitlines()[-1].split(",")]
    d_parts = demo_ids_raw.splitlines()[-1].split(",")

    env = {
        "demo_teacher": _login("teacher", "teacher123"),
        "demo_admin": _login("admin", "admin123"),
        "b_teacher": _login("RTC_teacher_b", "teacher123"),
        "b_admin": _login("RTC_admin_b", "teacher123"),
        "owner": _login("RTC_platform_owner", "teacher123"),
        "b": {
            "tenant_id": b_vals[0],
            "room_id": b_vals[1],
            "camera_id": b_vals[2],
            "subject_id": b_vals[3],
            "section_id": b_vals[4],
            "assignment_id": b_vals[5],
            "student_id": b_vals[6],
            "term_id": b_vals[7],
            "holiday_id": b_vals[8],
            "slot_id": b_vals[9],
            "class_session_id": b_vals[10],
            "teacher_leave_id": b_vals[11],
            "student_leave_id": b_vals[12],
            "sess_review_id": b_vals[13],
            "sess_fin_id": b_vals[14],
            "sess_test_id": b_vals[15],
            "record_fin_id": b_vals[16],
            "dispute_id": b_vals[17],
            "erp_record_id": b_vals[18],
            "teacher_id": b_vals[19],
        },
        "demo": {
            "room_id": int(d_parts[0]),
            "camera_id": int(d_parts[1]),
            "subject_id": int(d_parts[2]),
            "section_id": int(d_parts[3]),
            "assignment_id": int(d_parts[4]),
            "student_id": int(d_parts[5]),
            "roll_number": d_parts[6],
            "session_id": int(d_parts[7]),
            "teacher_id": int(d_parts[8]),
        },
    }

    try:
        yield env
    finally:
        _cleanup_rtc()
        assert _count_rtc_rows() == 0, "RTC_ cleanup failed!"


def test_auth_me_returns_tenant_and_role(tenant_isolation_env):
    demo_me = requests.get(f"{BACKEND}/auth/me", headers=tenant_isolation_env["demo_teacher"]["headers"], timeout=15)
    assert demo_me.status_code == 200
    assert demo_me.json()["role"] == "TEACHER"
    assert demo_me.json()["tenant"]["slug"] == "demo"
    assert demo_me.json()["tenant"]["name"] == "Demo Institution"

    b_me = requests.get(f"{BACKEND}/auth/me", headers=tenant_isolation_env["b_teacher"]["headers"], timeout=15)
    assert b_me.status_code == 200
    assert b_me.json()["role"] == "TEACHER"
    assert b_me.json()["tenant"]["id"] == tenant_isolation_env["b"]["tenant_id"]
    assert b_me.json()["tenant"]["name"] == "RTC_Tenant_B"
    assert b_me.json()["tenant"]["slug"] == "rtc-tenant-b"

    owner_me = requests.get(f"{BACKEND}/auth/me", headers=tenant_isolation_env["owner"]["headers"], timeout=15)
    assert owner_me.status_code == 200
    assert owner_me.json()["role"] == "PLATFORM_OWNER"
    assert owner_me.json()["tenant"] is None


def test_admin_catalog_endpoints_isolated(tenant_isolation_env):
    demo_admin = tenant_isolation_env["demo_admin"]["headers"]
    b_admin = tenant_isolation_env["b_admin"]["headers"]
    b = tenant_isolation_env["b"]
    d = tenant_isolation_env["demo"]

    # Lists contain only own tenant
    assert all(not r["name"].startswith("RTC_") for r in requests.get(f"{BACKEND}/admin/rooms", headers=demo_admin, timeout=15).json())
    assert all(r["name"].startswith("RTC_") for r in requests.get(f"{BACKEND}/admin/rooms", headers=b_admin, timeout=15).json())

    assert all(not s["code"].startswith("RTC_") for s in requests.get(f"{BACKEND}/admin/subjects", headers=demo_admin, timeout=15).json())
    assert all(s["code"].startswith("RTC_") for s in requests.get(f"{BACKEND}/admin/subjects", headers=b_admin, timeout=15).json())

    assert all(not c["name"].startswith("RTC_") for c in requests.get(f"{BACKEND}/admin/class-sections", headers=demo_admin, timeout=15).json())
    assert all(c["name"].startswith("RTC_") for c in requests.get(f"{BACKEND}/admin/class-sections", headers=b_admin, timeout=15).json())

    assert all(not c["name"].startswith("RTC_") for c in requests.get(f"{BACKEND}/admin/cameras", headers=demo_admin, timeout=15).json())
    assert all(c["name"].startswith("RTC_") for c in requests.get(f"{BACKEND}/admin/cameras", headers=b_admin, timeout=15).json())

    assert all(a["id"] != b["assignment_id"] for a in requests.get(f"{BACKEND}/admin/assignments", headers=demo_admin, timeout=15).json())
    assert all(a["id"] != d["assignment_id"] for a in requests.get(f"{BACKEND}/admin/assignments", headers=b_admin, timeout=15).json())

    assert all(not s["rollNumber"].startswith("RTC_") for s in requests.get(f"{BACKEND}/admin/students", headers=demo_admin, timeout=15).json())
    assert all(s["rollNumber"].startswith("RTC_") for s in requests.get(f"{BACKEND}/admin/students", headers=b_admin, timeout=15).json())

    # Cross-tenant ID mutations return 404 (both directions)
    assert requests.put(f"{BACKEND}/admin/rooms/{b['room_id']}", headers=demo_admin, json={"name": "Hijack"}, timeout=15).status_code == 404
    assert requests.delete(f"{BACKEND}/admin/rooms/{b['room_id']}", headers=demo_admin, timeout=15).status_code == 404
    assert requests.put(f"{BACKEND}/admin/rooms/{d['room_id']}", headers=b_admin, json={"name": "Hijack"}, timeout=15).status_code == 404
    assert requests.delete(f"{BACKEND}/admin/rooms/{d['room_id']}", headers=b_admin, timeout=15).status_code == 404

    assert requests.put(f"{BACKEND}/admin/subjects/{b['subject_id']}", headers=demo_admin, json={"code": "X", "name": "X"}, timeout=15).status_code == 404
    assert requests.delete(f"{BACKEND}/admin/subjects/{b['subject_id']}", headers=demo_admin, timeout=15).status_code == 404
    assert requests.put(f"{BACKEND}/admin/subjects/{d['subject_id']}", headers=b_admin, json={"code": "X", "name": "X"}, timeout=15).status_code == 404

    assert requests.put(f"{BACKEND}/admin/cameras/{b['camera_id']}", headers=demo_admin, json={"name": "Hijack", "roomId": d["room_id"]}, timeout=15).status_code == 404
    assert requests.delete(f"{BACKEND}/admin/cameras/{b['camera_id']}", headers=demo_admin, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/admin/cameras/{b['camera_id']}/test-connection", headers=demo_admin, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/admin/cameras", headers=demo_admin, json={"name": "Bad", "roomId": b["room_id"], "streamUrl": "browser://webcam"}, timeout=15).status_code == 404

    assert requests.post(f"{BACKEND}/admin/assignments", headers=demo_admin, json={"facultyId": b["teacher_id"], "subjectId": d["subject_id"], "classSectionId": d["section_id"]}, timeout=15).status_code == 404
    assert requests.put(f"{BACKEND}/admin/assignments/{b['assignment_id']}", headers=demo_admin, json={"facultyId": d["teacher_id"], "subjectId": d["subject_id"], "classSectionId": d["section_id"], "active": False}, timeout=15).status_code == 404
    assert requests.delete(f"{BACKEND}/admin/assignments/{b['assignment_id']}", headers=demo_admin, timeout=15).status_code == 404

    assert requests.post(f"{BACKEND}/admin/students", headers=demo_admin, json={"rollNumber": "RTC_BAD", "firstName": "X", "lastName": "Y", "classSectionId": b["section_id"]}, timeout=15).status_code == 404


def test_shared_and_teacher_and_students_endpoints_isolated(tenant_isolation_env):
    demo_t = tenant_isolation_env["demo_teacher"]["headers"]
    b_t = tenant_isolation_env["b_teacher"]["headers"]
    b = tenant_isolation_env["b"]
    d = tenant_isolation_env["demo"]

    # Shared /api/*
    assert all(not r["name"].startswith("RTC_") for r in requests.get(f"{BACKEND}/api/rooms", headers=demo_t, timeout=15).json())
    assert all(r["name"].startswith("RTC_") for r in requests.get(f"{BACKEND}/api/rooms", headers=b_t, timeout=15).json())
    assert all(not c["name"].startswith("RTC_") for c in requests.get(f"{BACKEND}/api/cameras", headers=demo_t, timeout=15).json())
    assert all(c["name"].startswith("RTC_") for c in requests.get(f"{BACKEND}/api/cameras", headers=b_t, timeout=15).json())
    assert all(not s["name"].startswith("RTC_") for s in requests.get(f"{BACKEND}/api/class-sections", headers=demo_t, timeout=15).json())
    assert all(s["name"].startswith("RTC_") for s in requests.get(f"{BACKEND}/api/class-sections", headers=b_t, timeout=15).json())

    # /teacher/assignments
    assert all(a["id"] != b["assignment_id"] for a in requests.get(f"{BACKEND}/teacher/assignments", headers=demo_t, timeout=15).json())
    assert all(a["id"] != d["assignment_id"] for a in requests.get(f"{BACKEND}/teacher/assignments", headers=b_t, timeout=15).json())

    # /students
    assert all(not s["rollNumber"].startswith("RTC_") for s in requests.get(f"{BACKEND}/students", headers=demo_t, timeout=15).json())
    assert all(s["rollNumber"].startswith("RTC_") for s in requests.get(f"{BACKEND}/students", headers=b_t, timeout=15).json())
    assert requests.get(f"{BACKEND}/students?classSectionId={b['section_id']}", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/students?classSectionId={d['section_id']}", headers=b_t, timeout=15).status_code == 404

    assert requests.get(f"{BACKEND}/students/{b['student_id']}/photo", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/students/{d['student_id']}/photo", headers=b_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/students/{b['student_id']}/enrollment-status", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/students/{d['student_id']}/enrollment-status", headers=b_t, timeout=15).status_code == 404
    assert requests.put(f"{BACKEND}/students/{b['student_id']}", headers=demo_t, json={"name": "X", "rollNumber": "X", "classSectionId": d["section_id"]}, timeout=15).status_code == 404
    assert requests.delete(f"{BACKEND}/students/{b['student_id']}", headers=demo_t, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/students/classes/{b['section_id']}/replace", headers=demo_t, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/students/classes", headers=demo_t, json={"name": "RTC_TMP", "subjectId": b["subject_id"], "roomId": d["room_id"], "academicYear": 2026}, timeout=15).status_code == 404


def test_sessions_review_and_thymeleaf_isolated(tenant_isolation_env):
    demo_t = tenant_isolation_env["demo_teacher"]
    b_t = tenant_isolation_env["b_teacher"]
    b = tenant_isolation_env["b"]
    d = tenant_isolation_env["demo"]

    # /api/attendance-sessions
    demo_sessions = requests.get(f"{BACKEND}/api/attendance-sessions/my-sessions", headers=demo_t["headers"], timeout=15).json()
    b_sessions = requests.get(f"{BACKEND}/api/attendance-sessions/my-sessions", headers=b_t["headers"], timeout=15).json()
    assert all(s["id"] not in (b["sess_review_id"], b["sess_fin_id"]) for s in demo_sessions)
    assert all(s["id"] != d["session_id"] for s in b_sessions)

    assert requests.get(f"{BACKEND}/api/attendance-sessions/{b['sess_review_id']}", headers=demo_t["headers"], timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/api/attendance-sessions/{d['session_id']}", headers=b_t["headers"], timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/api/attendance-sessions/{b['sess_review_id']}/status", headers=demo_t["headers"], timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/api/attendance-sessions/{b['sess_review_id']}/transition?newStatus=CANCELLED", headers=demo_t["headers"], timeout=15).status_code == 404
    assert requests.delete(f"{BACKEND}/api/attendance-sessions/{b['sess_test_id']}", headers=demo_t["headers"], timeout=15).status_code == 404

    # Review & finalize + photo + Thymeleaf /review/{id}
    assert requests.get(f"{BACKEND}/api/attendance-sessions/{b['sess_review_id']}/review", headers=demo_t["headers"], timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/api/attendance-sessions/{d['session_id']}/review", headers=b_t["headers"], timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/api/attendance-sessions/{b['sess_review_id']}/review/photo", headers=demo_t["headers"], timeout=15).status_code == 404
    assert requests.post(
        f"{BACKEND}/api/attendance-sessions/{b['sess_review_id']}/review",
        headers=demo_t["headers"],
        json={"decisions": [{"studentId": b["student_id"], "decision": "PRESENT"}]},
        timeout=15,
    ).status_code == 404
    assert requests.get(f"{BACKEND}/review/{b['sess_review_id']}", cookies=demo_t["cookies"], timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/review/{d['session_id']}", cookies=b_t["cookies"], timeout=15).status_code == 404
    # Own-tenant review still works
    assert requests.get(f"{BACKEND}/api/attendance-sessions/{b['sess_review_id']}/review", headers=b_t["headers"], timeout=15).status_code == 200
    assert requests.get(f"{BACKEND}/review/{b['sess_review_id']}", cookies=b_t["cookies"], timeout=15).status_code == 200


def test_analytics_exports_disputes_erp_capture_timetable_student_isolated(tenant_isolation_env):
    demo_t = tenant_isolation_env["demo_teacher"]["headers"]
    demo_admin = tenant_isolation_env["demo_admin"]["headers"]
    b_t = tenant_isolation_env["b_teacher"]["headers"]
    b_admin = tenant_isolation_env["b_admin"]["headers"]
    b = tenant_isolation_env["b"]
    d = tenant_isolation_env["demo"]

    # Analytics + PDF/XLSX exports
    assert requests.get(f"{BACKEND}/api/analytics/attendance?subjectId={b['subject_id']}&classSectionId={b['section_id']}", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/api/analytics/attendance/report.pdf?subjectId={b['subject_id']}&classSectionId={b['section_id']}", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/api/analytics/attendance/report.xlsx?subjectId={b['subject_id']}&classSectionId={b['section_id']}", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/api/analytics/assignment/{b['assignment_id']}", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/api/analytics/assignment/{b['assignment_id']}/pdf", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/api/analytics/assignment/{b['assignment_id']}/xlsx", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/api/analytics/assignment/{d['assignment_id']}", headers=b_t, timeout=15).status_code == 404
    assert all(row["subjectId"] != b["subject_id"] for row in requests.get(f"{BACKEND}/api/analytics/all", headers=demo_t, timeout=15).json())
    assert all(row["subjectId"] != d["subject_id"] for row in requests.get(f"{BACKEND}/api/analytics/all", headers=b_t, timeout=15).json())

    # Disputes, audit, student leaves
    assert all(x["id"] != b["dispute_id"] for x in requests.get(f"{BACKEND}/api/disputes", headers=demo_t, timeout=15).json())
    assert requests.put(f"{BACKEND}/api/disputes/{b['dispute_id']}/resolve", headers=demo_t, json={"status": "APPROVED"}, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/api/disputes/{b['dispute_id']}/resolve", headers=demo_t, json={"decision": "APPROVED"}, timeout=15).status_code == 404
    assert all(x.get("rollNumber") != "RTC_STU_B1" for x in requests.get(f"{BACKEND}/api/disputes/audit", headers=demo_t, timeout=15).json())
    assert all(x["id"] != b["student_leave_id"] for x in requests.get(f"{BACKEND}/api/student-leaves", headers=demo_t, timeout=15).json())
    assert requests.put(f"{BACKEND}/api/student-leaves/{b['student_leave_id']}/approve", headers=demo_t, json={"approved": True}, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/api/attendance-sessions/{b['sess_fin_id']}/audit", headers=demo_t, timeout=15).status_code == 404

    # Timetable
    assert all(s["id"] != b["class_session_id"] for s in requests.get(f"{BACKEND}/api/timetable/today", headers=demo_admin, timeout=15).json())
    assert all(s["id"] != b["class_session_id"] for s in requests.get(f"{BACKEND}/api/timetable/dashboard/today", headers=demo_admin, timeout=15).json()["sessions"])
    assert requests.post(f"{BACKEND}/api/timetable/sessions/{b['class_session_id']}/cancel", headers=demo_admin, json={"reason": "Hijack"}, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/api/timetable/sessions/{b['class_session_id']}/substitute", headers=demo_admin, json={"substituteId": d["teacher_id"]}, timeout=15).status_code == 404
    assert all(t["name"] != "RTC_Term_B" for t in requests.get(f"{BACKEND}/api/timetable/terms", headers=demo_admin, timeout=15).json())
    assert all(l["id"] != b["teacher_leave_id"] for l in requests.get(f"{BACKEND}/api/timetable/leaves", headers=demo_admin, timeout=15).json())
    assert requests.put(f"{BACKEND}/api/timetable/leaves/{b['teacher_leave_id']}/approve", headers=demo_admin, timeout=15).status_code == 404
    assert all(s["id"] != b["slot_id"] for s in requests.get(f"{BACKEND}/api/timetable/slots", headers=demo_admin, timeout=15).json())
    assert requests.delete(f"{BACKEND}/api/timetable/slots/{b['slot_id']}", headers=demo_admin, timeout=15).status_code == 404
    assert all(t["username"] != "RTC_teacher_b" for t in requests.get(f"{BACKEND}/api/timetable/teachers", headers=demo_admin, timeout=15).json())
    assert all(h["id"] != b["holiday_id"] for h in requests.get(f"{BACKEND}/api/timetable/holidays", headers=demo_admin, timeout=15).json())
    assert requests.delete(f"{BACKEND}/api/timetable/holidays/{b['holiday_id']}", headers=demo_admin, timeout=15).status_code == 404

    # Capture & multi-shot
    assert requests.post(f"{BACKEND}/capture/from-camera", headers=demo_t, json={"roomId": b["room_id"], "cameraId": b["camera_id"], "assignmentId": b["assignment_id"]}, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/capture/multi-shot/start?roomId={b['room_id']}&cameraId={b['camera_id']}&assignmentId={b['assignment_id']}", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/capture/multi-shot/{b['sess_review_id']}/status", headers=demo_t, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/capture/multi-shot/{b['sess_review_id']}/finalise", headers=demo_t, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/capture/multi-shot/{b['sess_test_id']}/cancel", headers=demo_t, timeout=15).status_code == 404

    # ERP
    assert requests.post(f"{BACKEND}/admin/erp/validate", headers=demo_admin, json={"sessionIds": [b["sess_fin_id"]]}, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/admin/erp/export", headers=demo_admin, json={"sessionIds": [b["sess_fin_id"]]}, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/admin/erp/sync", headers=demo_admin, json={"sessionIds": [b["sess_fin_id"]]}, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/admin/erp/mock/SUCCESS/{b['sess_fin_id']}", headers=demo_admin, timeout=15).status_code == 404
    assert all(r["id"] != b["erp_record_id"] for r in requests.get(f"{BACKEND}/admin/erp/sync-records", headers=demo_admin, timeout=15).json())
    assert requests.get(f"{BACKEND}/admin/erp/sync-records/{b['erp_record_id']}/audit", headers=demo_admin, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/admin/erp/sync-records/{b['erp_record_id']}/audit", headers=b_admin, timeout=15).status_code == 200

    # Student portal
    assert requests.get(f"{BACKEND}/student/profile?rollNumber=RTC_STU_B1", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/student/profile?rollNumber={d['roll_number']}", headers=b_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/student/attendance?rollNumber=RTC_STU_B1", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/student/summary?rollNumber=RTC_STU_B1", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/student/timetable?rollNumber=RTC_STU_B1", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/student/disputes?rollNumber=RTC_STU_B1", headers=demo_t, timeout=15).status_code == 404
    assert requests.get(f"{BACKEND}/student/leaves?rollNumber=RTC_STU_B1", headers=demo_t, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/student/disputes", headers=demo_t, json={"recordId": b["record_fin_id"], "reason": "Hijack"}, timeout=15).status_code == 404

    # PLATFORM_OWNER has NO implicit cross-tenant bypass (403 on role-restricted endpoints)
    owner_headers = tenant_isolation_env["owner"]["headers"]
    assert requests.get(f"{BACKEND}/admin/rooms", headers=owner_headers, timeout=15).status_code == 403
    assert requests.get(f"{BACKEND}/students", headers=owner_headers, timeout=15).status_code == 403
    assert requests.get(f"{BACKEND}/api/attendance-sessions/{b['sess_review_id']}", headers=owner_headers, timeout=15).status_code == 403


def test_admin_invites_and_join_requests_isolated(tenant_isolation_env):
    """B1c: /admin/invites and /admin/join-requests must be tenant-scoped —
    lists show only own rows and foreign-tenant ids return 404."""
    # Fresh sessions (access tokens may have aged during earlier tests).
    demo_admin = _login("admin", "admin123")["headers"]
    b_admin = _login("RTC_admin_b", "teacher123")["headers"]

    # --- Invites: create one in each tenant ---
    demo_invite = requests.post(
        f"{BACKEND}/admin/invites", headers=demo_admin,
        json={"email": "RTC_xt_invite_demo@example.test", "role": "TEACHER"}, timeout=15)
    assert demo_invite.status_code == 201
    demo_invite_id = demo_invite.json()["id"]

    b_invite = requests.post(
        f"{BACKEND}/admin/invites", headers=b_admin,
        json={"email": "RTC_xt_invite_b@example.test", "role": "TEACHER"}, timeout=15)
    assert b_invite.status_code == 201
    b_invite_id = b_invite.json()["id"]

    # Foreign-tenant id operations -> 404 (both directions)
    assert requests.delete(f"{BACKEND}/admin/invites/{b_invite_id}", headers=demo_admin, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/admin/invites/{b_invite_id}/resend", headers=demo_admin, timeout=15).status_code == 404
    assert requests.delete(f"{BACKEND}/admin/invites/{demo_invite_id}", headers=b_admin, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/admin/invites/{demo_invite_id}/resend", headers=b_admin, timeout=15).status_code == 404

    # Lists contain only own tenant's invites
    demo_ids = {i["id"] for i in requests.get(f"{BACKEND}/admin/invites", headers=demo_admin, timeout=15).json()}
    b_ids = {i["id"] for i in requests.get(f"{BACKEND}/admin/invites", headers=b_admin, timeout=15).json()}
    assert demo_invite_id in demo_ids and b_invite_id not in demo_ids
    assert b_invite_id in b_ids and demo_invite_id not in b_ids

    # Same-tenant revoke still works (positive control, then cleanup via fixture)
    assert requests.delete(f"{BACKEND}/admin/invites/{demo_invite_id}", headers=demo_admin, timeout=15).status_code == 200
    assert requests.delete(f"{BACKEND}/admin/invites/{b_invite_id}", headers=b_admin, timeout=15).status_code == 200

    # --- Join requests: one pending in each tenant ---
    for slug, email, role in (("demo", "RTC_xt_join_demo@example.test", "TEACHER"),
                              ("rtc-tenant-b", "RTC_xt_join_b@example.test", "STUDENT")):
        resp = requests.post(f"{BACKEND}/auth/join-request",
                             json={"slug": slug, "name": "RTC XT Joiner",
                                   "email": email, "requestedRole": role}, timeout=15)
        assert resp.status_code == 202

    demo_jr = requests.get(f"{BACKEND}/admin/join-requests", headers=demo_admin, timeout=15).json()
    b_jr = requests.get(f"{BACKEND}/admin/join-requests", headers=b_admin, timeout=15).json()
    # Emails are normalized to lowercase server-side.
    demo_rows = [r for r in demo_jr if r["email"].lower() == "rtc_xt_join_demo@example.test"]
    b_rows = [r for r in b_jr if r["email"].lower() == "rtc_xt_join_b@example.test"]
    assert len(demo_rows) == 1 and len(b_rows) == 1
    assert all(r["email"].lower() != "rtc_xt_join_b@example.test" for r in demo_jr)
    assert all(r["email"].lower() != "rtc_xt_join_demo@example.test" for r in b_jr)
    demo_jr_id, b_jr_id = demo_rows[0]["id"], b_rows[0]["id"]

    # Foreign-tenant approve/reject -> 404 (both directions)
    assert requests.post(f"{BACKEND}/admin/join-requests/{b_jr_id}/approve", headers=demo_admin, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/admin/join-requests/{b_jr_id}/reject", headers=demo_admin,
                         json={"note": "x"}, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/admin/join-requests/{demo_jr_id}/approve", headers=b_admin, timeout=15).status_code == 404
    assert requests.post(f"{BACKEND}/admin/join-requests/{demo_jr_id}/reject", headers=b_admin,
                         json={"note": "x"}, timeout=15).status_code == 404

    # Same-tenant decisions still work (approve creates+emails an invite)
    ok_b = requests.post(f"{BACKEND}/admin/join-requests/{b_jr_id}/approve", headers=b_admin, timeout=15)
    assert ok_b.status_code == 200 and ok_b.json()["status"] == "APPROVED"
    ok_d = requests.post(f"{BACKEND}/admin/join-requests/{demo_jr_id}/reject", headers=demo_admin,
                         json={"note": "RTC xt reject"}, timeout=15)
    assert ok_d.status_code == 200 and ok_d.json()["status"] == "REJECTED"
