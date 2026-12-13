"""Pricing page regression tests (Phase 1/2 spec).

Verifies real rupee amounts render on plan cards, tiered feature lists
differ per plan, prepaid quote math is shown, and plan cards with prices
are visible without scrolling at 1366x768.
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
        # Smallest-band monthly prices must appear on the cards.
        for amount in ("1,999", "2,999", "3,999"):
            assert amount in text, f"missing rupee amount {amount} on plan cards"
        assert "Contact us" not in text
        assert "Monthly pricing is shown when configured" not in text
        # Tiered features: Pro must say "Everything in Essential".
        assert "Everything in Essential" in text
        assert "Everything in Pro" in text
    finally:
        browser.close()
        playwright.stop()


def test_plan_cards_visible_without_scrolling_1366x768():
    playwright, browser, page = _open_pricing(1366, 768)
    try:
        price_box = page.locator(".cs-plan-card .cs-plan-card, .cs-plan-card").first
        # Every card's price block must be inside the first viewport.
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


def test_quote_calculator_shows_totals_and_saving():
    playwright, browser, page = _open_pricing(1366, 900)
    try:
        # Pick the 5000-student band and 12-month term for Pro -> 431,999.
        page.locator("select").first.select_option(label="5,000")
        page.get_by_role("button", name="12 months").click()
        page.wait_for_timeout(1500)
        text = page.locator("#quote").inner_text()
        assert "431,999" in text or "4,31,999" in text or "431999" in text.replace(",", "")
        assert "save" in text.lower() or "Save" in text
    finally:
        browser.close()
        playwright.stop()
