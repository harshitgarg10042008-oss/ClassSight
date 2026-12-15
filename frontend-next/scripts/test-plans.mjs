import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  PRICING_BANDS,
  DURATION_MULTIPLIERS,
  PILOT_RULES,
  SERVICE_FEES,
  calculateLockedQuote,
} from '../config/pricing.ts';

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
assert.equal(price('essential', 'monthly'), 1999);
assert.equal(price('pro', 'monthly'), 2999);
assert.equal(price('advanced', 'monthly'), 3999);
assert.equal(price('essential', 'yearly'), 21599);
assert.equal(price('pro', 'yearly'), 32399);
assert.equal(price('advanced', 'yearly'), 43199);

const bundlesBlock = source.match(/bundles:\n((?:    - bandStudents:[\s\S]*?)(?=  durations:))/);
assert.ok(bundlesBlock, 'billing.bundles block missing');
const bundleRows = [...bundlesBlock[1].matchAll(/- bandStudents: (\d+)\n\s+essential: (\d+)\n\s+pro: (\d+)\n\s+advanced: (\d+)/g)]
  .map((m) => m.slice(1).map(Number));
assert.deepEqual(bundleRows, EXPECTED_BUNDLES, 'billing.bundles drifted from canonical matrix');

// Verify frontend/config/pricing.ts matches plans.yml for EVERY band, plan, and duration (incl. rounding rule).
const durationsBlock = source.match(/durations:\n((?:    - months:[\s\S]*?)(?=  extraStudentMultiplier:))/);
assert.ok(durationsBlock, 'durations block missing');
const durationRows = [...durationsBlock[1].matchAll(/- months: (\d+)\n\s+multiplier: ([0-9.]+)/g)]
  .map((m) => [Number(m[1]), Number(m[2])]);

assert.equal(PRICING_BANDS.length, bundleRows.length, 'PRICING_BANDS length mismatch');
for (let i = 0; i < bundleRows.length; i++) {
  const [bandStudents, essPrice, proPrice, advPrice] = bundleRows[i];
  const cfg = PRICING_BANDS[i];
  assert.deepEqual(
    [cfg.bandStudents, cfg.essential, cfg.pro, cfg.advanced],
    [bandStudents, essPrice, proPrice, advPrice],
    `band ${bandStudents} mismatch in config/pricing.ts`
  );

  for (const [months, multiplier] of durationRows) {
    assert.equal(DURATION_MULTIPLIERS[months], multiplier, `multiplier mismatch for ${months}m`);
    for (const [planKey, monthly] of [['essential', essPrice], ['pro', proPrice], ['advanced', advPrice]]) {
      const expectedTotal = months === 1 ? monthly : Math.ceil((monthly * months * multiplier) / 100) * 100 - 1;
      const quote = calculateLockedQuote({ plan: planKey, students: bandStudents, months });
      assert.equal(quote.totalRupees, expectedTotal, `${planKey} ${bandStudents} ${months}m total mismatch`);
      assert.equal(quote.monthlyBandRupees, monthly);
      assert.equal(quote.customQuote, false);
    }
  }
}

// Custom quote above 50,000
assert.equal(calculateLockedQuote({ plan: 'pro', students: 50001, months: 1 }).customQuote, true);
assert.equal(PILOT_RULES.freeDays, 14);
assert.equal(SERVICE_FEES.setupHelp, 5000);
assert.equal(SERVICE_FEES.trainingPerSession, 2000);

for (const banned of ['founding', 'publicRural', 'referralPercent', 'quarterlyDiscountPercent',
  'semesterDiscountPercent', 'yearlyDiscountPercent', 'flexibleMultiplier']) {
  assert.ok(!source.includes(banned), `removed discount/config key still present: ${banned}`);
}

console.log('Canonical plans.yml + config/pricing.ts contract passed: 29 features, 10 bands x 3 plans x 4 durations verified.');
