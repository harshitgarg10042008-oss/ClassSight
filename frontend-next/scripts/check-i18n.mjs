// FIX4: en/hi translation key-parity check.
// Fails (exit 1) if the two locales have different key sets or any empty value.
// Run: node --experimental-strip-types --experimental-specifier-resolution=node scripts/check-i18n.mjs
import { translations } from '../lib/i18n.ts';

const en = translations.en;
const hi = translations.hi;
const enKeys = Object.keys(en);
const hiKeys = new Set(Object.keys(hi));

const problems = [];
for (const k of enKeys) {
  if (!(k in hi)) problems.push(`hi missing key: ${k}`);
  else if (typeof hi[k] !== 'string' || hi[k].trim() === '') problems.push(`hi empty value: ${k}`);
}
for (const k of hiKeys) {
  if (!(k in en)) problems.push(`en missing key: ${k}`);
}
for (const k of enKeys) {
  if (typeof en[k] !== 'string' || en[k].trim() === '') problems.push(`en empty value: ${k}`);
}

if (problems.length) {
  console.error(`i18n parity FAILED (${problems.length} problems):`);
  for (const p of problems.slice(0, 50)) console.error('  ' + p);
  if (problems.length > 50) console.error(`  ... and ${problems.length - 50} more`);
  process.exit(1);
}
console.log(`i18n parity OK: ${enKeys.length} keys in en and hi, none empty`);
