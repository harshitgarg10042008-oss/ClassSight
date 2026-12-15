"""Phase 3 Playwright UI test: Owner Profit editable costs, zero assumed default, SVG chart & fee assumptions."""

import os
import sys

from playwright.sync_api import sync_playwright

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from rtc_cleanup import psql  # noqa: E402
from api.test_owner_console import _owner_login  # noqa: E402

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")


def test_owner_profit_editable_costs_ui():
    headers = _owner_login()
    token = headers["Authorization"].removeprefix("Bearer ")
    before_count = int(psql("SELECT count(*) FROM public.owner_costs;"))

    try:
        with sync_playwright() as p:
            browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
            ctx = browser.new_context(viewport={"width": 1366, "height": 860})
            ctx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}")
            ctx.add_cookies([{"name": "cs_access", "value": token, "domain": "localhost", "path": "/"}])
            page = ctx.new_page()

            console_errors = []
            page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)

            page.goto(f"{FRONTEND}/owner/profit", wait_until="networkidle", timeout=30000)

            # Fee settings show assumption label
            assert page.get_by_text("assumption, change if wrong").first.is_visible()
            # Chart SVG renders
            assert page.locator("svg[role='img']").count() >= 1

            # If empty, verify "Add your costs. Nothing is assumed." is visible
            if before_count == 0:
                assert page.get_by_text("Add your costs. Nothing is assumed.").is_visible()

            # Add a cost via form
            page.locator("#pf-cost-amount").fill("750")
            page.locator("#pf-cost-note").fill("RTC_UI_Cost")
            page.get_by_role("button", name="Add cost").click()
            page.locator("tbody tr", has_text="RTC_UI_Cost").wait_for(state="visible", timeout=15000)

            # Delete that cost
            page.locator("tbody tr", has_text="RTC_UI_Cost").get_by_role("button", name="Delete").click()
            page.locator("tbody tr", has_text="RTC_UI_Cost").wait_for(state="hidden", timeout=15000)

            assert not console_errors, f"Console errors: {console_errors}"
            ctx.close()
            browser.close()
    finally:
        psql("DELETE FROM public.owner_costs WHERE note LIKE 'RTC_%';")
        assert int(psql("SELECT count(*) FROM public.owner_costs;")) == before_count
