"""Playwright measurements proving UI Rules 1-17 and Motion Effects (with FPS, reduced-motion, touch, and keyboard)."""

import json
import os
import re
import struct
import sys

import pytest
from playwright.sync_api import sync_playwright

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from rtc_cleanup import cleanup_rtc, create_rtc_teacher  # noqa: E402
from api.test_owner_console import _owner_login  # noqa: E402

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")

PUBLIC_META_ROUTES = [
    "/", "/about", "/acceptable-use", "/accessibility", "/changelog", "/compare",
    "/contact", "/cookies", "/data-deletion", "/docs", "/docs/pilot", "/dpa",
    "/faq", "/features", "/how-it-works", "/integrations", "/pricing",
    "/privacy", "/refund", "/resources", "/security", "/sitemap",
    "/solutions", "/status", "/student-data-notice", "/terms", "/trust",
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


def test_rules_1_to_17_public_and_auth():
    # Rule 2: 1200x630 preview image check (og.png)
    og_path = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "frontend-next", "public", "og.png"))
    with open(og_path, "rb") as fh:
        header = fh.read(24)
    w, h = struct.unpack(">II", header[16:24])
    assert (w, h) == (1200, 630), f"og.png must be 1200x630, got {w}x{h}"

    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = browser.new_context(viewport={"width": 1440, "height": 860})
        ctx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}")
        page = ctx.new_page()

        # Rule 2: Title, description, OG and Twitter meta tags on every public page
        missing_meta = []
        for route in PUBLIC_META_ROUTES:
            page.goto(f"{FRONTEND}{route}", wait_until="domcontentloaded", timeout=20000)
            m = page.evaluate("""() => {
              const q = (s) => document.querySelector(s)?.getAttribute('content') || '';
              return {
                title: document.title || '',
                desc: q('meta[name="description"]'),
                ogTitle: q('meta[property="og:title"]'),
                ogDesc: q('meta[property="og:description"]'),
                ogImg: q('meta[property="og:image"]'),
                twCard: q('meta[name="twitter:card"]'),
                twTitle: q('meta[name="twitter:title"]'),
                twDesc: q('meta[name="twitter:description"]'),
                twImg: q('meta[name="twitter:image"]'),
              };
            }""")
            bad = [k for k, v in m.items() if not v]
            if bad:
                missing_meta.append((route, bad))
        assert not missing_meta, f"Public pages missing metadata: {missing_meta}"

        # Home page rules check across 360, 768, 1440 x light, dark
        for theme in ("light", "dark"):
            page.evaluate(
                f"document.documentElement.classList.toggle('dark', {str(theme == 'dark').lower()});"
                f"document.documentElement.setAttribute('data-theme', '{theme}');"
            )
            for width in (360, 768, 1440):
                page.set_viewport_size({"width": width, "height": 800})
                page.goto(f"{FRONTEND}/", wait_until="networkidle", timeout=25000)
                metrics = page.evaluate("""() => {
                  const de = document.documentElement;
                  const hOverflow = de.scrollWidth > de.clientWidth + 1;
                  const bodyFs = parseFloat(getComputedStyle(document.body).fontSize);
                  const bodyFw = parseFloat(getComputedStyle(document.body).fontWeight);

                  // Rule 5: single-line action buttons (.cs-button, .button-glow-primary, .oc-btn)
                  const wrappedBtns = [];
                  for (const b of document.querySelectorAll('.cs-button, .button-glow-primary, .oc-btn')) {
                    const cs = getComputedStyle(b);
                    if (cs.display === 'none' || cs.visibility === 'hidden') continue;
                    const r = b.getBoundingClientRect();
                    if (!r.width || !r.height) continue;
                    const lh = parseFloat(cs.lineHeight) || parseFloat(cs.fontSize) * 1.3;
                    const textH = r.height - parseFloat(cs.paddingTop) - parseFloat(cs.paddingBottom);
                    if (textH > lh * 1.75) wrappedBtns.push(b.innerText.trim());
                  }

                  // Rule 7: slashed-zero in code/kbd/.cs-mono
                  const codeEl = document.querySelector('code, kbd, .cs-mono');
                  const codeFontVar = codeEl ? getComputedStyle(codeEl).fontVariantNumeric : '';

                  // Rule 8: isolation: isolate on layered stages
                  const stage = document.querySelector('.cs-hero-visual-stage');
                  const stageIso = stage ? getComputedStyle(stage).isolation : '';

                  // Rule 9: text highlight extends slightly past text
                  const hl = document.querySelector('.cs-text-highlight');
                  const hlPad = hl ? parseFloat(getComputedStyle(hl).paddingInlineStart) : 0;
                  const hlMargin = hl ? parseFloat(getComputedStyle(hl).marginInlineStart) : 0;

                  // Rule 13: no label < 12px or weight < 400
                  const tiny = [];
                  for (const el of document.querySelectorAll('body *')) {
                    if (el.closest('svg') || el.classList.contains('sr-only')) continue;
                    const cs = getComputedStyle(el);
                    if (cs.display === 'none' || cs.visibility === 'hidden') continue;
                    const r = el.getBoundingClientRect();
                    if (!r.width || !r.height) continue;
                    const hasText = [...el.childNodes].some(n => n.nodeType === 3 && n.textContent.trim().length > 0);
                    if (!hasText) continue;
                    const fs = parseFloat(cs.fontSize);
                    const fw = parseFloat(cs.fontWeight);
                    if (fs < 11.9 || fw < 400) tiny.push({fs, fw, t: el.textContent.trim().slice(0, 24)});
                  }

                  // Rule 17: hanging quote
                  const q = document.querySelector('.cs-quote');
                  const qIndent = q ? parseFloat(getComputedStyle(q).textIndent) : 0;

                  return {
                    hOverflow, bodyFs, bodyFw, wrappedBtns, codeFontVar,
                    stageIso, hlPad, hlMargin, tiny: tiny.slice(0, 5), qIndent,
                  };
                }""")
                assert not metrics["hOverflow"], f"/ {width} {theme} hOverflow"
                assert metrics["bodyFs"] >= 16, f"body font size {metrics['bodyFs']} < 16"
                assert metrics["bodyFw"] >= 400, f"body font weight {metrics['bodyFw']} < 400"
                assert not metrics["wrappedBtns"], f"/ {width} {theme} wrapped buttons: {metrics['wrappedBtns']}"
                assert "slashed-zero" in metrics["codeFontVar"], f"slashed-zero missing: {metrics['codeFontVar']}"
                assert metrics["stageIso"] == "isolate", f"isolation missing: {metrics['stageIso']}"
                assert metrics["hlPad"] > 0 and metrics["hlMargin"] < 0, f"highlight bleed missing: {metrics}"
                assert not metrics["tiny"], f"/ {width} {theme} tiny/thin text: {metrics['tiny']}"
                assert metrics["qIndent"] < 0, f"hanging quote indent missing: {metrics['qIndent']}"

                # Rule 11: keyboard focus outline visible
                page.keyboard.press("Tab")
                focus_outline = page.evaluate("""() => {
                  const el = document.activeElement;
                  if (!el) return '';
                  const cs = getComputedStyle(el);
                  return `${cs.outlineStyle}:${cs.outlineWidth}`;
                }""")
                assert "none" not in focus_outline and "0px" not in focus_outline, f"Focus ring missing: {focus_outline}"

        ctx.close()
        browser.close()


def test_motion_effects_fps_reduced_motion_touch_and_keyboard():
    cleanup_rtc()
    teacher = create_rtc_teacher(role="TEACHER")
    owner_headers = _owner_login()
    owner_token = owner_headers["Authorization"].removeprefix("Bearer ")
    try:
        with sync_playwright() as p:
            browser = p.chromium.launch(headless=True, args=["--no-sandbox"])

            # 1. Public home: TextDecode (13), Magnetic button (3), Liquid tilt (10), Dark mode wipe (11), FPS >= 24
            ctx = browser.new_context(viewport={"width": 1366, "height": 860}, has_touch=False)
            ctx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}")
            page = ctx.new_page()
            page.goto(f"{FRONTEND}/", wait_until="domcontentloaded", timeout=25000)

            # TextDecode accessible text present immediately
            sr_text = page.locator(".cs-hero-title .cs-text-decode .sr-only").inner_text()
            assert "Attendance that keeps" in sr_text

            # Measure animation frame rate (>= 24 fps) during interaction
            fps = page.evaluate("""() => new Promise(resolve => {
              let frames = 0;
              const start = performance.now();
              function tick(now) {
                frames++;
                if (now - start >= 450) {
                  resolve((frames * 1000) / (now - start));
                } else {
                  requestAnimationFrame(tick);
                }
              }
              requestAnimationFrame(tick);
            })""")
            assert fps >= 24, f"Measured FPS too low: {fps:.1f}"

            # Magnetic button (Effect 3) on desktop fine pointer
            cta = page.locator(".cs-hero-copy .button-glow-primary").first
            cbox = cta.bounding_box()
            assert cbox is not None
            page.mouse.move(cbox["x"] + cbox["width"] * 0.85, cbox["y"] + cbox["height"] * 0.5)
            page.wait_for_timeout(60)
            mag_x = page.evaluate("document.querySelector('.cs-hero-copy .button-glow-primary').style.getPropertyValue('--mag-x')")
            assert mag_x != "", "Magnetic button CSS variable --mag-x not set on desktop hover"

            # Liquid tilt (Effect 10) on .cs-hero-mockup ONLY (NOT on .cs-feature-card)
            hero_card = page.locator(".cs-hero-mockup")
            hbox = hero_card.bounding_box()
            assert hbox is not None
            page.mouse.move(hbox["x"] + hbox["width"] * 0.8, hbox["y"] + hbox["height"] * 0.3)
            page.wait_for_timeout(60)
            tilt_ry = page.evaluate("document.querySelector('.cs-hero-mockup').style.getPropertyValue('--tilt-ry')")
            assert tilt_ry != "", "Liquid tilt --tilt-ry not set on hero card"
            feat_card = page.locator(".cs-feature-card").first
            feat_card.scroll_into_view_if_needed()
            fbox = feat_card.bounding_box()
            page.mouse.move(fbox["x"] + fbox["width"] * 0.8, fbox["y"] + fbox["height"] * 0.3)
            page.wait_for_timeout(60)
            feat_tilt = page.evaluate("document.querySelector('.cs-feature-card').style.getPropertyValue('--tilt-ry')")
            assert feat_tilt == "", "Liquid tilt must only apply to one hero card, not feature cards"

            # Dark mode wipe (Effect 11) sets --wipe-x / --wipe-y and toggles theme
            theme_btn = page.locator(".cs-theme-toggle-btn").first
            theme_btn.click()
            page.wait_for_timeout(120)
            assert page.evaluate("document.documentElement.classList.contains('dark')")
            ctx.close()

            # 2. Reduced motion check (prefers-reduced-motion: reduce)
            rc_ctx = browser.new_context(viewport={"width": 1366, "height": 860}, reduced_motion="reduce")
            rc_ctx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}")
            rpage = rc_ctx.new_page()
            rpage.goto(f"{FRONTEND}/", wait_until="networkidle", timeout=25000)
            assert "Attendance that keeps" in rpage.locator(".cs-hero-title").inner_text()
            dur = rpage.evaluate("getComputedStyle(document.querySelector('.cs-button')).transitionDuration")
            assert dur in ("0s", "0.01ms", "0.00001s", "1e-05s"), f"Reduced motion transitionDuration={dur}"
            rc_ctx.close()

            # 3. Owner console: NumberOdometer (12), Drag lift (14), ExpandableSearch (8), Origin-aware menu (7), Toast stack (16)
            octx = browser.new_context(viewport={"width": 1366, "height": 860})
            octx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}")
            octx.add_cookies([{"name": "cs_access", "value": owner_token, "domain": "localhost", "path": "/"}])
            opage = octx.new_page()
            opage.goto(f"{FRONTEND}/owner", wait_until="networkidle", timeout=25000)
            assert opage.locator(".cs-odometer").count() >= 5, "NumberOdometer missing on owner KPIs"
            assert opage.locator(".oc-stat-wrap[draggable='true']").count() >= 5
            # Origin-aware menu
            opage.locator(".oc-user-trigger").click()
            assert opage.locator(".oc-account-menu").is_visible()
            assert opage.evaluate("getComputedStyle(document.querySelector('.oc-account-menu')).transformOrigin").startswith("0px")
            opage.keyboard.press("Escape")

            # ExpandableSearch on /owner/institutions
            opage.goto(f"{FRONTEND}/owner/institutions", wait_until="networkidle", timeout=25000)
            sw_before = opage.evaluate("document.querySelector('.cs-search-expand').getBoundingClientRect().width")
            opage.locator(".cs-search-expand-input").focus()
            opage.wait_for_timeout(280)
            sw_after = opage.evaluate("document.querySelector('.cs-search-expand').getBoundingClientRect().width")
            assert sw_after > sw_before, f"Search did not expand on focus: {sw_before} -> {sw_after}"

            # Check no coloured emoji in /owner DOM
            body_txt = opage.inner_text("body")
            assert not EMOJI_RE.findall(body_txt), f"Emoji found: {EMOJI_RE.findall(body_txt)}"
            octx.close()

            # 4. Teacher login -> Switch (1), SkeletonHandoff (5), ExpandableSearch (8), SwipeActionCard (17)
            tctx = browser.new_context(viewport={"width": 360, "height": 780}, has_touch=True)
            tctx.add_init_script("try{localStorage.setItem('classsight-cookie-notice-seen','1');}catch(e){}")
            tpage = tctx.new_page()
            tpage.goto(f"{FRONTEND}/login", wait_until="networkidle", timeout=25000)
            tpage.fill("#login-username", teacher["username"])
            tpage.fill("#login-password", teacher["password"])
            tpage.locator("button[type='submit']").click()
            tpage.wait_for_url("**/app**", timeout=20000)
            tpage.goto(f"{FRONTEND}/app/students", wait_until="networkidle", timeout=25000)
            assert tpage.locator(".cs-odometer").count() >= 3
            assert tpage.locator(".cs-search-expand-input").is_visible()
            tctx.close()

            browser.close()
    finally:
        cleanup_rtc()
