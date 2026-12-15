"""Phase 4 API tests: Owner logs, filters, CSV export, Clear logs, permanent purge row, retention job."""

from __future__ import annotations

import os
import sys
import uuid

import pytest
import requests

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from rtc_cleanup import cleanup_rtc, create_rtc_teacher, psql  # noqa: E402
from api.test_owner_console import _owner_login, _read_owner_credentials  # noqa: E402

BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")


def test_non_owner_gets_403_on_logs_endpoints():
    cleanup_rtc()
    teacher = create_rtc_teacher(role="TEACHER")
    try:
        login = requests.post(
            f"{BACKEND}/auth/login",
            json={"usernameOrEmail": teacher["username"], "password": teacher["password"]},
            timeout=15,
        )
        assert login.status_code == 200
        h = {"Authorization": f"Bearer {login.json()['token']}"}
        for method, path, body in [
            ("GET", "/api/owner/logs?type=AUDIT_LOG", None),
            ("GET", "/api/owner/logs/export.csv?type=AUDIT_LOG", None),
            ("POST", "/api/owner/logs/clear/preview", {"logType": "EMAIL_OUTBOX", "cutoffMode": "30d"}),
            ("POST", "/api/owner/logs/clear", {"logType": "EMAIL_OUTBOX", "cutoffMode": "30d", "password": "x"}),
            ("GET", "/api/owner/logs/retention", None),
            ("PUT", "/api/owner/logs/retention", {"logType": "EMAIL_OUTBOX", "retentionDays": 90}),
            ("POST", "/api/owner/logs/retention/run", None),
        ]:
            r = requests.request(method, f"{BACKEND}{path}", headers=h, json=body, timeout=15)
            assert r.status_code == 403, f"{method} {path} -> {r.status_code}"
    finally:
        cleanup_rtc()


def test_clear_logs_preview_equals_deleted_and_purge_row_survives_second_purge():
    owner = _owner_login()
    owner_pwd, _ = _read_owner_credentials()
    run = uuid.uuid4().hex[:6]

    # Seed old (120d) and recent (1d) RTC_ email_outbox rows
    psql(f"""
        INSERT INTO public.email_outbox (to_address, template, payload, channel, status, attempts, created_at)
        VALUES
          ('rtc_old1_{run}@example.test', 'VERIFY', '{{}}'::jsonb, 'EMAIL', 'SENT', 1, now() - interval '120 days'),
          ('rtc_old2_{run}@example.test', 'VERIFY', '{{}}'::jsonb, 'EMAIL', 'SENT', 1, now() - interval '120 days'),
          ('rtc_new1_{run}@example.test', 'VERIFY', '{{}}'::jsonb, 'EMAIL', 'SENT', 1, now() - interval '1 day');
    """)

    try:
        # Preview 90d cutoff on EMAIL_OUTBOX
        prev = requests.post(
            f"{BACKEND}/api/owner/logs/clear/preview",
            headers=owner,
            json={"logType": "EMAIL_OUTBOX", "cutoffMode": "90d"},
            timeout=15,
        )
        assert prev.status_code == 200, prev.text
        preview_count = prev.json()["count"]
        assert preview_count >= 2

        # CSV export works
        csv_r = requests.get(
            f"{BACKEND}/api/owner/logs/export.csv?type=EMAIL_OUTBOX&actor=rtc_old1_{run}",
            headers=owner,
            timeout=15,
        )
        assert csv_r.status_code == 200
        assert f"rtc_old1_{run}" in csv_r.text

        # Wrong password refused (401)
        bad_pw = requests.post(
            f"{BACKEND}/api/owner/logs/clear",
            headers=owner,
            json={"logType": "EMAIL_OUTBOX", "cutoffMode": "90d", "password": "wrong"},
            timeout=15,
        )
        assert bad_pw.status_code == 401

        # Clear 90d cutoff -> deletedCount == preview_count, recent row survives
        clr = requests.post(
            f"{BACKEND}/api/owner/logs/clear",
            headers=owner,
            json={"logType": "EMAIL_OUTBOX", "cutoffMode": "90d", "password": owner_pwd},
            timeout=15,
        )
        assert clr.status_code == 200, clr.text
        assert clr.json()["deletedCount"] == preview_count
        assert int(psql(f"SELECT count(*) FROM public.email_outbox WHERE to_address = 'rtc_new1_{run}@example.test';")) == 1
        assert int(psql(f"SELECT count(*) FROM public.email_outbox WHERE to_address LIKE 'rtc_old%_{run}@example.test';")) == 0

        # Permanent purge row exists in audit_log
        purges_before = int(psql("SELECT count(*) FROM public.audit_log WHERE action = 'OWNER_LOGS_PURGED';"))
        assert purges_before >= 1

        # Clearing ALL AUDIT_LOG without CLEAR ALL phrase -> 400
        bad_phrase = requests.post(
            f"{BACKEND}/api/owner/logs/clear",
            headers=owner,
            json={"logType": "AUDIT_LOG", "cutoffMode": "all", "confirmText": "nope", "password": owner_pwd},
            timeout=15,
        )
        assert bad_phrase.status_code == 400

        # Seed a dummy non-purge audit_log row so second purge deletes >= 1 row,
        # then purge AUDIT_LOG with CLEAR ALL -> previous OWNER_LOGS_PURGED rows MUST survive!
        psql(f"INSERT INTO public.audit_log (action, entity_type, summary, ts) VALUES ('RTC_DUMMY_{run}', 'Test', '{{}}'::jsonb, now() - interval '10 days');")
        clr_all = requests.post(
            f"{BACKEND}/api/owner/logs/clear",
            headers=owner,
            json={"logType": "AUDIT_LOG", "cutoffMode": "all", "confirmText": "CLEAR ALL", "password": owner_pwd},
            timeout=15,
        )
        assert clr_all.status_code == 200, clr_all.text
        purges_after = int(psql("SELECT count(*) FROM public.audit_log WHERE action = 'OWNER_LOGS_PURGED';"))
        assert purges_after == purges_before + 1, "Permanent OWNER_LOGS_PURGED row was deleted by second purge!"
    finally:
        psql(f"DELETE FROM public.email_outbox WHERE to_address LIKE 'rtc_%_{run}@example.test';")


def test_retention_job_deletes_only_older_rows():
    owner = _owner_login()
    run = uuid.uuid4().hex[:6]

    # Default retention for EMAIL_OUTBOX is NULL (keep forever)
    ret = requests.get(f"{BACKEND}/api/owner/logs/retention", headers=owner, timeout=15).json()
    row = [r for r in ret if r["logType"] == "EMAIL_OUTBOX"][0]
    assert row["retentionDays"] is None

    psql(f"""
        INSERT INTO public.email_outbox (to_address, template, payload, channel, status, attempts, created_at)
        VALUES
          ('rtc_ret_old_{run}@example.test', 'VERIFY', '{{}}'::jsonb, 'EMAIL', 'SENT', 1, now() - interval '45 days'),
          ('rtc_ret_new_{run}@example.test', 'VERIFY', '{{}}'::jsonb, 'EMAIL', 'SENT', 1, now() - interval '2 days');
    """)

    try:
        # Set retention = 30 days on EMAIL_OUTBOX and run retention sweep
        upd = requests.put(
            f"{BACKEND}/api/owner/logs/retention",
            headers=owner,
            json={"logType": "EMAIL_OUTBOX", "retentionDays": 30},
            timeout=15,
        )
        assert upd.status_code == 200
        sweep = requests.post(f"{BACKEND}/api/owner/logs/retention/run", headers=owner, timeout=15)
        assert sweep.status_code == 200
        assert sweep.json().get("EMAIL_OUTBOX", 0) >= 1

        assert int(psql(f"SELECT count(*) FROM public.email_outbox WHERE to_address = 'rtc_ret_old_{run}@example.test';")) == 0
        assert int(psql(f"SELECT count(*) FROM public.email_outbox WHERE to_address = 'rtc_ret_new_{run}@example.test';")) == 1
    finally:
        requests.put(
            f"{BACKEND}/api/owner/logs/retention",
            headers=owner,
            json={"logType": "EMAIL_OUTBOX", "retentionDays": None},
            timeout=15,
        )
        psql(f"DELETE FROM public.email_outbox WHERE to_address LIKE 'rtc_ret_%_{run}@example.test';")
