import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = readFileSync('../backend-spring/src/main/resources/plans.yml', 'utf8').replace(/\r\n/g, '\n');
assert.match(source, /^version:\s*1/m);
assert.match(source, /^currency:\s*INR/m);

const featureIds = new Set([...source.matchAll(/^  (FT\d{2}):/gm)].map((match) => match[1]));
assert.equal(featureIds.size, 29);

function planBlock(key) {
  const start = source.indexOf(`  ${key}:\n`);
  assert.notEqual(start, -1, `missing ${key} plan`);
  const bodyStart = start + `  ${key}:\n`.length;
  const tail = source.slice(bodyStart);
  const nextPlan = tail.search(/^  [a-z][a-z0-9_-]*:\s*$/m);
  return tail.slice(0, nextPlan < 0 ? undefined : nextPlan);
}

function includedFeatures(key) {
  const match = planBlock(key).match(/^\s+features:\s*\[([^\]]*)\]/m);
  assert.ok(match, `${key} must list its included features`);
  return match[1].split(',').map((feature) => feature.trim()).filter(Boolean);
}

function limit(key, name) {
  const block = planBlock(key).match(/^ {4}limits:\s*\n((?: {6}.+\n?)+)/m);
  assert.ok(block, `${key} must define limits`);
  const entry = block[1].match(new RegExp(`^ {6}${name}:\\s*(.+)$`, 'm'));
  assert.ok(entry, `${key} must define ${name}`);
  return entry[1].trim() === 'null' ? null : Number(entry[1]);
}

function price(key, period) {
  const block = planBlock(key).match(/^ {4}prices:\s*\n((?: {6}.+\n?)+)/m);
  assert.ok(block, `${key} must define prices`);
  const entry = block[1].match(new RegExp(`^ {6}${period}:\\s*(\\S+)`, 'm'));
  assert.ok(entry, `${key} must define prices.${period}`);
  return Number(entry[1]);
}

// Canonical monthly price matrix (INR, "up to N students").
const EXPECTED_BUNDLES = [
  [100, 1999, 2999, 3999],
  [300, 2999, 4499, 5999],
  [600, 4499, 6999, 9999],
  [1000, 6499, 9999, 14999],
  [2000, 11999, 18999, 27999],
  [3000, 16999, 26999, 39999],
  [5000, 24999, 39999, 59999],
  [10000, 43999, 69999, 99999],
  [20000, 74999, 119999, 179999],
  [50000, 159999, 259999, 389999],
];

const essential = includedFeatures('essential');
const pro = includedFeatures('pro');
const advanced = includedFeatures('advanced');
assert.ok(essential.every((id) => featureIds.has(id)));
assert.ok(pro.every((id) => featureIds.has(id)));
assert.ok(advanced.every((id) => featureIds.has(id)));
assert.ok(essential.includes('FT01'));
assert.ok(!essential.includes('FT11'));
assert.ok(pro.includes('FT11'));
assert.ok(pro.includes('FT13'));
assert.ok(advanced.includes('FT20'));
assert.equal(limit('essential', 'students'), 500);
assert.equal(limit('pro', 'monthlyCaptures'), 10000);
assert.equal(limit('advanced', 'students'), null);
// plans.*.prices mirror the smallest band (100 students).
assert.equal(price('essential', 'monthly'), 1999);
assert.equal(price('pro', 'monthly'), 2999);
assert.equal(price('advanced', 'monthly'), 3999);
assert.equal(price('essential', 'yearly'), 21599);
assert.equal(price('pro', 'yearly'), 32399);
assert.equal(price('advanced', 'yearly'), 43199);

// billing.bundles must equal the canonical matrix exactly.
const bundlesBlock = source.match(/bundles:\n((?:    - bandStudents:[\s\S]*?)(?=  durations:))/);
assert.ok(bundlesBlock, 'billing.bundles block missing');
const bundleRows = [...bundlesBlock[1].matchAll(/- bandStudents: (\d+)\n\s+essential: (\d+)\n\s+pro: (\d+)\n\s+advanced: (\d+)/g)]
  .map((m) => m.slice(1).map(Number));
assert.deepEqual(bundleRows, EXPECTED_BUNDLES, 'billing.bundles drifted from canonical matrix');

// No legacy discounts anywhere in the file.
for (const banned of ['founding', 'publicRural', 'referralPercent', 'quarterlyDiscountPercent',
  'semesterDiscountPercent', 'yearlyDiscountPercent', 'flexibleMultiplier']) {
  assert.ok(!source.includes(banned), `removed discount/config key still present: ${banned}`);
}

console.log('Canonical plans.yml contract passed: 29 features, limits, entitlements, and price matrix.');
