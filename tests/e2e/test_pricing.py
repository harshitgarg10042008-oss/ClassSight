"""Pricing page regression tests (FIX 5 Phase 5).

Verifies real rupee amounts render on plan cards, tiered feature lists
differ per plan, interactive student-count slider + plan + billing period
match the locked plans.yml pricing table, and plan cards fit above fold at 1366x768.
"""

import os

from playwright.sync_api import sync_playwright

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")


def _open_pricing(width=1366, height=768):
    playwright = sync_playwright().start()
    browser = playwright.chromium.launch(headless=True)
    page = browser.new_page(viewport={"width": width, "height": height})
    page.goto(f"{FRONTEND}/pricing", wait_until="networkidle")
    page.wait_for_selector(".cs-plan-card", timeout=30000)
    return playwright, browser, page


def test_pricing_shows_real_rupee_amounts():
    playwright, browser, page = _open_pricing()
    try:
        text = page.locator(".cs-pricing-cards-grid").inner_text()
        for amount in ("1,999", "2,999", "3,999"):
            assert amount in text, f"missing rupee amount {amount} on plan cards"
        assert "Contact us" not in text
        assert "Monthly pricing is shown when configured" not in text
        assert "everything in essential" in text.lower()
        assert "everything in pro" in text.lower()
    finally:
        browser.close()
        playwright.stop()


def test_plan_cards_visible_without_scrolling_1366x768():
    playwright, browser, page = _open_pricing(1366, 768)
    try:
        boxes = page.locator(".cs-plan-card").all()
        assert len(boxes) == 3
        for card in boxes:
            box = card.bounding_box()
            assert box is not None and box["y"] + box["height"] <= 768, (
                f"plan card extends below 768px fold: {box}"
            )
    finally:
        browser.close()
        playwright.stop()


def test_quote_calculator_slider_matches_locked_table():
    playwright, browser, page = _open_pricing(1366, 900)
    try:
        # Move slider to 4,200 students -> snaps to 5,000 band; Pro 12m = ceil(39999*12*0.9/100)*100-1 = 431,999
        slider = page.locator("#pricing-student-slider")
        slider.fill("4200")
        page.get_by_role("button", name="Pro", exact=True).click()
        page.get_by_role("button", name="12 months").click()
        page.wait_for_timeout(200)
        summary = page.get_by_test_id("selected-quote-summary").inner_text()
        assert "5,000" in summary, summary
        assert "4,31,999" in summary or "431,999" in summary, summary
        assert "Save" in summary

        # Move slider to 50,000 students, Advanced, 6 months -> ceil(389999*6*0.95/100)*100-1 = 2,222,999
        slider.fill("50000")
        page.get_by_role("button", name="Advanced", exact=True).click()
        page.get_by_role("button", name="6 months").click()
        page.wait_for_timeout(200)
        summary2 = page.get_by_test_id("selected-quote-summary").inner_text()
        assert "50,000" in summary2, summary2
        assert "22,22,999" in summary2 or "2,222,999" in summary2, summary2
    finally:
        browser.close()
        playwright.stop()
