// WCAG 2.1 AA contrast check for the central design tokens, both themes.
// Parses styles/tokens.css, resolves var() references, and asserts >= 4.5:1
// for text/background pairs (>= 3:1 for large button labels is checked at 4.5 too
// where feasible; failures are reported, not hidden).
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const css = readFileSync(join(root, 'styles', 'tokens.css'), 'utf8');

function block(selector) {
  const start = css.indexOf(selector);
  if (start === -1) throw new Error(`selector not found: ${selector}`);
  const open = css.indexOf('{', start);
  let depth = 0, end = open;
  for (let i = open; i < css.length; i++) {
    if (css[i] === '{') depth++;
    else if (css[i] === '}') { depth--; if (depth === 0) { end = i; break; } }
  }
  const vars = {};
  for (const m of css.slice(open + 1, end).matchAll(/(--[\w-]+)\s*:\s*([^;]+);/g)) {
    vars[m[1]] = m[2].trim();
  }
  return vars;
}

function resolve(vars, name, seen = new Set()) {
  let v = vars[name];
  if (v === undefined) return undefined;
  const ref = v.match(/^var\((--[\w-]+)\)$/);
  if (ref) {
    if (seen.has(ref[1])) return undefined;
    seen.add(ref[1]);
    return resolve(vars, ref[1], seen);
  }
  return v;
}

function luminance(hex) {
  const h = hex.replace('#', '');
  const full = h.length === 3 ? h.split('').map((c) => c + c).join('') : h;
  const [r, g, b] = [0, 2, 4].map((i) => parseInt(full.slice(i, i + 2), 16) / 255)
    .map((c) => (c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4)));
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

function contrast(a, b) {
  const [l1, l2] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (l1 + 0.05) / (l2 + 0.05);
}

const themes = {
  light: block(':root {'),
  dark: block(':root.dark {'),
};
// Merge: dark overrides light for shared names.
const lightVars = { ...themes.light };
const darkVars = { ...themes.light, ...themes.dark };

// [label, foreground token, background token, minimum ratio]
const checks = [
  ['body text on page', '--text', '--paper', 4.5],
  ['body text on card', '--text', '--surface', 4.5],
  ['muted text on card', '--text-muted', '--surface', 4.5],
  ['link on card', '--link', '--surface', 4.5],
  ['primary button label', '#ffffff', '--lagoon-600', 4.5],
  ['danger text on card', '--danger', '--surface', 4.5],
  ['warning text on card', '--warning', '--surface', 4.5],
  ['tier auto text/bg', '--tier-auto-text', '--tier-auto-bg', 4.5],
  ['tier review text/bg', '--tier-review-text', '--tier-review-bg', 4.5],
  ['tier unknown text/bg', '--tier-unknown-text', '--tier-unknown-bg', 4.5],
  ['tier absent text/bg', '--tier-absent-text', '--tier-absent-bg', 4.5],
];

let failures = 0;
for (const [themeName, vars] of [['light', lightVars], ['dark', darkVars]]) {
  console.log(`\n== ${themeName} theme ==`);
  for (const [label, fgTok, bgTok, min] of checks) {
    const fgRaw = fgTok.startsWith('#') ? fgTok : resolve(vars, fgTok);
    const bg = resolve(vars, bgTok);
    if (!fgRaw || !bg) { console.log(`SKIP ${label}: unresolved token`); continue; }
    const ratio = contrast(fgRaw, bg);
    const ok = ratio >= min;
    if (!ok) failures++;
    console.log(`${ok ? 'PASS' : 'FAIL'} ${label}: ${fgRaw} on ${bg} = ${ratio.toFixed(2)}:1 (need ${min}:1)`);
  }
  // Dark-theme primary button: spec says #121417 text on #34D399.
  if (themeName === 'dark') {
    const ratio = contrast('#121417', resolve(vars, '--lagoon-400'));
    const ok = ratio >= 4.5;
    if (!ok) failures++;
    console.log(`${ok ? 'PASS' : 'FAIL'} dark primary button label: #121417 on ${resolve(vars, '--lagoon-400')} = ${ratio.toFixed(2)}:1 (need 4.5:1)`);
  }
}

if (failures > 0) {
  console.error(`\n${failures} contrast check(s) failed`);
  process.exit(1);
}
console.log('\nAll contrast checks passed.');
