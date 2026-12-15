import os
import sys
from playwright.sync_api import sync_playwright

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from rtc_cleanup import cleanup_rtc, create_rtc_teacher  # noqa: E402

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")
BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")


def test_silent_refresh_after_deleting_cs_access_and_logout_redirect():
    cleanup_rtc()
    user = create_rtc_teacher()
    try:
        with sync_playwright() as playwright:
            browser = playwright.chromium.launch(headless=True, args=["--no-sandbox"])
            context = browser.new_context(viewport={"width": 1280, "height": 900})
            context.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1')}catch(e){}")
            page = context.new_page()

            # 1. Login via /login
            page.goto(f"{FRONTEND}/login", wait_until="networkidle")
            page.locator("input[autocomplete='username']").fill(user["username"])
            page.locator("input[autocomplete='current-password']").fill(user["password"])
            with page.expect_response(lambda r: r.url.endswith("/auth/login") and r.request.method == "POST", timeout=30000) as login_res:
                page.get_by_role("button", name="Sign in").click()
            assert login_res.value.status == 200
            page.wait_for_url("**/app", wait_until="networkidle")

            # Verify HttpOnly cookies set and no JWT stored in localStorage
            cookies = context.cookies()
            names = {c["name"]: c for c in cookies}
            assert "cs_access" in names and names["cs_access"]["httpOnly"] is True
            assert "cs_refresh" in names and names["cs_refresh"]["httpOnly"] is True
            stored_token = page.evaluate("window.localStorage.getItem('classsight_token')")
            assert stored_token is None

            # 2. Delete ONLY cs_access cookie and navigate to protected /app/teacher
            remaining = [c for c in cookies if c["name"] != "cs_access"]
            context.clear_cookies()
            context.add_cookies(remaining)
            assert all(c["name"] != "cs_access" for c in context.cookies())

            refresh_calls = []
            page.on("response", lambda res: refresh_calls.append(res.status) if res.url.endswith("/auth/refresh") and res.request.method == "POST" else None)

            page.goto(f"{FRONTEND}/app/teacher", wait_until="load")
            page.wait_for_selector("h1", timeout=15000)
            page.wait_for_timeout(1500)

            assert "/login" not in page.url
            assert len(refresh_calls) == 1, f"Expected single-flight POST /auth/refresh (1 call), got {refresh_calls}"
            assert refresh_calls[0] == 200
            assert any(c["name"] == "cs_access" for c in context.cookies())

            # 3. Logout via profile menu Sign out -> calls POST /auth/logout -> redirects to /login
            page.locator(".cs-topbar-user-btn, .cs-profile-btn, button[aria-haspopup='menu']").first.click()
            with page.expect_response(lambda r: r.url.endswith("/auth/logout") and r.request.method == "POST", timeout=30000) as logout_res:
                page.get_by_role("menuitem", name="Sign out").click()
            assert logout_res.value.status == 200
            page.wait_for_url("**/login", wait_until="load", timeout=15000)

            # 4. Visiting protected page after logout redirects to /login?next=...
            page.goto(f"{FRONTEND}/app/teacher", wait_until="load")
            page.wait_for_url("**/login?next=*", timeout=15000)
            assert "/login?next=" in page.url

            # 5. Legacy Thymeleaf page redirects to /login when unauthenticated
            thyme_page = context.new_page()
            thyme_page.goto(f"{BACKEND}/select-room", wait_until="load")
            assert thyme_page.url.endswith("/login")

            browser.close()
    finally:
        cleanup_rtc()
