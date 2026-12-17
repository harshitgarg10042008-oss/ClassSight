"""Phase 2 Playwright UI tests: Delete modal, bulk select, PLATFORM_OWNER protection, Trash Undo & Purge."""

import os
import sys
import uuid

from playwright.sync_api import sync_playwright

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from rtc_cleanup import cleanup_rtc, create_rtc_teacher, non_rtc_snapshot, psql  # noqa: E402
from api.test_owner_console import _owner_login, _read_owner_credentials  # noqa: E402

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")


def test_owner_delete_modal_trash_undo_and_purge_ui():
    cleanup_rtc()
    before = non_rtc_snapshot()
    fx = create_rtc_teacher(role="TEACHER")
    owner_pwd, _ = _read_owner_credentials()
    headers = _owner_login()
    token = headers["Authorization"].removeprefix("Bearer ")

    try:
        with sync_playwright() as p:
            browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
            ctx = browser.new_context(viewport={"width": 1366, "height": 860})
            ctx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}")
            ctx.add_cookies([{"name": "cs_access", "value": token, "domain": "localhost", "path": "/"}])
            page = ctx.new_page()

            console_errors = []
            page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)

            # 1. Users page: PLATFORM_OWNER is protected and cannot be selected/deleted
            page.goto(f"{FRONTEND}/owner/users", wait_until="networkidle", timeout=30000)
            assert page.get_by_text("Platform owner protected").first.is_visible()

            # 2. Institutions page: open Delete modal for RTC_ institution
            page.goto(f"{FRONTEND}/owner/institutions?q={fx['institution']}", wait_until="networkidle", timeout=30000)
            row = page.locator("tbody tr", has_text=fx["institution"])
            assert row.count() == 1
            row.get_by_role("button", name="Delete").click()

            modal = page.locator(".oc-modal")
            modal.wait_for(state="visible", timeout=10000)
            export_btn = modal.get_by_role("button", name="Export data first (ZIP)")
            export_btn.wait_for(state="visible", timeout=15000)
            assert export_btn.is_visible()

            # Confirm typed name + owner password -> Hold-to-confirm Move to Trash
            modal.locator("#oc-delete-confirm").fill(fx["institution"])
            modal.locator("#oc-delete-password").fill(owner_pwd)
            move_btn = modal.get_by_role("button", name="Move to Trash")
            move_btn.click()
            assert modal.is_visible(), "Quick tap should not trigger hold-to-confirm delete"
            box = move_btn.bounding_box()
            assert box is not None
            page.mouse.move(box["x"] + box["width"] / 2, box["y"] + box["height"] / 2)
            page.mouse.down()
            page.wait_for_timeout(850)
            page.mouse.up()
            modal.wait_for(state="hidden", timeout=15000)

            # Institution disappears from list
            assert page.locator("tbody tr", has_text=fx["institution"]).count() == 0

            # 3. Trash page: item visible -> Undo -> restored -> delete again -> Delete permanently
            page.goto(f"{FRONTEND}/owner/trash", wait_until="networkidle", timeout=30000)
            trash_row = page.locator("tbody tr", has_text=fx["institution"])
            trash_row.wait_for(state="visible", timeout=15000)
            assert trash_row.count() == 1
            trash_row.get_by_role("button", name="Undo").click()
            trash_row.wait_for(state="hidden", timeout=15000)

            # Re-verify restored on /owner/institutions
            page.goto(f"{FRONTEND}/owner/institutions?q={fx['institution']}", wait_until="networkidle", timeout=30000)
            row2 = page.locator("tbody tr", has_text=fx["institution"])
            row2.wait_for(state="visible", timeout=15000)
            assert row2.count() == 1
            row2.get_by_role("button", name="Delete").click()
            modal = page.locator(".oc-modal")
            modal.locator("#oc-delete-confirm").wait_for(state="visible", timeout=15000)
            modal.locator("#oc-delete-confirm").fill(fx["institution"])
            modal.locator("#oc-delete-password").fill(owner_pwd)
            move_btn2 = modal.get_by_role("button", name="Move to Trash")
            box2 = move_btn2.bounding_box()
            assert box2 is not None
            page.mouse.move(box2["x"] + box2["width"] / 2, box2["y"] + box2["height"] / 2)
            page.mouse.down()
            page.wait_for_timeout(850)
            page.mouse.up()
            modal.wait_for(state="hidden", timeout=15000)

            # Purge now from Trash
            page.goto(f"{FRONTEND}/owner/trash", wait_until="networkidle", timeout=30000)
            trash_row2 = page.locator("tbody tr", has_text=fx["institution"])
            trash_row2.wait_for(state="visible", timeout=15000)
            assert trash_row2.count() == 1
            trash_row2.get_by_role("button", name="Delete permanently").click()
            purge_modal = page.locator(".oc-modal")
            purge_modal.locator("input[type='password']").fill(owner_pwd)
            purge_btn = purge_modal.get_by_role("button", name="Delete permanently")
            pbox = purge_btn.bounding_box()
            assert pbox is not None
            page.mouse.move(pbox["x"] + pbox["width"] / 2, pbox["y"] + pbox["height"] / 2)
            page.mouse.down()
            page.wait_for_timeout(850)
            page.mouse.up()
            purge_modal.wait_for(state="hidden", timeout=15000)

            assert not console_errors, f"Console errors: {console_errors}"
            ctx.close()
            browser.close()
    finally:
        cleanup_rtc()
        after = non_rtc_snapshot()
        assert after == before, f"Non-RTC_ snapshot changed: before={before} after={after}"
