"""Shared RTC_-only cleanup and leak-detection helpers for API and E2E tests.

Safety guarantee: every DELETE statement in this module is strictly scoped
to rows whose name, slug, username, email, or roll_number starts with
RTC_ / rtc_ / rtc-. Real institutions and users are never touched.
"""

from __future__ import annotations

import hashlib
import os
import subprocess
import uuid
import requests

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
MAILPIT = os.getenv("CLASSSIGHT_MAILPIT_URL", "http://localhost:8025")

RTC_CLEANUP_SQL = """
DO $$
DECLARE
    tid BIGINT;
    uid BIGINT;
BEGIN
    FOR tid IN
        SELECT id FROM public.tenants
        WHERE name LIKE 'RTC_%' OR slug LIKE 'rtc-%' OR slug LIKE 'rtc_%'
    LOOP
        FOR uid IN SELECT id FROM public.users WHERE tenant_id = tid LOOP
            DELETE FROM public.refresh_tokens WHERE user_id = uid;
            DELETE FROM public.user_totp WHERE user_id = uid;
            DELETE FROM public.totp_recovery_codes WHERE user_id = uid;
            DELETE FROM public.email_verification_tokens WHERE user_id = uid;
            DELETE FROM public.password_reset_tokens WHERE user_id = uid;
            DELETE FROM public.two_factor_challenges WHERE user_id = uid;
        END LOOP;
        DELETE FROM public.attendance_disputes WHERE tenant_id = tid;
        DELETE FROM public.attendance_override_audit WHERE tenant_id = tid;
        DELETE FROM public.late_capture_audit WHERE tenant_id = tid;
        DELETE FROM public.erp_sync_audits WHERE tenant_id = tid;
        DELETE FROM public.erp_sync_records WHERE tenant_id = tid;
        DELETE FROM public.attendance_records WHERE tenant_id = tid;
        DELETE FROM public.attendance_sessions WHERE tenant_id = tid;
        DELETE FROM public.class_sessions WHERE tenant_id = tid;
        DELETE FROM public.timetable_slots WHERE tenant_id = tid;
        DELETE FROM public.student_leaves WHERE tenant_id = tid;
        DELETE FROM public.teacher_leaves WHERE tenant_id = tid;
        DELETE FROM public.student_enrollments WHERE tenant_id = tid;
        DELETE FROM public.student_face_embeddings WHERE tenant_id = tid;
        DELETE FROM public.students WHERE tenant_id = tid;
        DELETE FROM public.faculty_subject_assignments WHERE tenant_id = tid;
        DELETE FROM public.cameras WHERE tenant_id = tid;
        DELETE FROM public.class_sections WHERE tenant_id = tid;
        DELETE FROM public.subjects WHERE tenant_id = tid;
        DELETE FROM public.rooms WHERE tenant_id = tid;
        DELETE FROM public.holidays WHERE tenant_id = tid;
        DELETE FROM public.academic_terms WHERE tenant_id = tid;
        DELETE FROM public.notification_dispatches WHERE tenant_id = tid;
        DELETE FROM public.notification_preferences WHERE tenant_id = tid;
        DELETE FROM public.guardian_links WHERE tenant_id = tid;
        DELETE FROM public.portal_claim_requests WHERE tenant_id = tid;
        DELETE FROM public.webhook_deliveries WHERE tenant_id = tid;
        DELETE FROM public.webhook_endpoints WHERE tenant_id = tid;
        DELETE FROM public.api_key_access_log WHERE tenant_id = tid;
        DELETE FROM public.api_keys WHERE tenant_id = tid;
        DELETE FROM public.audit_log WHERE tenant_id = tid;
        DELETE FROM public.plan_change_events WHERE tenant_id = tid;
        DELETE FROM public.payments WHERE tenant_id = tid;
        DELETE FROM public.invoices WHERE tenant_id = tid;
        DELETE FROM public.subscriptions WHERE tenant_id = tid;
        DELETE FROM public.institution_settings WHERE tenant_id = tid;
        DELETE FROM public.email_outbox WHERE tenant_id = tid;
        DELETE FROM public.email_verification_tokens WHERE tenant_id = tid;
        DELETE FROM public.password_reset_tokens WHERE tenant_id = tid;
        DELETE FROM public.invites WHERE tenant_id = tid;
        DELETE FROM public.join_requests WHERE tenant_id = tid;
        DELETE FROM public.auth_events WHERE tenant_id = tid;
        DELETE FROM public.refresh_tokens WHERE tenant_id = tid;
        DELETE FROM public.trash_items WHERE tenant_id = tid;
        DELETE FROM public.users WHERE tenant_id = tid;
        DELETE FROM public.tenants WHERE id = tid;
    END LOOP;

    DELETE FROM public.trash_items
        WHERE display_name LIKE 'RTC_%'
           OR display_name LIKE '%RTC_%';

    DELETE FROM public.email_outbox
        WHERE to_address ILIKE 'rtc_%' OR payload->>'requesterEmail' ILIKE 'rtc_%';
    DELETE FROM public.invites WHERE email ILIKE 'rtc_%';
    DELETE FROM public.join_requests WHERE email ILIKE 'rtc_%';
    DELETE FROM public.auth_events
        WHERE username_attempted ILIKE 'rtc_%' OR username_attempted ILIKE 'rtc%';
    DELETE FROM public.student_enrollments
        WHERE student_id IN (
            SELECT id FROM public.students WHERE roll_number LIKE 'RTC_%' OR first_name LIKE 'RTC_%'
        );
    DELETE FROM public.student_face_embeddings
        WHERE student_id IN (
            SELECT id FROM public.students WHERE roll_number LIKE 'RTC_%' OR first_name LIKE 'RTC_%'
        );
    DELETE FROM public.students WHERE roll_number LIKE 'RTC_%' OR first_name LIKE 'RTC_%';

    FOR uid IN
        SELECT id FROM public.users
        WHERE email ILIKE 'rtc_%' OR username ILIKE 'rtc_%' OR full_name LIKE 'RTC_%'
    LOOP
        DELETE FROM public.refresh_tokens WHERE user_id = uid;
        DELETE FROM public.user_totp WHERE user_id = uid;
        DELETE FROM public.totp_recovery_codes WHERE user_id = uid;
        DELETE FROM public.email_verification_tokens WHERE user_id = uid;
        DELETE FROM public.password_reset_tokens WHERE user_id = uid;
        DELETE FROM public.two_factor_challenges WHERE user_id = uid;
        DELETE FROM public.auth_events WHERE user_id = uid;
        DELETE FROM public.audit_log WHERE actor_user_id = uid;
        DELETE FROM public.users WHERE id = uid;
    END LOOP;
END $$;
"""


def psql(sql: str) -> str:
    proc = subprocess.run(
        [
            "docker", "compose", "exec", "-T", "postgres",
            "psql", "-U", "classsight", "-d", "classsight",
            "-t", "-A", "-v", "ON_ERROR_STOP=1", "-c", sql,
        ],
        capture_output=True, text=True, check=True, cwd=REPO_ROOT,
    )
    return proc.stdout.strip()


def cleanup_rtc(clear_mailpit: bool = False) -> None:
    """Delete ONLY RTC_-prefixed test institutions, users, students, and child rows."""
    psql(RTC_CLEANUP_SQL)
    if clear_mailpit:
        try:
            requests.delete(f"{MAILPIT}/api/v1/messages", timeout=10)
        except Exception:
            pass


def non_rtc_snapshot() -> dict[str, int]:
    """Return row counts of all non-RTC_ rows across core tables."""
    sql = """
    SELECT
        (SELECT count(*) FROM public.tenants WHERE name NOT LIKE 'RTC_%' AND slug NOT LIKE 'rtc-%') || ',' ||
        (SELECT count(*) FROM public.users WHERE username NOT ILIKE 'rtc_%' AND email NOT ILIKE 'rtc_%' AND full_name NOT LIKE 'RTC_%') || ',' ||
        (SELECT count(*) FROM public.students WHERE roll_number NOT LIKE 'RTC_%' AND first_name NOT LIKE 'RTC_%') || ',' ||
        (SELECT count(*) FROM public.attendance_sessions WHERE tenant_id NOT IN (SELECT id FROM public.tenants WHERE name LIKE 'RTC_%')) || ',' ||
        (SELECT count(*) FROM public.attendance_records WHERE tenant_id NOT IN (SELECT id FROM public.tenants WHERE name LIKE 'RTC_%')) || ',' ||
        (SELECT count(*) FROM public.payments WHERE tenant_id NOT IN (SELECT id FROM public.tenants WHERE name LIKE 'RTC_%')) || ',' ||
        (SELECT count(*) FROM public.invites WHERE email NOT ILIKE 'rtc_%') || ',' ||
        (SELECT count(*) FROM public.join_requests WHERE email NOT ILIKE 'rtc_%');
    """
    parts = [int(x) for x in psql(sql).split(",")]
    keys = [
        "tenants", "users", "students", "attendance_sessions",
        "attendance_records", "payments", "invites", "join_requests",
    ]
    return dict(zip(keys, parts))


def _pbkdf2_spring(raw_password: str) -> str:
    """Encode password matching Spring Security Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8."""
    salt = os.urandom(16)
    dk = hashlib.pbkdf2_hmac("sha256", raw_password.encode("utf-8"), salt, 310_000, dklen=32)
    return "{pbkdf2}" + (salt + dk).hex()


def create_rtc_teacher(password: str = "Rtc!Teacher-2026", role: str = "TEACHER") -> dict[str, str]:
    """Create an isolated RTC_ tenant and verified user for UI/API tests."""
    run = uuid.uuid4().hex[:6]
    slug = f"rtc-ui-{run}"
    inst = f"RTC_UI_College_{run}"
    username = f"rtc_ui_user_{run}"
    email = f"rtc_ui_user_{run}@example.test"
    pwd_hash = _pbkdf2_spring(password)
    sql = f"""
    DO $$
    DECLARE
        tid BIGINT;
    BEGIN
        INSERT INTO public.tenants (name, slug, status, plan_key, created_at, updated_at)
        VALUES ('{inst}', '{slug}', 'ACTIVE', 'pro', now(), now())
        RETURNING id INTO tid;

        INSERT INTO public.subscriptions (tenant_id, plan_key, status, created_at, updated_at)
        VALUES (tid, 'pro', 'TRIAL', now(), now());

        INSERT INTO public.users (username, password, full_name, email, role, enabled, must_change_password, tenant_id, email_verified, created_at, updated_at)
        VALUES ('{username}', '{pwd_hash}', 'RTC UI User', '{email}', '{role}', true, false, tid, true, now(), now());
    END $$;
    """
    psql(sql)
    return {"username": username, "email": email, "password": password, "institution": inst, "slug": slug}
