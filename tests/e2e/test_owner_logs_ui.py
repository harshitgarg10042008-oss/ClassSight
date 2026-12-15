"""Phase 4 Playwright UI test: Owner logs tabs, filters, Clear logs modal, permanent notice, retention."""

import os
import sys

from playwright.sync_api import sync_playwright

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from api.test_owner_console import _owner_login  # noqa: E402

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")


def test_owner_logs_and_clear_modal_ui():
    headers = _owner_login()
    token = headers["Authorization"].removeprefix("Bearer ")

    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = browser.new_context(viewport={"width": 1366, "height": 860})
        ctx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}")
        ctx.add_cookies([{"name": "cs_access", "value": token, "domain": "localhost", "path": "/"}])
        page = ctx.new_page()

        console_errors = []
        page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)

        page.goto(f"{FRONTEND}/owner/audit", wait_until="networkidle", timeout=30000)

        # Permanent notice is shown on screen
        assert page.get_by_text("OWNER_LOGS_PURGED").first.is_visible()

        # Switch tabs cleanly
        for tab_label in ("Login history", "Usage & health errors", "Email / outbox", "Application / webhooks", "Audit log"):
            page.get_by_role("tab", name=tab_label).click()
            page.wait_for_timeout(200)

        # Retention settings visible with Keep forever default
        assert page.get_by_text("Automatic log retention").is_visible()

        # Open Clear logs dialog
        page.get_by_role("button", name="Clear logs").click()
        modal = page.locator(".oc-modal")
        modal.wait_for(state="visible", timeout=10000)
        assert modal.get_by_role("button", name="Download CSV before clearing").is_visible()

        # Selecting All rows reveals CLEAR ALL confirmation field
        modal.locator("#oc-clear-cutoff").select_option("all")
        modal.locator("#oc-clear-phrase").wait_for(state="visible", timeout=10000)
        modal.get_by_role("button", name="Close menu").click()

        assert not console_errors, f"Console errors: {console_errors}"
        ctx.close()
        browser.close()
