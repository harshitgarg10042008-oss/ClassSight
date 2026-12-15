"""Permanent no-test-data-leaked & owner clean-data verification (FIX 5 Phase 2)."""

import os
import sys

import pytest
import requests
from playwright.sync_api import sync_playwright

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from rtc_cleanup import cleanup_rtc, non_rtc_snapshot, psql  # noqa: E402
from api.test_owner_console import _owner_login  # noqa: E402

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")
BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")

FORBIDDEN_TEST_NAMES = ("E2E College", "Probe College", "Direct Test College", "Fix Test College", "Flow Three College", "RTC_")


def test_no_test_institutions_in_live_db():
    """Live DB must contain zero leftover test institutions."""
    names_raw = psql("SELECT name FROM public.tenants ORDER BY id;")
    names = [line.strip() for line in names_raw.splitlines() if line.strip()]
    for name in names:
        lower = name.lower()
        for bad in FORBIDDEN_TEST_NAMES:
            assert not lower.startswith(bad.lower()), f"Leaked test institution found in DB: {name}"


def test_no_test_data_leaked_cycle():
    """Count non-RTC_ rows before and after an RTC_ DB write + cleanup; counts must match."""
    cleanup_rtc()
    before = non_rtc_snapshot()
    try:
        psql("""
        INSERT INTO public.tenants (name, slug, status, plan_key, created_at, updated_at)
        VALUES ('RTC_Leak_Check_Inst', 'rtc-leak-check', 'ACTIVE', 'essential', now(), now());
        """)
        mid_tenants = int(psql("SELECT count(*) FROM public.tenants WHERE name = 'RTC_Leak_Check_Inst';"))
        assert mid_tenants == 1
    finally:
        cleanup_rtc()
    after = non_rtc_snapshot()
    assert after == before, f"Non-RTC_ row count changed! before={before} after={after}"


def test_owner_pages_show_no_test_data_and_empty_states():
    """Owner console pages show zero test data; empty state renders cleanly when empty."""
    headers = _owner_login()
    token = headers["Authorization"].removeprefix("Bearer ")
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = browser.new_context(viewport={"width": 1366, "height": 800})
        ctx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}")
        page = ctx.new_page()
        # Authenticate browser context using bearer token cookie/refresh via API?
        # Set cs_access cookie directly on localhost so middleware/Next sees it.
        ctx.add_cookies([{"name": "cs_access", "value": token, "domain": "localhost", "path": "/"}])

        console_errors = []
        bad_responses = []
        page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)
        page.on("response", lambda r: bad_responses.append(f"{r.status} {r.url}") if r.status >= 400 else None)

        for route in ["/owner", "/owner/institutions", "/owner/pilots", "/owner/faculty-students"]:
            page.goto(f"{FRONTEND}{route}", wait_until="networkidle", timeout=30000)
            page.wait_for_timeout(500)
            body = page.inner_text("body")
            for bad in ("E2E College", "Probe College", "Direct Test", "RTC_"):
                assert bad not in body, f"{route} displayed leaked test text {bad!r}"

        # Empty-state verification via mocked empty API responses
        page.route("**/api/owner/overview", lambda r: r.fulfill(
            status=200, content_type="application/json",
            body='{"institutions":0,"activePilots":0,"payingPlans":0,"totalStudents":0,"totalFaculty":0}'
        ))
        page.route("**/api/owner/pilots", lambda r: r.fulfill(
            status=200, content_type="application/json", body="[]"
        ))
        page.route("**/api/owner/institutions*", lambda r: r.fulfill(
            status=200, content_type="application/json", body='{"items":[],"total":0,"page":0,"size":20}'
        ))
        for route in ["/owner", "/owner/institutions", "/owner/pilots"]:
            page.goto(f"{FRONTEND}{route}", wait_until="networkidle", timeout=30000)
            page.wait_for_timeout(400)
            assert page.get_by_role("button", name="Copy sign-up link").count() >= 1, f"{route} missing Copy sign-up link empty state"
            assert page.locator("a[href='/docs/pilot']").count() >= 1, f"{route} missing /docs/pilot link in empty state"

        assert not bad_responses, f"HTTP errors on owner sweep: {bad_responses[:5]}"
        assert not console_errors, f"Console errors on owner sweep: {console_errors[:5]}"
        ctx.close()
        browser.close()
