"""FIX 5 Phase 5 interactivity tests (hero Try-it demo, auth sample sheet, keyboard tabs, reduced-motion)."""

import os

from playwright.sync_api import sync_playwright

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")


def test_home_hero_try_it_demo_updates_counts():
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = browser.new_context(viewport={"width": 1366, "height": 860})
        ctx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}")
        page = ctx.new_page()
        errs = []
        page.on("console", lambda m: errs.append(m.text) if m.type == "error" else None)

        page.goto(f"{FRONTEND}/", wait_until="networkidle", timeout=30000)
        summary = page.locator(".cs-tier-chip-summary")
        before = summary.inner_text()
        assert "42" in before and "3" in before and "1" in before and "2" in before, before

        # Press 'a' to accept one review item -> AUTO 43, REVIEW 2
        page.keyboard.press("a")
        page.wait_for_timeout(150)
        after_a = summary.inner_text()
        assert "43" in after_a and "2" in after_a, after_a

        # Press 'x' to mark unknown as absent -> UNKNOWN 0, ABSENT 3
        page.keyboard.press("x")
        page.wait_for_timeout(150)
        after_x = summary.inner_text()
        assert "3" in after_x and "0" in after_x, after_x

        assert not errs, errs
        ctx.close(); browser.close()


def test_auth_sample_sheet_is_clickable():
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = browser.new_context(viewport={"width": 1366, "height": 860})
        ctx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}")
        page = ctx.new_page()
        page.goto(f"{FRONTEND}/login", wait_until="networkidle", timeout=30000)

        cell = page.locator(".cs-sheet-cell-btn").first
        assert cell.inner_text().strip() == "P"
        cell.click()
        assert cell.inner_text().strip() == "A"
        cell.click()
        assert cell.inner_text().strip() == "L"
        cell.click()
        assert cell.inner_text().strip() == "P"
        ctx.close(); browser.close()


def test_home_tabs_keyboard_navigation_and_reduced_motion():
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = browser.new_context(viewport={"width": 1366, "height": 860}, reduced_motion="reduce")
        ctx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}")
        page = ctx.new_page()
        page.goto(f"{FRONTEND}/", wait_until="networkidle", timeout=30000)

        first_tab = page.get_by_role("tab", name="For Teachers")
        first_tab.focus()
        page.keyboard.press("ArrowRight")
        page.wait_for_timeout(150)
        assert page.get_by_role("tab", name="For Institutions").get_attribute("aria-selected") == "true"
        assert "Accreditation-grade records" in page.locator(".cs-audience-panel").inner_text()

        # Reduced-motion disables animation durations
        dur = page.evaluate("() => getComputedStyle(document.querySelector('.cs-feature-card')).transitionDuration")
        assert dur in ("0s", "0.01ms", "0.00001s", "1e-05s"), f"Unexpected transition duration under reduced-motion: {dur}"
        ctx.close(); browser.close()
