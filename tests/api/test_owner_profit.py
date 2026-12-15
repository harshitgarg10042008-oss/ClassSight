"""Phase 3 API + grep tests: Editable owner costs, profit calculations, and zero hard-coded Rs 15,000 defaults."""

from __future__ import annotations

import os
import re
import subprocess
import sys

import pytest
import requests

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from rtc_cleanup import cleanup_rtc, create_rtc_teacher, non_rtc_snapshot, psql  # noqa: E402
from api.test_owner_console import _owner_login  # noqa: E402

BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")
REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))


def test_no_hardcoded_15000_cost_in_source():
    """Grep-based guard: Rs 15,000 cost estimate must not exist in Java, frontend, or docs."""
    targets = [
        "backend-spring/src/main/java",
        "frontend-next/app",
        "frontend-next/components",
        "frontend-next/lib",
        "docs",
    ]
    proc = subprocess.run(
        ["git", "grep", "-n", "-E", r"15,?000|Rs 15|₹15", "--", *targets],
        capture_output=True, text=True, cwd=REPO_ROOT,
    )
    offenders = []
    for line in proc.stdout.splitlines():
        # Ignore mail sender polling interval (15000 ms)
        if "sender-interval-ms" in line or "MAIL_SENDER_INTERVAL_MS" in line:
            continue
        offenders.append(line)
    assert not offenders, f"Found hard-coded 15000 cost reference(s): {offenders}"


def test_non_owner_gets_403_on_profit_and_costs():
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
            ("GET", "/api/owner/profit", None),
            ("GET", "/api/owner/profit/costs", None),
            ("POST", "/api/owner/profit/costs", {"name": "server", "amountInr": 100, "period": "MONTHLY", "startDate": "2026-01-01"}),
            ("PUT", "/api/owner/profit/settings", {"feePct": 2.0, "feeGstPct": 18.0}),
        ]:
            r = requests.request(method, f"{BACKEND}{path}", headers=h, json=body, timeout=15)
            assert r.status_code == 403, f"{method} {path} returned {r.status_code}"
    finally:
        cleanup_rtc()


def test_cost_crud_calculations_audit_and_csv_export():
    owner = _owner_login()
    before_costs = psql("SELECT count(*) FROM public.owner_costs;")
    created_ids = []
    try:
        # Ensure clean baseline when empty or check report reflects added costs
        base_rep = requests.get(f"{BACKEND}/api/owner/profit?month=2026-03&from=2026-01&to=2026-03", headers=owner, timeout=15)
        assert base_rep.status_code == 200, base_rep.text
        base_cost = float(base_rep.json()["monthlyCost"])

        # Add monthly (600), yearly (1200 -> 100/mo), one-time spread 6 (1200 -> 200/mo) = +900/mo in 2026-03
        for payload in [
            {"name": "server", "amountInr": 600, "period": "MONTHLY", "startDate": "2026-01-01", "note": "RTC_monthly"},
            {"name": "domain", "amountInr": 1200, "period": "YEARLY", "startDate": "2026-01-01", "note": "RTC_yearly"},
            {"name": "other", "amountInr": 1200, "period": "ONE_TIME", "spreadMonths": 6, "startDate": "2026-02-01", "note": "RTC_onetime"},
        ]:
            r = requests.post(f"{BACKEND}/api/owner/profit/costs", headers=owner, json=payload, timeout=15)
            assert r.status_code == 200, r.text
            created_ids.append(r.json()["id"])

        rep1 = requests.get(f"{BACKEND}/api/owner/profit?month=2026-03&from=2026-01&to=2026-03", headers=owner, timeout=15).json()
        assert abs(float(rep1["monthlyCost"]) - (base_cost + 900.0)) < 0.02

        # Edit first cost from 600 to 900 -> +300/mo
        upd = requests.put(
            f"{BACKEND}/api/owner/profit/costs/{created_ids[0]}",
            headers=owner,
            json={"name": "server", "amountInr": 900, "period": "MONTHLY", "startDate": "2026-01-01", "note": "RTC_updated"},
            timeout=15,
        )
        assert upd.status_code == 200, upd.text
        rep2 = requests.get(f"{BACKEND}/api/owner/profit?month=2026-03&from=2026-01&to=2026-03", headers=owner, timeout=15).json()
        assert abs(float(rep2["monthlyCost"]) - (base_cost + 1200.0)) < 0.02

        # CSV export contains RTC_updated
        csv_resp = requests.get(f"{BACKEND}/api/owner/profit/export.csv?month=2026-03&from=2026-01&to=2026-03", headers=owner, timeout=15)
        assert csv_resp.status_code == 200
        assert "RTC_updated" in csv_resp.text

        # Delete created costs
        for cid in created_ids:
            d = requests.delete(f"{BACKEND}/api/owner/profit/costs/{cid}", headers=owner, timeout=15)
            assert d.status_code == 200
        created_ids.clear()

        # Verify audit log recorded add/update/delete
        audit_cnt = int(psql("SELECT count(*) FROM public.audit_log WHERE action IN ('OWNER_COST_ADDED','OWNER_COST_UPDATED','OWNER_COST_DELETED');"))
        assert audit_cnt >= 3
    finally:
        for cid in created_ids:
            requests.delete(f"{BACKEND}/api/owner/profit/costs/{cid}", headers=owner, timeout=15)
        psql("DELETE FROM public.owner_costs WHERE note LIKE 'RTC_%';")
        assert psql("SELECT count(*) FROM public.owner_costs;") == before_costs
