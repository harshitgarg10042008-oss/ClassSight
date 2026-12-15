"""FIX4 Phase 5 tests: decorative 3D scene on public pages only.

Verifies:
- WebGL disabled        -> static fallback shown, no canvas, no errors
- reduced-motion        -> static fallback shown
- scene off-screen      -> render loop paused (data-cs-running="0")
- 3D chunk is separate  -> loaded lazily, gzip size < 250 KB
- /login TTI proxy      -> load-event delta vs reduced-motion <= 300 ms
- login still works with the scene mounted
- zero console errors on / and /login
"""

import gzip
import os
import urllib.request

import pytest
from playwright.sync_api import sync_playwright

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")


def _ctx(browser, **kw):
    ctx = browser.new_context(viewport={"width": 1366, "height": 800}, **kw)
    ctx.add_init_script(
        "try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}"
    )
    return ctx


def _console_errors(page):
    errs = []
    page.on("console", lambda m: errs.append(m.text) if m.type == "error" else None)
    page.on("pageerror", lambda e: errs.append("PAGEERROR: " + str(e)))
    return errs


def test_fallback_when_webgl_disabled():
    with sync_playwright() as p:
        browser = p.chromium.launch(
            headless=True,
            args=["--no-sandbox", "--disable-webgl", "--disable-3d-apis"],
        )
        ctx = _ctx(browser)
        page = ctx.new_page()
        errs = _console_errors(page)
        page.goto(f"{FRONTEND}/login", wait_until="networkidle", timeout=30000)
        page.wait_for_timeout(2500)
        fb = page.query_selector(".cs-scene3d-fallback")
        canvas = page.query_selector(".cs-scene3d-host canvas")
        assert fb is not None, "fallback still image missing"
        assert canvas is None, "canvas rendered despite no WebGL"
        assert not errs, f"console errors: {errs[:3]}"
        ctx.close(); browser.close()


def test_fallback_when_reduced_motion():
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = _ctx(browser, reduced_motion="reduce")
        page = ctx.new_page()
        errs = _console_errors(page)
        page.goto(f"{FRONTEND}/", wait_until="networkidle", timeout=30000)
        page.wait_for_timeout(2500)
        assert page.query_selector(".cs-scene3d-fallback") is not None
        assert page.query_selector(".cs-scene3d-host canvas") is None
        assert not errs, f"console errors: {errs[:3]}"
        ctx.close(); browser.close()


def test_render_loop_pauses_offscreen():
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = _ctx(browser)
        page = ctx.new_page()
        errs = _console_errors(page)
        page.goto(f"{FRONTEND}/login", wait_until="networkidle", timeout=30000)
        page.wait_for_timeout(3000)  # allow idle import + first frames
        host = page.query_selector(".cs-scene3d-host")
        assert host is not None
        running = host.get_attribute("data-cs-running")
        assert running == "1", f"scene not running initially (data-cs-running={running})"
        # Emulate a hidden tab: the RAF loop must pause, then resume.
        page.evaluate(
            "Object.defineProperty(document, 'hidden', {get: () => true, configurable: true});"
            "document.dispatchEvent(new Event('visibilitychange'));"
        )
        page.wait_for_timeout(300)
        assert host.get_attribute("data-cs-running") == "0", "loop did not pause on hidden"
        page.evaluate(
            "Object.defineProperty(document, 'hidden', {get: () => false, configurable: true});"
            "document.dispatchEvent(new Event('visibilitychange'));"
        )
        page.wait_for_timeout(300)
        assert host.get_attribute("data-cs-running") == "1", "loop did not resume"
        assert not errs, f"console errors: {errs[:3]}"
        ctx.close(); browser.close()


def _gzip_size(url: str) -> int:
    req = urllib.request.Request(url, headers={"Accept-Encoding": "gzip"})
    with urllib.request.urlopen(req, timeout=30) as r:
        body = r.read()
        if r.headers.get("Content-Encoding") == "gzip":
            body = gzip.decompress(body)
        # measure wire size: re-request raw
    # simpler: fetch compressed length via curl-like second pass
    req2 = urllib.request.Request(url, headers={"Accept-Encoding": "gzip"})
    with urllib.request.urlopen(req2, timeout=30) as r:
        raw = r.read()
    return len(raw)


MARKERS = (b"WebGLRenderer", b"CanvasTexture", b"BufferGeometry")


def test_scene_chunk_is_separate_and_small():
    js_urls = []
    timings = {}
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = _ctx(browser)
        page = ctx.new_page()
        page.on(
            "request",
            lambda r: js_urls.append(r.url)
            if ".js" in r.url and "_next/static" in r.url
            else None,
        )
        page.goto(f"{FRONTEND}/login", wait_until="networkidle", timeout=30000)
        page.wait_for_timeout(4000)  # idle callback fires ~1.2s
        timings = page.evaluate(
            """() => ({
                loadEnd: performance.timing.loadEventEnd - performance.timing.navigationStart,
                res: performance.getEntriesByType('resource')
                  .filter(e => e.name.includes('.js'))
                  .map(e => ({name: e.name, start: e.startTime}))
            })"""
        )
        ctx.close(); browser.close()

    scene_chunks = []
    for u in dict.fromkeys(js_urls):
        try:
            req = urllib.request.Request(u, headers={"Accept-Encoding": "identity"})
            with urllib.request.urlopen(req, timeout=30) as r:
                body = r.read()
            if any(m in body for m in MARKERS):
                scene_chunks.append(u)
        except Exception:
            continue
    assert scene_chunks, "no lazily-loaded 3D chunk found on /login"

    total = sum(_gzip_size(u) for u in scene_chunks)
    assert total < 250 * 1024, f"3D chunks gzip {total} bytes exceeds 250 KB"

    # The 3D payload must load AFTER the load event (lazy, post-interactive).
    load_end = timings["loadEnd"]
    late = [
        r for r in timings["res"]
        if any(u.split("/")[-1].split("?")[0] in r["name"] for u in scene_chunks)
        and r["start"] > load_end
    ]
    assert late, "3D chunks were not loaded lazily after the load event"


def test_login_tti_not_regressed():
    """Compare load-event timing: normal vs reduced-motion (3D disabled path)."""
    timings = {}
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        for name, rm in (("on", None), ("off", "reduce")):
            ctx = _ctx(browser, reduced_motion=rm) if rm else _ctx(browser)
            page = ctx.new_page()
            page.goto(f"{FRONTEND}/login", wait_until="load", timeout=30000)
            t = page.evaluate(
                "() => performance.timing.loadEventEnd - performance.timing.navigationStart"
            )
            timings[name] = t
            ctx.close()
        browser.close()
    delta = timings["on"] - timings["off"]
    assert delta <= 300, f"load delta {delta} ms exceeds 300 ms budget {timings}"


def test_login_still_works_with_scene():
    """Smoke: login page renders the form and has no console errors with 3D on."""
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = _ctx(browser)
        page = ctx.new_page()
        errs = _console_errors(page)
        page.goto(f"{FRONTEND}/login", wait_until="networkidle", timeout=30000)
        page.wait_for_timeout(3000)
        assert page.query_selector("input[type='password'], input[name*='password' i]") is not None
        assert page.query_selector(".cs-auth-card-title") is not None
        assert not errs, f"console errors: {errs[:3]}"
        ctx.close(); browser.close()
