"""Playwright UI sweep for /owner console + Settings + teacher/admin settings (FIX 5 Phases 3 & 5)."""

import os
import re
import sys

from playwright.sync_api import sync_playwright

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from rtc_cleanup import cleanup_rtc, create_rtc_teacher  # noqa: E402
from api.test_owner_console import _owner_login, _totp  # noqa: E402

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")

OWNER_ROUTES = [
    "/owner",
    "/owner/institutions",
    "/owner/payments",
    "/owner/faculty-students",
    "/owner/users",
    "/owner/pilots",
    "/owner/profit",
    "/owner/usage",
    "/owner/audit",
    "/owner/trash",
    "/owner/support",
    "/owner/settings",
]

EMOJI_RE = re.compile(
    "["
    "\U0001F300-\U0001F9FF"
    "\U0001FA00-\U0001FAFF"
    "\u2600-\u26FF"
    "\u2700-\u27BF"
    "]+",
    flags=re.UNICODE,
)


def test_owner_console_and_settings_ui():
    headers = _owner_login()
    token = headers["Authorization"].removeprefix("Bearer ")
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = browser.new_context(viewport={"width": 1366, "height": 860})
        ctx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}")
        ctx.add_cookies([{"name": "cs_access", "value": token, "domain": "localhost", "path": "/"}])
        page = ctx.new_page()

        console_errors = []
        bad_responses = []
        page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)
        page.on("pageerror", lambda e: console_errors.append("PAGEERROR: " + str(e)))
        page.on("response", lambda r: bad_responses.append(f"{r.status} {r.url}") if r.status >= 400 else None)

        for route in OWNER_ROUTES:
            page.goto(f"{FRONTEND}{route}", wait_until="networkidle", timeout=30000)
            page.wait_for_timeout(400)

            body_text = page.inner_text("body")
            # Zero emoji characters in /owner DOM
            emojis = EMOJI_RE.findall(body_text)
            assert not emojis, f"Coloured emoji found on {route}: {emojis}"

            # Platform Console appears only once (sidebar brand), never duplicated in topbar/eyebrow
            assert len(re.findall(r"platform console", body_text, flags=re.IGNORECASE)) <= 1, (
                f"Duplicate Platform Console label on {route}"
            )

            # Sidebar icons are monochrome SVG with theme tokens only
            svg_count = page.locator(".oc-nav-icon svg").count()
            assert svg_count >= 10, f"Expected monochrome SVG icons in owner sidebar on {route}, got {svg_count}"

        # Settings: visit all 6 sections
        page.goto(f"{FRONTEND}/owner/settings", wait_until="networkidle", timeout=30000)
        for label in ("Profile", "Password", "Two-factor", "Active sessions", "Login history", "Preferences"):
            page.locator(".oc-settings-list button", has_text=label).click()
            page.wait_for_timeout(200)
            assert page.locator(".oc-settings-panel").inner_text().strip() != ""
        assert "PLATFORM_OWNER" not in page.locator(".oc-settings-panel").inner_text()

        # Bottom-left owner chip account menu
        page.locator(".oc-user-trigger").click()
        assert page.locator(".oc-account-menu").is_visible()
        assert page.locator(".oc-account-menu [role='menuitem']").count() == 3
        page.keyboard.press("Escape")

        # '?' Keyboard shortcuts dialog
        page.keyboard.press("?")
        assert page.locator("#oc-shortcuts-heading").is_visible()
        page.keyboard.press("Escape")
        assert page.locator("#oc-shortcuts-heading").count() == 0

        # Ctrl+K command palette lists owner pages, Settings, Trash, Costs, Logs & actions
        page.keyboard.press("Control+k")
        assert page.locator("#oc-palette-input").is_visible()
        palette_text = page.locator(".cs-palette-results").inner_text()
        assert "Settings" in palette_text and "Institutions" in palette_text
        assert "Trash" in palette_text and "Costs" in palette_text
        assert "Add cost" in palette_text and "Clear logs" in palette_text
        page.keyboard.press("Escape")

        # KPI card reorder keyboard buttons + click-through on Overview
        page.goto(f"{FRONTEND}/owner", wait_until="networkidle", timeout=30000)
        assert page.get_by_role("button", name="Auto-refresh").is_visible()
        first_label_before = page.locator(".oc-stat-label").first.inner_text()
        page.locator(".oc-card-move-btn").nth(1).click()
        page.wait_for_timeout(150)
        first_label_after = page.locator(".oc-stat-label").first.inner_text()
        assert first_label_after != first_label_before, "KPI card move right did not reorder cards"
        # Move back so state stays clean
        page.locator(".oc-card-move-btn").nth(2).click()

        page.locator(".oc-stat").first.click()
        page.wait_for_url("**/owner/**", timeout=15000)

        # Sorting, Column chooser, and Saved views on /owner/institutions
        page.goto(f"{FRONTEND}/owner/institutions", wait_until="networkidle", timeout=30000)
        sort_btn = page.locator(".oc-th-sort").first
        sort_btn.click()
        page.wait_for_timeout(200)
        assert sort_btn.locator("..").get_attribute("aria-sort") in ("ascending", "descending")
        page.get_by_role("button", name="Columns").click()
        assert page.locator(".oc-col-menu").is_visible()
        page.get_by_placeholder("View name").fill("RTC View")
        page.get_by_role("button", name="Save view").click()
        assert page.locator(".oc-view-chip", has_text="RTC View").is_visible()

        assert not bad_responses, f"HTTP >=400 on /owner sweep: {bad_responses[:5]}"
        assert not console_errors, f"Console errors on /owner sweep: {console_errors[:5]}"
        ctx.close()
        browser.close()


def test_teacher_and_admin_settings_pages_work():
    cleanup_rtc()
    teacher = create_rtc_teacher(role="TEACHER")
    admin = create_rtc_teacher(role="INSTITUTION_ADMIN")
    try:
        with sync_playwright() as p:
            browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
            for user, is_admin in ((teacher, False), (admin, True)):
                ctx = browser.new_context(viewport={"width": 1366, "height": 800})
                ctx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}")
                page = ctx.new_page()
                page.goto(f"{FRONTEND}/login", wait_until="networkidle")
                page.fill("#login-username", user["username"])
                page.fill("#login-password", user["password"])
                page.locator("button[type='submit']").click()
                page.wait_for_timeout(2000)

                if is_admin:
                    # Compulsory TOTP enrollment for INSTITUTION_ADMIN
                    page.wait_for_url("**/two-factor-setup**", timeout=15000)
                    secret_el = page.query_selector(".cs-card code")
                    assert secret_el, "Compulsory 2FA setup secret not shown for INSTITUTION_ADMIN"
                    secret = secret_el.inner_text().strip().replace(" ", "")
                    code = _totp(secret)
                    inputs = page.query_selector_all(".otp-input input, input[inputmode='numeric'], input[maxlength='1']")
                    for i, ch in enumerate(code):
                        inputs[i].fill(ch)
                    page.click("button:has-text('Verify')")
                    page.wait_for_timeout(2000)
                    if page.query_selector("button:has-text('saved my codes')"):
                        page.click("button:has-text('saved my codes')")
                page.wait_for_url("**/app**", timeout=20000)

                page.goto(f"{FRONTEND}/app/settings", wait_until="networkidle")
                assert page.get_by_text("Settings & Workspace Controls").is_visible()
                page.get_by_role("tab", name="Security & Auth").click()
                assert page.get_by_text("Two-Factor Authentication (2FA)").is_visible()

                page.goto(f"{FRONTEND}/app/settings/two-factor", wait_until="networkidle")
                assert page.locator("#personal-2fa-heading").is_visible()
                if is_admin:
                    assert page.locator("#admin-policy-heading").is_visible()
                ctx.close()
            browser.close()
    finally:
        cleanup_rtc()
