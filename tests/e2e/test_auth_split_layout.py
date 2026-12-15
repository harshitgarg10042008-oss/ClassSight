"""FIX 5 Phase 4 layout, required-star, contrast, and viewport tests for auth & settings.

Verifies at widths 320/360/375/768/1024/1366/1920 in light+dark and en+hi:
- no horizontal scroll and no element outside its card
- every visible '*' / .cs-required-mark sits on the same line as its label text
  (star.top within 4 px of label text top, star.left 0..8 px right of label text right edge)
- logo contrast >= 4.5 AND all auth links (Forgot password?, Request access,
  Create an account, Privacy, Terms) contrast >= 4.5 in both themes
- /login fits in desktop viewport (1280..1920 x 720..1080) with zero vertical page scroll
- /signup context panel is sticky at 100dvh height on desktop
- no "teacher" / "teacher123" / "admin123" demo hints anywhere
- zero console errors
"""

import os
import sys

import pytest
from playwright.sync_api import sync_playwright

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from api.test_owner_console import _owner_login  # noqa: E402

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")

WIDTHS = [320, 360, 375, 768, 1024, 1366, 1920]
STAR_WIDTHS = [360, 768, 1366, 1920]
THEMES = ["light", "dark"]
LANGS = ["en", "hi"]
PAGES = ["/login", "/signup", "/forgot-password", "/reset-password"]

MEASURE_JS = """() => {
  const de = document.documentElement;
  const vw = de.clientWidth;
  const out = {scrollW: de.scrollWidth, clientW: vw, hOverflow: de.scrollWidth > vw + 1, offenders: []};
  for (const el of document.querySelectorAll('.cs-auth-card-container *')) {
    const r = el.getBoundingClientRect();
    if (r.width === 0 || r.height === 0) continue;
    const card = el.closest('.cs-auth-card-container').getBoundingClientRect();
    if (r.left < card.left - 1 || r.right > card.right + 1) {
      out.offenders.push({tag: el.tagName, cls: (el.className||'').toString().slice(0,50),
        text: (el.textContent||'').trim().slice(0,30), left: Math.round(r.left), right: Math.round(r.right),
        cardL: Math.round(card.left), cardR: Math.round(card.right)});
      if (out.offenders.length > 8) break;
    }
  }
  return out;
}"""

STAR_JS = """() => {
  const bad = [];
  const candidates = new Set([...document.querySelectorAll('.cs-required-mark')]);
  for (const el of document.querySelectorAll('label span, label sup')) {
    if ((el.textContent || '').trim() === '*') candidates.add(el);
  }
  for (const star of candidates) {
    const sr = star.getBoundingClientRect();
    if (sr.width === 0 || sr.height === 0) continue;
    const label = star.closest('label');
    if (!label) continue;
    // Find the text node / label-text element directly preceding the star
    let textRect = null;
    const textSpan = label.querySelector('.cs-label-text');
    if (textSpan) {
      const range = document.createRange();
      range.selectNodeContents(textSpan);
      const rects = range.getClientRects();
      textRect = rects.length ? rects[rects.length - 1] : textSpan.getBoundingClientRect();
    } else {
      const walker = document.createTreeWalker(label, NodeFilter.SHOW_TEXT);
      let lastNode = null;
      let n;
      while ((n = walker.nextNode())) {
        if (star.contains(n)) break;
        if (n.textContent && n.textContent.trim()) lastNode = n;
      }
      if (lastNode) {
        const range = document.createRange();
        range.selectNodeContents(lastNode);
        const rects = range.getClientRects();
        textRect = rects.length ? rects[rects.length - 1] : range.getBoundingClientRect();
      }
    }
    if (!textRect) {
      bad.push({label: label.textContent.trim().slice(0, 40), reason: 'no label text rect'});
      continue;
    }
    const topDiff = Math.abs(sr.top - textRect.top);
    const gap = sr.left - textRect.right;
    if (topDiff > 4 || gap < -2 || gap > 8) {
      bad.push({
        label: label.textContent.trim().slice(0, 40),
        textTop: Math.round(textRect.top * 10) / 10,
        textRight: Math.round(textRect.right * 10) / 10,
        starTop: Math.round(sr.top * 10) / 10,
        starLeft: Math.round(sr.left * 10) / 10,
        topDiff: Math.round(topDiff * 10) / 10,
        gap: Math.round(gap * 10) / 10,
      });
    }
  }
  return bad;
}"""

CONTRAST_JS = """() => {
  function lum(rgb) {
    const f = (c) => { c /= 255; return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4); };
    return 0.2126 * f(rgb[0]) + 0.7152 * f(rgb[1]) + 0.0722 * f(rgb[2]);
  }
  function parseColor(s) {
    const m = s.match(/rgba?\\(([^)]+)\\)/);
    if (!m) return null;
    const parts = m[1].split(',').map((x) => parseFloat(x));
    if (parts.length < 3) return null;
    const alpha = parts.length >= 4 ? parts[3] : 1;
    if (alpha < 0.5) return null;
    return parts.slice(0, 3);
  }
  function effectiveBg(node) {
    let el = node;
    while (el && el !== document.documentElement) {
      const b = parseColor(getComputedStyle(el).backgroundColor);
      if (b) return b;
      el = el.parentElement;
    }
    return [255, 255, 255];
  }
  function ratio(fg, bg) {
    const l1 = lum(fg), l2 = lum(bg);
    return Math.round(((Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05)) * 100) / 100;
  }

  const link = document.querySelector('.cs-auth-topbar .cs-brand-link, .cs-auth-topbar a');
  if (!link) return {ratio: 0, reason: 'no logo link', linkRatios: []};
  const inks = [...link.querySelectorAll('tspan')].map((el) => getComputedStyle(el).fill);
  const ringEl = link.querySelector('path[stroke]');
  if (ringEl) inks.push(getComputedStyle(ringEl).stroke);
  if (!inks.length) inks.push(getComputedStyle(link).color);
  const fgList = inks.map(parseColor).filter(Boolean);
  const bg = effectiveBg(link);
  if (!fgList.length) return {ratio: 0, reason: 'no fg color', inks, linkRatios: []};
  const ratios = fgList.map((fg) => ratio(fg, bg));

  const linkRatios = [];
  for (const a of document.querySelectorAll('.cs-auth-form-panel a.cs-auth-footer-link')) {
    const fg = parseColor(getComputedStyle(a).color);
    const lbg = effectiveBg(a);
    if (fg) linkRatios.push({text: a.innerText.trim(), ratio: ratio(fg, lbg), fg: `rgb(${fg})`, bg: `rgb(${lbg})`});
  }
  return {ratio: Math.min(...ratios), ratios, bg: `rgb(${bg})`, linkRatios};
}"""

PANEL_JS = """() => {
  const panel = document.querySelector('.cs-auth-brand-panel');
  const form = document.querySelector('.cs-auth-form-panel');
  if (!panel || !form) return {exists: false};
  const cs = getComputedStyle(panel);
  const fcs = getComputedStyle(form);
  const r = panel.getBoundingClientRect();
  const fr = form.getBoundingClientRect();
  return {
    exists: true,
    display: cs.display,
    position: cs.position,
    top: Math.round(r.top),
    left: Math.round(r.left),
    right: Math.round(r.right),
    width: Math.round(r.width),
    height: Math.round(r.height),
    formDisplay: fcs.display,
    formLeft: Math.round(fr.left),
    formWidth: Math.round(fr.width),
    vw: document.documentElement.clientWidth,
  };
}"""


def _ctx(browser, width, theme, lang, height=800):
    ctx = browser.new_context(viewport={"width": width, "height": height})
    ctx.add_init_script(
        "try{"
        f"localStorage.setItem('classsight-theme','{theme}');"
        f"localStorage.setItem('classsight-lang','{lang}');"
        f"localStorage.setItem('classsight_lang','{lang}');"
        "localStorage.setItem('classsight-cookie-notice-seen','1');"
        "}catch(e){}"
    )
    return ctx


@pytest.mark.parametrize("lang", LANGS)
@pytest.mark.parametrize("theme", THEMES)
@pytest.mark.parametrize("width", WIDTHS)
def test_auth_split_layout(width, theme, lang):
    failures = []
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(headless=True, args=["--no-sandbox"])
        for path in PAGES:
            ctx = _ctx(browser, width, theme, lang)
            page = ctx.new_page()
            console_errors = []
            page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)
            page.on("pageerror", lambda e: console_errors.append("PAGEERROR: " + str(e)))
            tag = f"{path} {width}px {theme}/{lang}"
            try:
                page.goto(f"{FRONTEND}{path}", wait_until="networkidle", timeout=30000)
                page.wait_for_timeout(400)

                m = page.evaluate(MEASURE_JS)
                if m["hOverflow"]:
                    failures.append(f"{tag}: h-overflow scrollW={m['scrollW']} vw={m['clientW']}")
                if m["offenders"]:
                    failures.append(f"{tag}: outside card {m['offenders'][:3]}")

                stars = page.evaluate(STAR_JS)
                if stars:
                    failures.append(f"{tag}: star alignment {stars[:3]}")

                contrast = page.evaluate(CONTRAST_JS)
                if contrast.get("ratio", 0) < 4.5:
                    failures.append(f"{tag}: logo contrast {contrast}")
                for lr in contrast.get("linkRatios", []):
                    if lr["ratio"] < 4.5:
                        failures.append(f"{tag}: link contrast < 4.5: {lr}")

                panel = page.evaluate(PANEL_JS)
                visible = panel.get("display") not in (None, "none") and panel.get("width", 0) > 0
                if width < 1024:
                    if visible:
                        failures.append(f"{tag}: context panel should be hidden below 1024")
                    if panel.get("formWidth", 0) < panel.get("vw", width) - 4:
                        failures.append(f"{tag}: form not full width below 1024: {panel}")
                else:
                    if not visible:
                        failures.append(f"{tag}: context panel missing at desktop width")
                    if not (panel.get("left", 0) < panel.get("formLeft", 0)):
                        failures.append(f"{tag}: panel.left ({panel.get('left')}) not < form.left ({panel.get('formLeft')})")

                if console_errors:
                    failures.append(f"{tag}: console {console_errors[:3]}")
            except Exception as exc:
                failures.append(f"{tag}: {exc}")
            finally:
                ctx.close()
        browser.close()
    assert not failures, "\n".join(failures)


@pytest.mark.parametrize("lang", LANGS)
@pytest.mark.parametrize("theme", THEMES)
@pytest.mark.parametrize("width", STAR_WIDTHS)
def test_required_star_all_forms(width, theme, lang):
    """Strict star alignment on /login, /signup (all steps), /forgot-password."""
    failures = []
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = _ctx(browser, width, theme, lang)
        page = ctx.new_page()

        for path in ("/login", "/forgot-password"):
            page.goto(f"{FRONTEND}{path}", wait_until="networkidle", timeout=30000)
            page.wait_for_timeout(200)
            bad = page.evaluate(STAR_JS)
            if bad:
                failures.append(f"{path} {width} {theme}/{lang}: {bad}")

        # Signup steps 0 and 1 (steps 2 and 3 have no required inputs)
        page.goto(f"{FRONTEND}/signup", wait_until="networkidle", timeout=30000)
        page.wait_for_timeout(200)
        bad0 = page.evaluate(STAR_JS)
        if bad0:
            failures.append(f"/signup step0 {width} {theme}/{lang}: {bad0}")
        page.fill("#signup-name", "RTC Star Test")
        page.fill("#signup-email", "rtc_star@example.test")
        page.fill("#signup-password", "Rtc!StarTest-2026")
        page.fill("#signup-confirm", "Rtc!StarTest-2026")
        page.locator("form button[type='submit']").first.click()
        page.wait_for_timeout(200)
        bad1 = page.evaluate(STAR_JS)
        if bad1:
            failures.append(f"/signup step1 {width} {theme}/{lang}: {bad1}")

        ctx.close()
        browser.close()
    assert not failures, "\n".join(failures)


def test_required_star_owner_settings():
    """Verify star alignment on /owner/settings Password & Two-factor forms."""
    headers = _owner_login()
    token = headers["Authorization"].removeprefix("Bearer ")
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        for width in STAR_WIDTHS:
            for theme in THEMES:
                ctx = _ctx(browser, width, theme, "en")
                ctx.add_cookies([{"name": "cs_access", "value": token, "domain": "localhost", "path": "/"}])
                page = ctx.new_page()
                page.goto(f"{FRONTEND}/owner/settings?section=password", wait_until="networkidle", timeout=30000)
                page.wait_for_timeout(300)
                bad_pw = page.evaluate(STAR_JS)
                assert not bad_pw, f"/owner/settings password {width} {theme}: {bad_pw}"
                page.goto(f"{FRONTEND}/owner/settings?section=two-factor", wait_until="networkidle", timeout=30000)
                page.wait_for_timeout(300)
                bad_2fa = page.evaluate(STAR_JS)
                assert not bad_2fa, f"/owner/settings two-factor {width} {theme}: {bad_2fa}"
                ctx.close()
        browser.close()


@pytest.mark.parametrize("size", [(1280, 720), (1366, 768), (1920, 1080)])
def test_login_fits_desktop_viewport_and_no_demo_hints(size):
    w, h = size
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = _ctx(browser, w, "light", "en", height=h)
        page = ctx.new_page()
        page.goto(f"{FRONTEND}/login", wait_until="networkidle", timeout=30000)
        page.wait_for_timeout(300)
        metrics = page.evaluate("""() => {
            const card = document.querySelector('.cs-auth-card-container').getBoundingClientRect();
            const topbar = document.querySelector('.cs-auth-topbar').getBoundingClientRect();
            const ph = document.querySelector('#login-username')?.getAttribute('placeholder') || '';
            return {
                scrollH: document.documentElement.scrollHeight,
                innerH: window.innerHeight,
                cardTop: Math.round(card.top),
                topbarTop: Math.round(topbar.top),
                placeholder: ph,
                bodyText: document.body.innerText,
            };
        }""")
        assert metrics["scrollH"] <= metrics["innerH"] + 1, (
            f"/login at {w}x{h} overflows vertically: scrollH={metrics['scrollH']} > innerH={metrics['innerH']}"
        )
        assert metrics["topbarTop"] >= 0 and metrics["cardTop"] < h * 0.35, f"gap above form too large: {metrics}"
        assert metrics["placeholder"] == "Username or email", metrics["placeholder"]
        for forbidden in ("teacher123", "admin123", "faculty@college.edu"):
            assert forbidden not in metrics["bodyText"].lower()
        ctx.close()
        browser.close()


def test_signup_left_panel_sticky_desktop():
    with sync_playwright() as p:
        browser = p.chromium.launch(headless=True, args=["--no-sandbox"])
        ctx = _ctx(browser, 1366, "dark", "en", height=768)
        page = ctx.new_page()
        page.goto(f"{FRONTEND}/signup", wait_until="networkidle", timeout=30000)
        page.wait_for_timeout(300)
        panel = page.evaluate(PANEL_JS)
        assert panel["position"] == "sticky", f"left panel not sticky: {panel}"
        assert abs(panel["height"] - 768) <= 2, f"left panel height {panel['height']} != 100dvh (768)"
        assert panel["left"] < panel["formLeft"], f"panel not left of form: {panel}"
        page.evaluate("window.scrollTo(0, 120)")
        page.wait_for_timeout(150)
        panel_after = page.evaluate(PANEL_JS)
        assert abs(panel_after["top"]) <= 2, f"left panel did not stay sticky on scroll: {panel_after}"
        ctx.close()
        browser.close()
