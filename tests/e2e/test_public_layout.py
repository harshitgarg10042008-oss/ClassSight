"""Layout + error regression tests for public and auth pages.

Requires the dev stack running (frontend on :3000). Measures horizontal
overflow, elements outside the viewport, console errors and failed
requests at the widths the owner reported issues on.
"""

import json
import os
import urllib.request

import pytest
from playwright.sync_api import sync_playwright

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")
MAILPIT = os.getenv("CLASSSIGHT_MAILPIT_URL", "http://localhost:8025")

PAGES = [
    "/", "/pricing", "/compare", "/login", "/signup", "/forgot-password",
    "/reset-password", "/verify-email", "/resend-verification",
    "/accept-invite", "/join-institution", "/privacy", "/terms",
    "/refund", "/data-deletion",
]
WIDTHS = [360, 768, 1024, 1366, 1920]
THEMES = ["light", "dark"]

MEASURE_JS = """() => {
  const de = document.documentElement;
  const vw = de.clientWidth;
  const out = {scrollW: de.scrollWidth, clientW: vw, hOverflow: de.scrollWidth > vw + 1, offenders: []};
  for (const el of document.querySelectorAll('body *')) {
    if (el.classList.contains('skip-link')) continue;
    let anc = el.parentElement, clipped = false, inScroller = false;
    while (anc && anc !== document.body) {
      const ac = getComputedStyle(anc);
      if (ac.overflow === 'hidden' || ac.overflowX === 'hidden' ||
          ac.overflow === 'clip' || ac.overflowX === 'clip') { clipped = true; break; }
      if (ac.overflowX === 'auto' || ac.overflowX === 'scroll') { inScroller = true; break; }
      anc = anc.parentElement;
    }
    if (clipped || inScroller) continue;
    const r = el.getBoundingClientRect();
    if (r.width === 0 || r.height === 0) continue;
    if (r.left < -1 || r.right > vw + 1) {
      out.offenders.push({tag: el.tagName, cls: (el.className||'').toString().slice(0,60),
        text: (el.textContent||'').trim().slice(0,30), left: Math.round(r.left), right: Math.round(r.right)});
      if (out.offenders.length > 10) break;
    }
  }
  return out;
}"""


def _context(browser, width, theme):
    ctx = browser.new_context(viewport={"width": width, "height": 800})
    ctx.add_init_script(
        "try{"
        f"localStorage.setItem('classsight-theme','{theme}');"
        "localStorage.setItem('classsight-cookie-notice-seen','1');"
        "}catch(e){}"
    )
    return ctx


@pytest.mark.parametrize("width", WIDTHS)
@pytest.mark.parametrize("theme", THEMES)
def test_public_pages_layout(width, theme):
    failures = []
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = _context(browser, width, theme)
        page = ctx.new_page()
        console_errors, failed = [], []
        page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)
        page.on("pageerror", lambda e: console_errors.append("PAGEERROR: " + str(e)))
        page.on("response", lambda r: failed.append(f"{r.status} {r.url}") if r.status >= 400 else None)
        try:
            for path in PAGES:
                console_errors.clear()
                failed.clear()
                try:
                    page.goto(f"{FRONTEND}{path}", wait_until="networkidle", timeout=30000)
                    page.wait_for_timeout(400)
                    m = page.evaluate(MEASURE_JS)
                    problems = []
                    if m["hOverflow"]:
                        problems.append(f"h-overflow scrollW={m['scrollW']}")
                    if m["offenders"]:
                        problems.append(f"offenders {m['offenders'][:3]}")
                    if console_errors:
                        problems.append(f"console {console_errors[:3]}")
                    if failed:
                        problems.append(f"failed {failed[:3]}")
                    if problems:
                        failures.append(f"{path}: " + "; ".join(problems))
                except Exception as exc:
                    failures.append(f"{path}: navigation failed {exc}")
        finally:
            ctx.close()
            browser.close()
    assert not failures, f"{width}px {theme}:\n" + "\n".join(failures)


def _mailpit_verify_link(email: str, timeout_s: int = 90) -> str:
    import re
    import time
    deadline = time.time() + timeout_s
    while time.time() < deadline:
        try:
            msgs = json.load(urllib.request.urlopen(f"{MAILPIT}/api/v1/messages?limit=20", timeout=5))
            for m in msgs.get("messages", []):
                if m["To"] and m["To"][0]["Address"] == email:
                    body = json.load(urllib.request.urlopen(f"{MAILPIT}/api/v1/message/{m['ID']}", timeout=5))
                    text = body.get("Text", "") + body.get("HTML", "")
                    match = re.search(r"https?://[^\s\"<>]+verify-email\?token=[^\s\"<>]+", text)
                    if match:
                        return match.group(0).replace("localhost:3000", "localhost:3000")
        except Exception:
            pass
        time.sleep(2)
    raise AssertionError(f"No verification email for {email} within {timeout_s}s")


def test_signup_flow_verify_login_and_2fa_enroll():
    """Full self-service flow: signup -> Mailpit verify -> login -> forced TOTP setup."""
    import sys
    import uuid

    sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
    from rtc_cleanup import cleanup_rtc
    from api.test_owner_console import _totp

    run_id = uuid.uuid4().hex[:6]
    email = f"rtc_{run_id}@example.test"
    password = "Rtc!E2eTest-2026"
    inst_name = f"RTC_E2E_College_{run_id}"
    cleanup_rtc(clear_mailpit=False)
    try:
        with sync_playwright() as playwright:
            browser = playwright.chromium.launch(headless=True, args=["--no-sandbox"])
            ctx = browser.new_context(viewport={"width": 1366, "height": 900})
            ctx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1')}catch(e){}")
            page = ctx.new_page()
            console_errors = []
            failed = []
            page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)
            page.on("pageerror", lambda e: console_errors.append("PAGEERROR: " + str(e)))
            page.on("response", lambda r: failed.append(f"{r.status} {r.url}") if r.status >= 400 else None)

            # Signup wizard
            page.goto(f"{FRONTEND}/signup", wait_until="networkidle")
            page.fill("#signup-name", "RTC_E2E_Admin")
            page.fill("#signup-email", email)
            page.fill("#signup-password", password)
            page.fill("#signup-confirm", password)
            page.click("button:has-text('Next: Institution')")
            page.fill("#signup-inst", inst_name)
            page.click("button:has-text('Next: Role')")
            page.click("button:has-text('Next: Free pilot')")
            page.click("button:has-text('Create college')")
            page.wait_for_timeout(3000)
            main_text = page.inner_text("main")
            if "Too many requests" in main_text:
                pytest.skip("signup IP rate limit reached (in-memory bucket; restart backend to reset)")
            assert "Check your email" in main_text, main_text[:300]

            # Email verification via Mailpit link
            link = _mailpit_verify_link(email)
            page.goto(link, wait_until="networkidle")
            page.wait_for_timeout(1200)
            assert "Email verified" in page.inner_text("main"), page.inner_text("main")[:300]

            # Login -> compulsory TOTP enrollment for institution admins
            page.goto(f"{FRONTEND}/login", wait_until="networkidle")
            page.fill("#login-username", email)
            page.fill("#login-password", password)
            page.click("button[type=submit]")
            page.wait_for_timeout(3000)
            assert "/two-factor-setup" in page.url, page.url
            secret_el = page.query_selector(".cs-card code")
            assert secret_el, "TOTP secret not displayed"
            secret = secret_el.inner_text().strip().replace(" ", "")

            code = _totp(secret)
            inputs = page.query_selector_all(".otp-input input, input[inputmode='numeric'], input[maxlength='1']")
            assert inputs, "OTP inputs not found"
            for i, ch in enumerate(code):
                inputs[i].fill(ch)
            page.click("button:has-text('Verify')")
            page.wait_for_timeout(3000)

            # Recovery codes screen -> continue to workspace
            if page.query_selector("button:has-text('saved my codes')"):
                page.click("button:has-text('saved my codes')")
                page.wait_for_timeout(3000)
            assert "/app" in page.url or "/owner" in page.url, page.url
            # Plan-gated API calls (e.g. timetable on a pilot plan) legitimately return 403;
            # everything else must be clean.
            unexpected = [f for f in failed if not (f.startswith("403 ") and "/api/" in f)]
            assert not unexpected, f"failed requests: {unexpected[:5]}"
            unexpected_console = [e for e in console_errors if not e.startswith("Failed to load resource")]
            assert not unexpected_console, unexpected_console[:5]
            ctx.close()
            browser.close()
    finally:
        cleanup_rtc(clear_mailpit=True)
