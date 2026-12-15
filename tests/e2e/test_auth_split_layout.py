"""FIX4 Phase 3 layout tests: split auth layout for /login and /signup.

Verifies at widths 320/375/768/1024/1366/1920 in light+dark and en+hi:
- no horizontal scroll and no element outside its card
- the required-star (*) sits on the same line as its label
- logo contrast ratio >= 4.5 against the form-panel background
- the context panel is hidden below tablet width and shown above it
- zero console errors
"""

import os

import pytest
from playwright.sync_api import sync_playwright

FRONTEND = os.getenv("CLASSSIGHT_FRONTEND_URL", "http://localhost:3000")

WIDTHS = [320, 375, 768, 1024, 1366, 1920]
THEMES = ["light", "dark"]
LANGS = ["en", "hi"]
PAGES = ["/login", "/signup"]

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
  for (const label of document.querySelectorAll('.cs-label')) {
    const star = label.querySelector('.cs-required-mark');
    if (!star) continue;
    const lr = label.getBoundingClientRect();
    const sr = star.getBoundingClientRect();
    // Same line: the star's vertical centre must sit inside the label's line box.
    const starCy = sr.top + sr.height / 2;
    const lineTop = lr.top;
    const lineBottom = lr.top + Math.max(lr.height, sr.bottom - sr.top);
    if (starCy < lineTop - 2 || starCy > lr.bottom + 2) {
      bad.push({label: label.textContent.trim().slice(0, 40),
        labelTop: Math.round(lr.top), labelBottom: Math.round(lr.bottom),
        starTop: Math.round(sr.top), starBottom: Math.round(sr.bottom)});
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
    if (alpha < 0.5) return null; // treat transparent as no background
    return parts.slice(0, 3);
  }
  const link = document.querySelector('.cs-auth-topbar .cs-brand-link, .cs-auth-topbar a');
  if (!link) return {ratio: 0, reason: 'no logo link'};
  // Measure the real logo ink: the wordmark "Class" tspan when present,
  // else the mark's ring stroke, else the link text colour.
  const inks = [...link.querySelectorAll('tspan')].map((el) => getComputedStyle(el).fill);
  const ringEl = link.querySelector('path[stroke]');
  if (ringEl) inks.push(getComputedStyle(ringEl).stroke);
  if (!inks.length) inks.push(getComputedStyle(link).color);
  const fgList = inks.map(parseColor).filter(Boolean);
  // Walk up for effective background.
  let bg = [255, 255, 255];
  let el = link;
  while (el && el !== document.documentElement) {
    const b = parseColor(getComputedStyle(el).backgroundColor);
    if (b) { bg = b; break; }
    el = el.parentElement;
  }
  if (!fgList.length) return {ratio: 0, reason: 'no fg color', inks};
  const ratios = fgList.map((fg) => {
    const l1 = lum(fg), l2 = lum(bg);
    return Math.round(((Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05)) * 100) / 100;
  });
  return {ratio: Math.min(...ratios), ratios, bg: `rgb(${bg})`};
}"""

PANEL_JS = """() => {
  const panel = document.querySelector('.cs-auth-brand-panel');
  if (!panel) return {exists: false};
  const cs = getComputedStyle(panel);
  const r = panel.getBoundingClientRect();
  return {exists: true, display: cs.display, width: Math.round(r.width)};
}"""


def _ctx(browser, width, theme, lang):
    ctx = browser.new_context(viewport={"width": width, "height": 800})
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
                    failures.append(f"{tag}: star not on label line {stars[:3]}")

                contrast = page.evaluate(CONTRAST_JS)
                if contrast.get("ratio", 0) < 4.5:
                    failures.append(f"{tag}: logo contrast {contrast}")

                panel = page.evaluate(PANEL_JS)
                visible = panel.get("display") not in (None, "none") and panel.get("width", 0) > 0
                if width < 1024 and visible:
                    failures.append(f"{tag}: context panel should be hidden below tablet")
                if width >= 1024 and not visible:
                    failures.append(f"{tag}: context panel missing at desktop width")

                if console_errors:
                    failures.append(f"{tag}: console {console_errors[:3]}")
            except Exception as exc:
                failures.append(f"{tag}: {exc}")
            finally:
                ctx.close()
        browser.close()
    assert not failures, "\n".join(failures)
